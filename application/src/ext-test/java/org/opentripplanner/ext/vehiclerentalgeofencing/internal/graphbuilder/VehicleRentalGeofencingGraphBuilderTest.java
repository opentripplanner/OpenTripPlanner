package org.opentripplanner.ext.vehiclerentalgeofencing.internal.graphbuilder;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.opentripplanner.gbfs.network.GeofencingZoneOtpPhase.GRAPH_BUILD;
import static org.opentripplanner.gbfs.network.GeofencingZoneOtpPhase.OFF;
import static org.opentripplanner.gbfs.network.GeofencingZoneOtpPhase.SERVE;

import java.net.URI;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mobilitydata.gbfs.v3_0.manifest.GBFSManifest;
import org.opentripplanner.ext.vehiclerentalgeofencing.parameters.VehicleRentalGeofencingParameters;
import org.opentripplanner.framework.application.OtpAppException;
import org.opentripplanner.framework.io.HttpHeaders;
import org.opentripplanner.framework.io.OtpHttpClientFactory;
import org.opentripplanner.gbfs.manifest.GbfsManifestLoader;
import org.opentripplanner.gbfs.network.GbfsNetworkOverrides;
import org.opentripplanner.gbfs.network.GbfsNetworkParameters;
import org.opentripplanner.gbfs.network.GeofencingZoneOtpPhase;
import org.opentripplanner.graph_builder.issue.api.DataImportIssue;
import org.opentripplanner.graph_builder.issue.api.DataImportIssueStore;
import org.opentripplanner.graph_builder.issue.service.DefaultDataImportIssueStore;
import org.opentripplanner.street.graph.Graph;
import org.opentripplanner.test.support.ResourceLoader;

/**
 * The test manifest lists two datasets:
 * <ul>
 *   <li>{@code tieroslo} - publishes {@code geofencing_zones}</li>
 *   <li>{@code duplicate-stations} - v2 and v3 feeds, neither publishing geofencing zones</li>
 * </ul>
 */
class VehicleRentalGeofencingGraphBuilderTest {

  private static final URI MANIFEST = ResourceLoader.of(
    VehicleRentalGeofencingGraphBuilderTest.class
  ).uri("/gbfs/manifest.json");

  @Test
  void selectsOnlyNetworksThatPublishGeofencingZones() {
    var selected = selectNetworks(allNetworks(GRAPH_BUILD));

    assertThat(selected).containsExactly("tieroslo");
  }

  @Test
  void skipsNetworksThatAreNotConfigured() {
    var overrides = new GbfsNetworkOverrides(defaults(GRAPH_BUILD), false, Map.of());

    assertThat(selectNetworks(overrides)).isEmpty();
  }

  @Test
  void selectsAListedNetworkEvenWhenUnlistedNetworksAreExcluded() {
    var overrides = new GbfsNetworkOverrides(
      defaults(OFF),
      false,
      Map.of("tieroslo", defaults(GRAPH_BUILD))
    );

    assertThat(selectNetworks(overrides)).containsExactly("tieroslo");
  }

  @Test
  void skipsNetworksInTheRealtimePhase() {
    assertThat(selectNetworks(allNetworks(SERVE))).isEmpty();
  }

  @Test
  void skipsNetworksWithGeofencingTurnedOff() {
    assertThat(selectNetworks(allNetworks(OFF))).isEmpty();
  }

  /**
   * The manifest is what the build config names, so a build that cannot read it fails rather than
   * producing a graph that is silently missing every network's zones.
   */
  @Test
  void failsTheBuildWhenTheManifestCannotBeRead() {
    var builder = new VehicleRentalGeofencingGraphBuilder(
      new VehicleRentalGeofencingParameters(
        URI.create("file:does-not-exist.json"),
        null,
        HttpHeaders.empty()
      ),
      allNetworks(GRAPH_BUILD),
      new Graph(),
      DataImportIssueStore.NOOP
    );

    assertThrows(OtpAppException.class, builder::buildGraph);
  }

  /**
   * One network has a valid zone and four with different problems, the other lists a zones feed that
   * is empty. Both are recorded in the report, and the usable zones are still applied.
   */
  @Test
  void reportsProblemsWithIndividualZones() {
    var graph = new Graph();
    graph.index();
    var issueStore = new DefaultDataImportIssueStore();
    var builder = new VehicleRentalGeofencingGraphBuilder(
      new VehicleRentalGeofencingParameters(
        ResourceLoader.of(VehicleRentalGeofencingGraphBuilderTest.class).uri(
          "/gbfs/manifest-geofencing-problems.json"
        ),
        null,
        HttpHeaders.empty()
      ),
      allNetworks(GRAPH_BUILD),
      graph,
      issueStore
    );

    builder.buildGraph();

    assertThat(issueStore.listIssues().stream().map(DataImportIssue::getType).toList())
      .containsExactly(
        "GeofencingZoneUnreliable",
        "GeofencingZoneIgnored",
        "GeofencingZoneIgnored",
        "GeofencingZoneIgnored",
        "GeofencingZonesMissing"
      )
      .inOrder();
    assertThat(issueStore.listIssues().get(1).getMessage()).isEqualTo(
      "Geofencing zone for rental network 'geofencing-problems' was ignored: " +
        "zone 'Without geometry' at index 2 has no geometry"
    );
    var applied = graph.vehicleRentalGeofencingZones();
    assertThat(applied.keySet()).containsExactly("geofencing-problems");
    assertThat(
      applied
        .get("geofencing-problems")
        .stream()
        .map(z -> z.name().toString())
        .toList()
    ).containsExactly("Valid", "Self-intersecting");
  }

  private static List<String> selectNetworks(GbfsNetworkOverrides overrides) {
    try (var clientFactory = new OtpHttpClientFactory()) {
      return VehicleRentalGeofencingGraphBuilder.selectNetworks(
        manifest(),
        overrides,
        HttpHeaders.empty(),
        clientFactory,
        DataImportIssueStore.NOOP
      )
        .stream()
        .map(VehicleRentalGeofencingGraphBuilder.SelectedNetwork::network)
        .toList();
    }
  }

  private static GBFSManifest manifest() {
    return GbfsManifestLoader.loadManifest(MANIFEST, HttpHeaders.empty());
  }

  /** Every dataset in the manifest is a candidate, in the given scope. */
  private static GbfsNetworkOverrides allNetworks(GeofencingZoneOtpPhase scope) {
    return new GbfsNetworkOverrides(defaults(scope), true, Map.of());
  }

  private static GbfsNetworkParameters defaults(GeofencingZoneOtpPhase scope) {
    return new GbfsNetworkParameters(scope, true, false);
  }
}
