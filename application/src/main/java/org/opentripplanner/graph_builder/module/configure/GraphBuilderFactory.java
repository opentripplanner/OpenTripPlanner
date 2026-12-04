package org.opentripplanner.graph_builder.module.configure;

import dagger.BindsInstance;
import dagger.Component;
import jakarta.inject.Singleton;
import java.time.ZoneId;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.opentripplanner.ext.dataoverlay.EdgeUpdaterModule;
import org.opentripplanner.ext.dataoverlay.configure.DataOverlayParameterBindingsModule;
import org.opentripplanner.ext.edgenaming.configure.EdgeNamerModule;
import org.opentripplanner.ext.emission.EmissionRepository;
import org.opentripplanner.ext.emission.configure.EmissionGraphBuilderModule;
import org.opentripplanner.ext.emission.internal.graphbuilder.EmissionGraphBuilder;
import org.opentripplanner.ext.empiricaldelay.EmpiricalDelayRepository;
import org.opentripplanner.ext.empiricaldelay.configure.EmpiricalDelayGraphBuilderModule;
import org.opentripplanner.ext.empiricaldelay.internal.graphbuilder.EmpiricalDelayGraphBuilder;
import org.opentripplanner.ext.flex.AreaStopsToVerticesMapper;
import org.opentripplanner.ext.stopconsolidation.StopConsolidationModule;
import org.opentripplanner.ext.stopconsolidation.StopConsolidationRepository;
import org.opentripplanner.ext.taxi.TaxiRepository;
import org.opentripplanner.ext.taxi.configure.TaxiGraphBuilderModule;
import org.opentripplanner.ext.taxi.internal.graphbuilder.TaxiGraphBuilder;
import org.opentripplanner.ext.transferanalyzer.DirectTransferAnalyzer;
import org.opentripplanner.ext.vehiclerentalgeofencing.configure.VehicleRentalGeofencingModule;
import org.opentripplanner.ext.vehiclerentalgeofencing.internal.graphbuilder.VehicleRentalGeofencingGraphBuilder;
import org.opentripplanner.gbfs.network.GbfsNetworkOverrides;
import org.opentripplanner.graph_builder.GraphBuilder;
import org.opentripplanner.graph_builder.GraphBuilderDataSources;
import org.opentripplanner.graph_builder.configure.GraphBuilderModule;
import org.opentripplanner.graph_builder.issue.report.DataImportIssueReporter;
import org.opentripplanner.graph_builder.module.GraphCoherencyCheckerModule;
import org.opentripplanner.graph_builder.module.OsmBoardingLocationsModule;
import org.opentripplanner.graph_builder.module.RouteToCentroidStationIdsValidator;
import org.opentripplanner.graph_builder.module.StreetLinkerModule;
import org.opentripplanner.graph_builder.module.TimeZoneAdjusterModule;
import org.opentripplanner.graph_builder.module.TripPatternNamer;
import org.opentripplanner.graph_builder.module.TurnRestrictionModule;
import org.opentripplanner.graph_builder.module.geometry.CalculateWorldEnvelopeModule;
import org.opentripplanner.graph_builder.module.islandpruning.IslandPruningModule;
import org.opentripplanner.graph_builder.module.ned.ElevationModule;
import org.opentripplanner.graph_builder.module.osm.OsmModule;
import org.opentripplanner.graph_builder.module.stopconnectivity.StopConnectivityModule;
import org.opentripplanner.gtfs.graphbuilder.GtfsModule;
import org.opentripplanner.netex.NetexModule;
import org.opentripplanner.place.api.NearbyStop;
import org.opentripplanner.routing.fares.FareServiceFactory;
import org.opentripplanner.routing.linking.configure.VertexLinkerGraphBuildingModule;
import org.opentripplanner.service.shape.dataimport.ShapeDataImport;
import org.opentripplanner.service.vehicleparking.VehicleParkingRepository;
import org.opentripplanner.service.worldenvelope.WorldEnvelopeRepository;
import org.opentripplanner.standalone.config.BuildConfig;
import org.opentripplanner.street.StreetRepository;
import org.opentripplanner.street.graph.Graph;
import org.opentripplanner.street.linking.VertexLinker;
import org.opentripplanner.street.service.osminfo.OsmInfoGraphBuildRepository;
import org.opentripplanner.street.service.osminfo.configure.OsmInfoGraphBuildServiceModule;
import org.opentripplanner.street.service.streetdetails.StreetDetailsRepository;
import org.opentripplanner.transfer.dataimport.FlexTransferGenerator;
import org.opentripplanner.transfer.dataimport.RegularTransitTransferGenerator;
import org.opentripplanner.transfer.regular.TransferRepository;
import org.opentripplanner.transit.dataimport.TimetableDataImport;
import org.opentripplanner.transit.service.TransitRepository;
import org.opentripplanner.transit.transfer.regular.RegularTransferBuildRepository;

@Singleton
@Component(
  modules = {
    DataOverlayParameterBindingsModule.class,
    EdgeNamerModule.class,
    EmissionGraphBuilderModule.class,
    TaxiGraphBuilderModule.class,
    EmpiricalDelayGraphBuilderModule.class,
    VehicleRentalGeofencingModule.class,
    GraphBuilderModule.class,
    GraphBuilderModules.class,
    OsmInfoGraphBuildServiceModule.class,
    VertexLinkerGraphBuildingModule.class,
  }
)
public interface GraphBuilderFactory {
  AreaStopsToVerticesMapper areaStopsToVerticesMapper();
  CalculateWorldEnvelopeModule calculateWorldEnvelopeModule();
  DataImportIssueReporter dataImportIssueReporter();
  FlexTransferGenerator flexTransferGenerator();
  RegularTransitTransferGenerator regularTransitTransferGenerator();

  DirectTransferAnalyzer directTransferAnalyzer();
  GraphCoherencyCheckerModule graphCoherencyCheckerModule();
  GraphBuilder graphBuilder();
  GtfsModule gtfsModule();
  List<ElevationModule> elevationModules();
  NetexModule netexModule();
  OsmBoardingLocationsModule osmBoardingLocationsModule();
  OsmModule osmModule();
  IslandPruningModule pruneIslands();
  StopConnectivityModule stopConnectivityModule();
  StreetLinkerModule streetLinkerModule();
  TimeZoneAdjusterModule timeZoneAdjusterModule();
  TripPatternNamer tripPatternNamer();

  @Nullable
  EdgeUpdaterModule dataOverlayFactory();

  TurnRestrictionModule turnRestrictionModule();

  @Nullable
  EmissionGraphBuilder emissionGraphBuilder();

  @Nullable
  TaxiGraphBuilder taxiGraphBuilder();

  @Nullable
  EmpiricalDelayGraphBuilder empiricalDelayGraphBuilder();

  @Nullable
  VehicleRentalGeofencingGraphBuilder vehicleRentalGeofencingGraphBuilder();

  @Nullable
  RouteToCentroidStationIdsValidator routeToCentroidStationIdValidator();

  @Nullable
  StopConsolidationModule stopConsolidationModule();

  FareServiceFactory fareServiceFactory();

  VertexLinker vertexLinker();

  @Component.Builder
  interface Builder {
    @BindsInstance
    Builder config(BuildConfig config);

    @BindsInstance
    Builder gbfsNetworkOverrides(GbfsNetworkOverrides gbfsNetworkOverrides);

    @BindsInstance
    Builder graph(Graph graph);

    @BindsInstance
    Builder transitRepository(TransitRepository transitRepository);

    @BindsInstance
    Builder timetableDataImport(TimetableDataImport timetableDataImport);

    @BindsInstance
    Builder shapeDataImport(ShapeDataImport shapeDataImport);

    @BindsInstance
    Builder transferRepository(TransferRepository transferRepository);

    @BindsInstance
    Builder regularTransferBuildRepository(
      RegularTransferBuildRepository<NearbyStop> regularTransferBuildRepository
    );

    @BindsInstance
    Builder osmInfoGraphBuildRepository(OsmInfoGraphBuildRepository osmInfoGraphBuildRepository);

    @BindsInstance
    Builder streetDetailsRepository(StreetDetailsRepository streetDetailsRepository);

    @BindsInstance
    Builder worldEnvelopeRepository(WorldEnvelopeRepository worldEnvelopeRepository);

    @BindsInstance
    Builder stopConsolidationRepository(
      @Nullable StopConsolidationRepository stopConsolidationRepository
    );

    @BindsInstance
    Builder vehicleParkingRepository(VehicleParkingRepository parkingRepository);

    @BindsInstance
    Builder fareServiceFactory(FareServiceFactory fareServiceFactory);

    @BindsInstance
    Builder streetRepository(StreetRepository streetRepository);

    @BindsInstance
    Builder dataSources(GraphBuilderDataSources graphBuilderDataSources);

    @BindsInstance
    Builder timeZoneId(@Nullable ZoneId zoneId);

    GraphBuilderFactory build();

    @BindsInstance
    Builder emissionRepository(@Nullable EmissionRepository emissionRepository);

    @BindsInstance
    Builder taxiRepository(@Nullable TaxiRepository taxiRepository);

    @BindsInstance
    Builder empiricalDelayRepository(@Nullable EmpiricalDelayRepository empiricalDelayRepository);
  }
}
