package org.opentripplanner.ext.vehiclerentalgeofencing.internal.graphbuilder;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.mobilitydata.gbfs.v3_0.gbfs.GBFSFeed;
import org.mobilitydata.gbfs.v3_0.manifest.GBFSManifest;
import org.opentripplanner.ext.vehiclerentalgeofencing.parameters.VehicleRentalGeofencingParameters;
import org.opentripplanner.ext.vehiclerentalgeofencing.parameters.VehicleRentalNetworkDataSourceParameters;
import org.opentripplanner.framework.application.OtpAppException;
import org.opentripplanner.framework.io.HttpHeaders;
import org.opentripplanner.framework.io.OtpHttpClientFactory;
import org.opentripplanner.gbfs.GbfsAutoConfiguration;
import org.opentripplanner.gbfs.GbfsFeedLoaderAndMapper;
import org.opentripplanner.gbfs.manifest.GbfsManifestLoader;
import org.opentripplanner.gbfs.network.GbfsNetworkOverrides;
import org.opentripplanner.gbfs.network.GbfsNetworkParameters;
import org.opentripplanner.gbfs.network.GeofencingZoneOtpPhase;
import org.opentripplanner.graph_builder.issue.api.DataImportIssueStore;
import org.opentripplanner.graph_builder.model.GraphBuilderModule;
import org.opentripplanner.service.vehiclerental.street.geofencing.GeofencingZoneApplier;
import org.opentripplanner.street.Scope;
import org.opentripplanner.street.graph.Graph;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Graph builder module that loads GBFS geofencing zones during graph build and applies them to
 * edges.
 * <p>
 * The networks to load are discovered from a GBFS v3 manifest: a dataset is loaded when the
 * shared {@code gbfs} configuration puts it in the {@link GeofencingZoneOtpPhase#GRAPH_BUILD} phase
 * and its feed actually publishes a {@code geofencing_zones} feed. Zones are applied per network,
 * so {@code requireDropOffInsideBusinessArea} takes effect for exactly the networks that enable it.
 *
 * <p>
 * The zones are recorded on the {@link Graph}, which carries them into the serialized graph. The
 * serve phase indexes them when it creates the vehicle rental repository; nothing indexes them
 * here, because nothing in the build reads them back.
 */
public class VehicleRentalGeofencingGraphBuilder implements GraphBuilderModule {

  private static final Logger LOG = LoggerFactory.getLogger(
    VehicleRentalGeofencingGraphBuilder.class
  );

  /** The GBFS feed that must be published for a network to be worth loading here. */
  private static final String GEOFENCING_ZONES_FEED = GBFSFeed.Name.GEOFENCING_ZONES.value();

  private final VehicleRentalGeofencingParameters parameters;
  private final GbfsNetworkOverrides overrides;
  private final Graph graph;
  private final DataImportIssueStore issueStore;

  public VehicleRentalGeofencingGraphBuilder(
    VehicleRentalGeofencingParameters parameters,
    GbfsNetworkOverrides overrides,
    Graph graph,
    DataImportIssueStore issueStore
  ) {
    this.parameters = parameters;
    this.overrides = overrides;
    this.graph = graph;
    this.issueStore = issueStore;
  }

  @Override
  public void buildGraph() {
    LOG.info("Loading GBFS geofencing zones from manifest {}", parameters.url());

    var manifest = GbfsManifestLoader.loadManifest(parameters.url(), parameters.headers());
    if (
      manifest == null || manifest.getData() == null || manifest.getData().getDatasets() == null
    ) {
      // The manifest is what the build config names, so a build that cannot read it was
      // misconfigured or run against a broken endpoint. Failing is louder than a graph that is
      // silently missing every network's zones.
      throw new OtpAppException(
        "Unable to build graph, no datasets found in the GBFS manifest " + parameters.url()
      );
    }

    try (var httpClientFactory = new OtpHttpClientFactory()) {
      var networks = selectNetworks(
        manifest,
        overrides,
        parameters.headers(),
        httpClientFactory,
        issueStore
      );
      for (var network : networks) {
        try {
          applyNetwork(network, httpClientFactory);
        } catch (Exception e) {
          // One operator's feed is third-party data referenced by the manifest, not something the
          // build config named. Record it and leave the rest of the graph buildable.
          LOG.error("Failed to load geofencing zones for network {}", network.network(), e);
          issueStore.add(new GeofencingZonesNotApplied(network.network(), e.toString()));
        }
      }
    }
  }

  /**
   * The networks from the manifest that are configured for the graph build phase and publish
   * geofencing zones. Static and package private so the selection rules can be tested without a
   * graph or a repository.
   */
  static List<SelectedNetwork> selectNetworks(
    GBFSManifest manifest,
    GbfsNetworkOverrides overrides,
    HttpHeaders headers,
    OtpHttpClientFactory clientFactory,
    DataImportIssueStore issueStore
  ) {
    var selected = new ArrayList<SelectedNetwork>();

    for (var dataset : manifest.getData().getDatasets()) {
      var network = dataset.getSystemId();

      var override = overrides.forNetwork(network);
      if (override.isEmpty()) {
        LOG.warn("Network not configured in OTP, skipping: {}", network);
        continue;
      }
      var parameters = override.get();
      if (parameters.geofencingZonePhase() != GeofencingZoneOtpPhase.GRAPH_BUILD) {
        continue;
      }

      var url = GbfsManifestLoader.selectBestVersion(dataset);
      if (url.isEmpty()) {
        LOG.warn("No suitable GBFS version found for network {}", network);
        continue;
      }

      GbfsAutoConfiguration autoConfiguration;
      try {
        autoConfiguration = GbfsAutoConfiguration.fetch(
          url.get(),
          headers,
          clientFactory.create(LOG)
        );
      } catch (Exception e) {
        LOG.error("Failed to fetch the GBFS auto-configuration file for network {}", network, e);
        issueStore.add(new GeofencingFeedUnavailable(network, url.get(), e.toString()));
        continue;
      }

      if (!autoConfiguration.feedNames().contains(GEOFENCING_ZONES_FEED)) {
        continue;
      }

      selected.add(new SelectedNetwork(network, parameters, autoConfiguration));
    }
    return selected;
  }

  private void applyNetwork(SelectedNetwork network, OtpHttpClientFactory clientFactory) {
    var feed = loadFeed(network, clientFactory);
    if (feed.isEmpty()) {
      return;
    }

    for (var problem : feed.get().getGeofencingZoneProblems()) {
      issueStore.add(
        problem.zoneRemoved()
          ? new GeofencingZoneIgnored(network.network(), problem)
          : new GeofencingZoneUnreliable(network.network(), problem)
      );
    }

    var zones = feed.get().getGeofencingZones();
    if (zones.isEmpty()) {
      issueStore.add(new GeofencingZonesMissing(network.network()));
      return;
    }

    var applier = new GeofencingZoneApplier(
      ls -> graph.findEdgesAlongLineStrings(ls, Scope.PERMANENT),
      graph::findEdges,
      network.parameters().requireDropOffInsideBusinessArea()
    );
    var boundaryVertices = applier.applyGeofencingZones(zones);

    graph.setVehicleRentalGeofencingZones(network.network(), zones);

    LOG.info(
      "Applied {} geofencing zones with {} boundary vertices for network {}",
      zones.size(),
      boundaryVertices.size(),
      network.network()
    );
  }

  /** Loads and maps the feed of a network. Empty, with an issue recorded, if it cannot be read. */
  private Optional<GbfsFeedLoaderAndMapper> loadFeed(
    SelectedNetwork network,
    OtpHttpClientFactory clientFactory
  ) {
    var dataSourceParameters = new VehicleRentalNetworkDataSourceParameters(
      network.autoConfiguration().url(),
      network.network(),
      parameters.language(),
      parameters.headers()
    );
    var loaderAndMapper = GbfsFeedLoaderAndMapper.create(
      dataSourceParameters,
      network.autoConfiguration(),
      clientFactory
    );

    if (!loaderAndMapper.update()) {
      LOG.warn("Failed to update GBFS feed for network {}", network.network());
      issueStore.add(
        new GeofencingFeedUnavailable(
          network.network(),
          network.autoConfiguration().url().toString(),
          "the GBFS feed could not be read"
        )
      );
      return Optional.empty();
    }

    // getUpdated() must be called to trigger geofencing zone mapping internally
    loaderAndMapper.getUpdated();

    return Optional.of(loaderAndMapper);
  }

  /** A manifest dataset that passed every selection rule, with its fetched auto-configuration. */
  record SelectedNetwork(
    String network,
    GbfsNetworkParameters parameters,
    GbfsAutoConfiguration autoConfiguration
  ) {}
}
