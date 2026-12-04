package org.opentripplanner.netex.configure;

import java.util.ArrayList;
import java.util.List;
import org.opentripplanner.core.model.deduplicator.DeduplicatorService;
import org.opentripplanner.datastore.api.CompositeDataSource;
import org.opentripplanner.graph_builder.issue.api.DataImportIssueStore;
import org.opentripplanner.graph_builder.model.ConfiguredCompositeDataSource;
import org.opentripplanner.model.impl.TransitDataImportBuilder;
import org.opentripplanner.model.impl.TransitDataImportBuilder.StopTimeValidation;
import org.opentripplanner.model.impl.TripPatternGenerator;
import org.opentripplanner.netex.NetexBundle;
import org.opentripplanner.netex.NetexModule;
import org.opentripplanner.netex.config.NetexFeedParameters;
import org.opentripplanner.netex.loader.NetexDataSourceHierarchy;
import org.opentripplanner.service.vehicleparking.VehicleParkingRepository;
import org.opentripplanner.standalone.config.BuildConfig;
import org.opentripplanner.street.graph.Graph;
import org.opentripplanner.street.service.streetdetails.StreetDetailsRepository;
import org.opentripplanner.transit.dataimport.TimetableDataImport;
import org.opentripplanner.transit.service.TransitRepository;

/**
 * Responsible for dependency injection and creating main NeTEx module objects. This decouple the
 * main classes in the netex module, and serve as a single entry-point to create a
 * {@link NetexModule} which simplify the
 * code({@link org.opentripplanner.graph_builder.GraphBuilder}) using it.
 * <p>
 * This class inject the build configuration. This way none of the other classes in the
 * `org.opentripplanner.netex` have dependencies to the {@link BuildConfig}.
 * <p>
 * The naming convention used is close to the defacto standard used by Spring.
 */
public class NetexConfigure {

  private final BuildConfig buildConfig;

  public NetexConfigure(BuildConfig buildConfig) {
    this.buildConfig = buildConfig;
  }

  public NetexModule createNetexModule(
    Iterable<ConfiguredCompositeDataSource<NetexFeedParameters>> netexSources,
    TransitRepository transitRepository,
    TimetableDataImport timetableDataImport,
    VehicleParkingRepository parkingRepository,
    StreetDetailsRepository streetDetailsRepository,
    Graph graph,
    DeduplicatorService deduplicator,
    DataImportIssueStore issueStore
  ) {
    List<NetexBundle> netexBundles = new ArrayList<>();

    for (ConfiguredCompositeDataSource<NetexFeedParameters> it : netexSources) {
      var transitServiceBuilder = new TransitDataImportBuilder(
        transitRepository.getSiteRepository(),
        issueStore,
        buildConfig.getTransitServicePeriod(),
        StopTimeValidation.VALIDATE,
        TripPatternGenerator.NONE
      );
      netexBundles.add(netexBundle(transitServiceBuilder, it));
    }

    return new NetexModule(
      graph,
      deduplicator,
      transitRepository,
      timetableDataImport,
      parkingRepository,
      streetDetailsRepository,
      issueStore,
      buildConfig.getSubwayAccessTimeSeconds(),
      netexBundles
    );
  }

  /** public to enable testing */
  public NetexBundle netexBundle(
    TransitDataImportBuilder transitServiceBuilder,
    ConfiguredCompositeDataSource<NetexFeedParameters> configuredDataSource
  ) {
    var source = configuredDataSource.dataSource();
    var config = configuredDataSource.config();

    return new NetexBundle(
      config.feedId(),
      source,
      hierarchy(source, config),
      transitServiceBuilder,
      config.ferryIdsNotAllowedForBicycle(),
      buildConfig.transitRouteToStationCentroid(),
      buildConfig.maxStopToShapeSnapDistance,
      buildConfig.transitShapeSimplificationToleranceMeters(),
      config.noTransfersOnIsolatedStops(),
      config.allowStopPlaceAsPassengerStopAssignment(),
      config.ignoredFeatures()
    );
  }

  private NetexDataSourceHierarchy hierarchy(
    CompositeDataSource source,
    NetexFeedParameters params
  ) {
    return new NetexDataSourceHierarchy(source).prepare(
      params.ignoreFilePattern(),
      params.sharedFilePattern(),
      params.sharedGroupFilePattern(),
      params.groupFilePattern()
    );
  }
}
