package org.opentripplanner.standalone.configure;

import dagger.BindsInstance;
import dagger.Component;
import graphql.schema.GraphQLSchema;
import jakarta.inject.Singleton;
import org.jspecify.annotations.Nullable;
import org.opentripplanner.apis.gtfs.configure.GtfsSchema;
import org.opentripplanner.apis.gtfs.configure.GtfsSchemaModule;
import org.opentripplanner.apis.transmodel.configure.TransmodelSchema;
import org.opentripplanner.apis.transmodel.configure.TransmodelSchemaModule;
import org.opentripplanner.core.framework.transaction.configure.StreetDomain;
import org.opentripplanner.core.framework.transaction.configure.TransitDomain;
import org.opentripplanner.core.model.deduplicator.DeduplicatorService;
import org.opentripplanner.core.model.transaction.RepositoryHandle;
import org.opentripplanner.core.model.transaction.UpdateManager;
import org.opentripplanner.elevatorstatus.configure.ElevatorStatusRepositoryModule;
import org.opentripplanner.ext.carpooling.CarpoolingParameters;
import org.opentripplanner.ext.carpooling.CarpoolingRepository;
import org.opentripplanner.ext.carpooling.CarpoolingService;
import org.opentripplanner.ext.carpooling.configure.CarpoolingModule;
import org.opentripplanner.ext.carpooling.corridor.RoutableCarpoolTripResolver;
import org.opentripplanner.ext.dataoverlay.configure.DataOverlayParameterBindingsModule;
import org.opentripplanner.ext.emission.EmissionRepository;
import org.opentripplanner.ext.emission.configure.EmissionServiceModule;
import org.opentripplanner.ext.empiricaldelay.EmpiricalDelayRepository;
import org.opentripplanner.ext.empiricaldelay.configure.EmpiricalDelayServiceModule;
import org.opentripplanner.ext.geocoder.LuceneIndex;
import org.opentripplanner.ext.geocoder.configure.GeocoderModule;
import org.opentripplanner.ext.interactivelauncher.configuration.InteractiveLauncherModule;
import org.opentripplanner.ext.ridehailing.configure.RideHailingServicesModule;
import org.opentripplanner.ext.sorlandsbanen.SorlandsbanenNorwayService;
import org.opentripplanner.ext.sorlandsbanen.configure.SorlandsbanenNorwayModule;
import org.opentripplanner.ext.stopconsolidation.StopConsolidationRepository;
import org.opentripplanner.ext.stopconsolidation.configure.StopConsolidationServiceModule;
import org.opentripplanner.ext.taxi.TaxiRepository;
import org.opentripplanner.ext.taxi.configure.TaxiServiceModule;
import org.opentripplanner.framework.transaction.configure.TransactionModule;
import org.opentripplanner.graph_builder.issue.api.DataImportIssueSummary;
import org.opentripplanner.place.api.NearbyStop;
import org.opentripplanner.raptor.RaptorServiceFactory;
import org.opentripplanner.routing.algorithm.raptoradapter.transit.RaptorTransitData;
import org.opentripplanner.routing.algorithm.raptoradapter.transit.TripSchedule;
import org.opentripplanner.routing.api.request.RouteRequest;
import org.opentripplanner.routing.fares.FareServiceFactory;
import org.opentripplanner.routing.impl.DelegatingTransitAlertServiceImpl;
import org.opentripplanner.routing.linking.LinkingContextFactory;
import org.opentripplanner.routing.linking.configure.LinkingServiceModule;
import org.opentripplanner.routing.services.configure.TransitAlertServiceModule;
import org.opentripplanner.routing.via.ViaCoordinateTransferFactory;
import org.opentripplanner.routing.via.configure.ViaModule;
import org.opentripplanner.service.realtimevehicles.RealtimeVehicleRepository;
import org.opentripplanner.service.realtimevehicles.RealtimeVehicleRepositorySnapshot;
import org.opentripplanner.service.realtimevehicles.configure.RealtimeVehicleRepositoryModule;
import org.opentripplanner.service.shape.ScheduledShapeData;
import org.opentripplanner.service.shape.ShapeRepository;
import org.opentripplanner.service.shape.ShapeRepositorySnapshot;
import org.opentripplanner.service.shape.configure.ShapeModule;
import org.opentripplanner.service.vehicleparking.VehicleParkingRepository;
import org.opentripplanner.service.vehicleparking.VehicleParkingService;
import org.opentripplanner.service.vehicleparking.configure.VehicleParkingServiceModule;
import org.opentripplanner.service.vehiclerental.VehicleRentalRepository;
import org.opentripplanner.service.vehiclerental.VehicleRentalService;
import org.opentripplanner.service.vehiclerental.configure.VehicleRentalRepositoryModule;
import org.opentripplanner.service.vehiclerental.configure.VehicleRentalServiceModule;
import org.opentripplanner.service.worldenvelope.WorldEnvelopeRepository;
import org.opentripplanner.service.worldenvelope.WorldEnvelopeService;
import org.opentripplanner.service.worldenvelope.configure.WorldEnvelopeServiceModule;
import org.opentripplanner.standalone.config.ConfigModel;
import org.opentripplanner.standalone.config.configure.ConfigModule;
import org.opentripplanner.standalone.config.configure.DeduplicatorServiceModule;
import org.opentripplanner.standalone.server.MetricsLogging;
import org.opentripplanner.street.StreetRepository;
import org.opentripplanner.street.graph.Graph;
import org.opentripplanner.street.linking.VertexLinker;
import org.opentripplanner.street.service.StreetLimitationParametersServiceModule;
import org.opentripplanner.street.service.streetdetails.StreetDetailsRepository;
import org.opentripplanner.street.service.streetdetails.configure.StreetDetailsServiceModule;
import org.opentripplanner.streetadapter.configure.DirectStreetSearchModule;
import org.opentripplanner.streetadapter.configure.ElevatorEdgeIndexModule;
import org.opentripplanner.transfer.configure.RegularTransferRepositoryModule;
import org.opentripplanner.transfer.regular.TransferRepository;
import org.opentripplanner.transfer.regular.configure.TransferServiceModule;
import org.opentripplanner.transit.configure.StaticTransitService;
import org.opentripplanner.transit.configure.TransitModule;
import org.opentripplanner.transit.elevatorstatus.ElevatorStatusRepository;
import org.opentripplanner.transit.elevatorstatus.ElevatorStatusRepositorySnapshot;
import org.opentripplanner.transit.repository.ScheduledTimetableData;
import org.opentripplanner.transit.repository.TimetableRepository;
import org.opentripplanner.transit.repository.TimetableRepositorySnapshot;
import org.opentripplanner.transit.service.TransitRepository;
import org.opentripplanner.transit.service.TransitService;
import org.opentripplanner.transit.transfer.regular.RegularTransferBuildRepository;
import org.opentripplanner.transit.transfer.regular.RegularTransferRepository;
import org.opentripplanner.transit.transfer.regular.RegularTransferRepositorySnapshot;
import org.opentripplanner.updater.configure.ElevatorStatusUpdateServiceModule;
import org.opentripplanner.updater.elevator.ElevatorStatusUpdateService;
import org.opentripplanner.warmup.WarmupLauncher;
import org.opentripplanner.warmup.configure.WarmupModule;

/**
 * A Factory used by the Dagger dependency injection system to create the components of OTP, which
 * are then wired up to construct the application.
 */
@Singleton
@Component(
  modules = {
    CarpoolingModule.class,
    ConfigModule.class,
    ConstructApplicationModule.class,
    DataOverlayParameterBindingsModule.class,
    ElevatorEdgeIndexModule.class,
    ElevatorStatusRepositoryModule.class,
    ElevatorStatusUpdateServiceModule.class,
    EmissionServiceModule.class,
    TaxiServiceModule.class,
    EmpiricalDelayServiceModule.class,
    DeduplicatorServiceModule.class,
    DirectStreetSearchModule.class,
    GeocoderModule.class,
    InteractiveLauncherModule.class,
    StreetDetailsServiceModule.class,
    LinkingServiceModule.class,
    RealtimeVehicleRepositoryModule.class,
    RegularTransferRepositoryModule.class,
    RideHailingServicesModule.class,
    GtfsSchemaModule.class,
    TransmodelSchemaModule.class,
    SorlandsbanenNorwayModule.class,
    StopConsolidationServiceModule.class,
    StreetLimitationParametersServiceModule.class,
    TransitModule.class,
    ShapeModule.class,
    TransitAlertServiceModule.class,
    TransferServiceModule.class,
    VehicleParkingServiceModule.class,
    VehicleRentalRepositoryModule.class,
    VehicleRentalServiceModule.class,
    ViaModule.class,
    WarmupModule.class,
    WorldEnvelopeServiceModule.class,
    TransactionModule.class,
  }
)
public interface ConstructApplicationFactory {
  ConfigModel config();
  RaptorServiceFactory<TripSchedule> raptorServiceFactory();
  Graph graph();
  LinkingContextFactory linkingContextFactory();
  VertexLinker vertexLinker();
  TransitRepository transitRepository();

  TransferRepository transferRepository();
  RegularTransferBuildRepository<NearbyStop> regularTransferBuildRepository();

  RepositoryHandle<
    RegularTransferRepositorySnapshot<NearbyStop, RouteRequest>,
    RegularTransferRepository<NearbyStop>
  > regularTransferRepositoryHandle();

  WorldEnvelopeRepository worldEnvelopeRepository();
  WorldEnvelopeService worldEnvelopeService();
  RepositoryHandle<
    RealtimeVehicleRepositorySnapshot,
    RealtimeVehicleRepository
  > realtimeVehicleRepositoryHandle();
  RepositoryHandle<
    ElevatorStatusRepositorySnapshot,
    ElevatorStatusRepository
  > elevatorStatusRepositoryHandle();
  ElevatorStatusUpdateService elevatorStatusUpdateService();
  VehicleRentalRepository vehicleRentalRepository();
  VehicleRentalService vehicleRentalService();
  VehicleParkingRepository vehicleParkingRepository();
  VehicleParkingService vehicleParkingService();

  @TransitDomain
  UpdateManager transitUpdateManager();

  @StreetDomain
  UpdateManager streetUpdateManager();

  RepositoryHandle<TimetableRepositorySnapshot, TimetableRepository> timetableRepositoryHandle();

  RepositoryHandle<ShapeRepositorySnapshot, ShapeRepository> shapeRepositoryHandle();

  DataImportIssueSummary dataImportIssueSummary();

  @Nullable
  CarpoolingService carpoolingService();

  @Nullable
  CarpoolingRepository carpoolingRepository();

  @Nullable
  RoutableCarpoolTripResolver routableCarpoolTripResolver();

  @Nullable
  CarpoolingParameters carpoolingParameters();

  @Nullable
  EmissionRepository emissionRepository();

  @Nullable
  TaxiRepository taxiRepository();

  StreetDetailsRepository streetDetailsRepository();

  @Nullable
  EmpiricalDelayRepository empiricalDelayRepository();

  @StaticTransitService
  TransitService transitService();

  RequestScopedFactory.Builder requestScopedFactoryBuilder();

  /**
   * The application-wide alert service aggregator. Exposed as the concrete type so that the updater
   * configuration can register the per-updater alert services into it.
   */
  DelegatingTransitAlertServiceImpl transitAlertService();

  MetricsLogging metricsLogging();

  ViaCoordinateTransferFactory viaTransferResolver();

  @Nullable
  StopConsolidationRepository stopConsolidationRepository();

  StreetRepository streetRepository();

  @Nullable
  SorlandsbanenNorwayService enturSorlandsbanenService();

  @Nullable
  @GtfsSchema
  GraphQLSchema gtfsSchema();

  @Nullable
  @TransmodelSchema
  GraphQLSchema transmodelSchema();

  @Nullable
  LuceneIndex luceneIndex();

  FareServiceFactory fareServiceFactory();

  DeduplicatorService deduplicatorService();

  WarmupLauncher warmupLauncher();

  @Component.Builder
  interface Builder {
    @BindsInstance
    Builder configModel(ConfigModel config);

    @BindsInstance
    Builder graph(Graph graph);

    @BindsInstance
    Builder transitRepository(TransitRepository transitRepository);

    /**
     * The immutable scheduled timetable data.
     */
    @BindsInstance
    Builder scheduledTimetableData(ScheduledTimetableData scheduledTimetableData);

    /**
     * The immutable scheduled shape data.
     */
    @BindsInstance
    Builder scheduledShapeData(ScheduledShapeData scheduledShapeData);

    @BindsInstance
    Builder transferRepository(TransferRepository transferRepository);

    @BindsInstance
    Builder regularTransferBuildRepository(
      RegularTransferBuildRepository<NearbyStop> regularTransferBuildRepository
    );

    @BindsInstance
    Builder worldEnvelopeRepository(WorldEnvelopeRepository worldEnvelopeRepository);

    @BindsInstance
    Builder stopConsolidationRepository(
      @Nullable StopConsolidationRepository stopConsolidationRepository
    );

    @BindsInstance
    Builder vehicleParkingRepository(VehicleParkingRepository parkingRepository);

    @BindsInstance
    Builder dataImportIssueSummary(DataImportIssueSummary issueSummary);

    @BindsInstance
    Builder emissionRepository(EmissionRepository emissionRepository);

    @BindsInstance
    Builder taxiRepository(@Nullable TaxiRepository taxiRepository);

    @BindsInstance
    Builder streetDetailsRepository(StreetDetailsRepository streetDetailsRepository);

    @BindsInstance
    Builder empiricalDelayRepository(EmpiricalDelayRepository empiricalDelayRepository);

    @BindsInstance
    Builder schema(@StaticRouteRequestDefaults RouteRequest defaultRouteRequest);

    @BindsInstance
    Builder streetStreetRepository(StreetRepository streetRepository);

    @BindsInstance
    Builder fareServiceFactory(FareServiceFactory fareService);

    @BindsInstance
    Builder scheduledRaptorTransitData(RaptorTransitData scheduledRaptorTransitData);

    ConstructApplicationFactory build();
  }
}
