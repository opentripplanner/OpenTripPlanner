package org.opentripplanner.updater.configure;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;
import org.opentripplanner.core.model.deduplicator.DeduplicatorService;
import org.opentripplanner.core.model.transaction.RepositoryHandle;
import org.opentripplanner.core.model.transaction.UpdateManager;
import org.opentripplanner.ext.carpooling.CarpoolingParameters;
import org.opentripplanner.ext.carpooling.CarpoolingRepository;
import org.opentripplanner.ext.carpooling.corridor.RoutableCarpoolTripResolver;
import org.opentripplanner.ext.carpooling.updater.SiriETCarpoolingUpdater;
import org.opentripplanner.ext.siri.updater.azure.SiriAzureUpdater;
import org.opentripplanner.ext.siri.updater.mqtt.SiriETMqttUpdater;
import org.opentripplanner.ext.vehiclerentalservicedirectory.VehicleRentalServiceDirectoryFetcher;
import org.opentripplanner.ext.vehiclerentalservicedirectory.api.VehicleRentalServiceDirectoryFetcherParameters;
import org.opentripplanner.framework.application.OTPFeature;
import org.opentripplanner.framework.io.OtpHttpClientFactory;
import org.opentripplanner.gbfs.network.GbfsNetworkOverrides;
import org.opentripplanner.routing.api.request.RouteRequest;
import org.opentripplanner.routing.impl.DelegatingTransitAlertServiceImpl;
import org.opentripplanner.service.realtimevehicles.RealtimeVehicleRepository;
import org.opentripplanner.service.realtimevehicles.RealtimeVehicleRepositorySnapshot;
import org.opentripplanner.service.shape.ShapeRepository;
import org.opentripplanner.service.shape.ShapeRepositorySnapshot;
import org.opentripplanner.service.vehicleparking.VehicleParkingRepository;
import org.opentripplanner.service.vehiclerental.VehicleRentalRepository;
import org.opentripplanner.street.api.path.SerializableStreetPath;
import org.opentripplanner.street.graph.Graph;
import org.opentripplanner.street.linking.VertexLinker;
import org.opentripplanner.street.model.openinghours.OpeningHoursCalendarService;
import org.opentripplanner.transit.configure.StaticTransitService;
import org.opentripplanner.transit.elevatorstatus.ElevatorStatusRepository;
import org.opentripplanner.transit.elevatorstatus.ElevatorStatusRepositorySnapshot;
import org.opentripplanner.transit.repository.TimetableRepository;
import org.opentripplanner.transit.repository.TimetableRepositorySnapshot;
import org.opentripplanner.transit.service.TransitRepository;
import org.opentripplanner.transit.service.TransitService;
import org.opentripplanner.transit.transfer.regular.RegularTransferRepository;
import org.opentripplanner.transit.transfer.regular.RegularTransferRepositorySnapshot;
import org.opentripplanner.updater.GraphUpdaterManager;
import org.opentripplanner.updater.GraphWriterService;
import org.opentripplanner.updater.UpdatersParameters;
import org.opentripplanner.updater.alert.TransitAlertProvider;
import org.opentripplanner.updater.alert.gtfs.GtfsRealtimeAlertsUpdater;
import org.opentripplanner.updater.elevator.ElevatorStatusUpdateService;
import org.opentripplanner.updater.elevator.ElevatorStatusUpdater;
import org.opentripplanner.updater.elevator.siri.SiriFmElevatorDataSource;
import org.opentripplanner.updater.spi.GraphUpdater;
import org.opentripplanner.updater.spi.WriteDomain;
import org.opentripplanner.updater.spi.WriteToGraphCallbacks;
import org.opentripplanner.updater.trip.gtfs.GtfsRealTimeTripUpdateAdapter;
import org.opentripplanner.updater.trip.gtfs.updater.http.PollingTripUpdater;
import org.opentripplanner.updater.trip.gtfs.updater.mqtt.MqttGtfsRealtimeUpdater;
import org.opentripplanner.updater.trip.siri.SiriFuzzyTripMatcherCache;
import org.opentripplanner.updater.trip.siri.SiriFuzzyTripMatchingParameters;
import org.opentripplanner.updater.trip.siri.SiriRealTimeTripUpdateAdapter;
import org.opentripplanner.updater.trip.siri.updater.google.SiriETGooglePubsubUpdater;
import org.opentripplanner.updater.vehicle_parking.AvailabilityDataSourceFactory;
import org.opentripplanner.updater.vehicle_parking.VehicleParkingAvailabilityUpdater;
import org.opentripplanner.updater.vehicle_parking.VehicleParkingDataSourceFactory;
import org.opentripplanner.updater.vehicle_parking.VehicleParkingUpdater;
import org.opentripplanner.updater.vehicle_position.PollingVehiclePositionUpdater;
import org.opentripplanner.updater.vehicle_rental.VehicleRentalUpdater;
import org.opentripplanner.updater.vehicle_rental.datasources.VehicleRentalDataSourceFactory;

/**
 * Sets up and starts all the graph updaters.
 * <p>
 * Updaters are instantiated based on the updater parameters contained in UpdaterConfig. Updaters
 * are then setup by providing the graph as a parameter. Finally, the updaters are added to the
 * GraphUpdaterManager.
 */
public class UpdaterConfigurator {

  private final Graph graph;
  private final DeduplicatorService deduplicator;
  private final VertexLinker linker;
  private final TransitRepository transitRepository;

  /** A transit service without real-time data, see {@link StaticTransitService}. */
  private final TransitService staticTransitService;
  private final UpdatersParameters updatersParameters;
  private final RepositoryHandle<
    RealtimeVehicleRepositorySnapshot,
    RealtimeVehicleRepository
  > realtimeVehicleRepositoryHandle;
  private final VehicleRentalRepository vehicleRentalRepository;
  private final GbfsNetworkOverrides gbfsNetworkOverrides;

  /** {@code null} when {@link OTPFeature#CarPooling} is off. */
  @Nullable
  private final CarpoolingRepository carpoolingRepository;

  /** {@code null} when {@link OTPFeature#CarPooling} is off. */
  @Nullable
  private final RoutableCarpoolTripResolver routableCarpoolTripResolver;

  @Nullable
  private final CarpoolingParameters carpoolingParameters;

  private final VehicleParkingRepository parkingRepository;
  private final UpdateManager transitUpdateManager;
  private final UpdateManager streetUpdateManager;
  private final RepositoryHandle<
    ElevatorStatusRepositorySnapshot,
    ElevatorStatusRepository
  > elevatorStatusRepositoryHandle;
  private final Supplier<ElevatorStatusUpdateService> elevatorStatusUpdateService;
  private final RepositoryHandle<
    RegularTransferRepositorySnapshot<SerializableStreetPath, RouteRequest>,
    RegularTransferRepository<SerializableStreetPath>
  > regularTransferRepositoryHandle;
  private final RepositoryHandle<
    TimetableRepositorySnapshot,
    TimetableRepository
  > timetableRepositoryHandle;
  private final RepositoryHandle<ShapeRepositorySnapshot, ShapeRepository> shapeRepositoryHandle;
  private final DelegatingTransitAlertServiceImpl transitAlertService;

  @Nullable
  private SiriFuzzyTripMatcherCache siriFuzzyTripMatcherCache;

  private UpdaterConfigurator(
    Graph graph,
    DeduplicatorService deduplicator,
    VertexLinker linker,
    RepositoryHandle<
      RealtimeVehicleRepositorySnapshot,
      RealtimeVehicleRepository
    > realtimeVehicleRepositoryHandle,
    VehicleRentalRepository vehicleRentalRepository,
    VehicleParkingRepository parkingRepository,
    TransitRepository transitRepository,
    TransitService staticTransitService,
    @Nullable CarpoolingRepository carpoolingRepository,
    @Nullable RoutableCarpoolTripResolver routableCarpoolTripResolver,
    @Nullable CarpoolingParameters carpoolingParameters,
    UpdateManager transitUpdateManager,
    UpdateManager streetUpdateManager,
    RepositoryHandle<TimetableRepositorySnapshot, TimetableRepository> timetableRepositoryHandle,
    RepositoryHandle<ShapeRepositorySnapshot, ShapeRepository> shapeRepositoryHandle,
    RepositoryHandle<
      ElevatorStatusRepositorySnapshot,
      ElevatorStatusRepository
    > elevatorStatusRepositoryHandle,
    Supplier<ElevatorStatusUpdateService> elevatorStatusUpdateService,
    RepositoryHandle<
      RegularTransferRepositorySnapshot<SerializableStreetPath, RouteRequest>,
      RegularTransferRepository<SerializableStreetPath>
    > regularTransferRepositoryHandle,
    DelegatingTransitAlertServiceImpl transitAlertService,
    UpdatersParameters updatersParameters,
    GbfsNetworkOverrides gbfsNetworkOverrides
  ) {
    this.graph = graph;
    this.deduplicator = deduplicator;
    this.linker = linker;
    this.realtimeVehicleRepositoryHandle = realtimeVehicleRepositoryHandle;
    this.vehicleRentalRepository = vehicleRentalRepository;
    this.transitRepository = transitRepository;
    this.staticTransitService = staticTransitService;
    this.updatersParameters = updatersParameters;
    this.parkingRepository = parkingRepository;
    this.transitUpdateManager = transitUpdateManager;
    this.streetUpdateManager = streetUpdateManager;
    this.timetableRepositoryHandle = timetableRepositoryHandle;
    this.shapeRepositoryHandle = shapeRepositoryHandle;
    this.elevatorStatusRepositoryHandle = elevatorStatusRepositoryHandle;
    this.elevatorStatusUpdateService = elevatorStatusUpdateService;
    this.regularTransferRepositoryHandle = regularTransferRepositoryHandle;
    this.carpoolingRepository = carpoolingRepository;
    this.routableCarpoolTripResolver = routableCarpoolTripResolver;
    this.carpoolingParameters = carpoolingParameters;
    this.transitAlertService = transitAlertService;
    this.gbfsNetworkOverrides = gbfsNetworkOverrides;
  }

  public static void configure(
    Graph graph,
    DeduplicatorService deduplicator,
    VertexLinker linker,
    RepositoryHandle<
      RealtimeVehicleRepositorySnapshot,
      RealtimeVehicleRepository
    > realtimeVehicleRepositoryHandle,
    VehicleRentalRepository vehicleRentalRepository,
    VehicleParkingRepository parkingRepository,
    TransitRepository transitRepository,
    TransitService staticTransitService,
    @Nullable CarpoolingRepository carpoolingRepository,
    @Nullable RoutableCarpoolTripResolver routableCarpoolTripResolver,
    @Nullable CarpoolingParameters carpoolingParameters,
    UpdateManager transitUpdateManager,
    UpdateManager streetUpdateManager,
    RepositoryHandle<TimetableRepositorySnapshot, TimetableRepository> timetableRepositoryHandle,
    RepositoryHandle<ShapeRepositorySnapshot, ShapeRepository> shapeRepositoryHandle,
    RepositoryHandle<
      ElevatorStatusRepositorySnapshot,
      ElevatorStatusRepository
    > elevatorStatusRepositoryHandle,
    Supplier<ElevatorStatusUpdateService> elevatorStatusUpdateService,
    RepositoryHandle<
      RegularTransferRepositorySnapshot<SerializableStreetPath, RouteRequest>,
      RegularTransferRepository<SerializableStreetPath>
    > regularTransferRepositoryHandle,
    DelegatingTransitAlertServiceImpl transitAlertService,
    UpdatersParameters updatersParameters,
    GbfsNetworkOverrides gbfsNetworkOverrides
  ) {
    new UpdaterConfigurator(
      graph,
      deduplicator,
      linker,
      realtimeVehicleRepositoryHandle,
      vehicleRentalRepository,
      parkingRepository,
      transitRepository,
      staticTransitService,
      carpoolingRepository,
      routableCarpoolTripResolver,
      carpoolingParameters,
      transitUpdateManager,
      streetUpdateManager,
      timetableRepositoryHandle,
      shapeRepositoryHandle,
      elevatorStatusRepositoryHandle,
      elevatorStatusUpdateService,
      regularTransferRepositoryHandle,
      transitAlertService,
      updatersParameters,
      gbfsNetworkOverrides
    ).configure();
  }

  private void configure() {
    List<GraphUpdater<?>> updaters = new ArrayList<>();

    updaters.addAll(createUpdatersFromConfig());

    updaters.addAll(
      // Setup updaters using the VehicleRentalServiceDirectoryFetcher(Sandbox)
      fetchVehicleRentalServicesFromOnlineDirectory(
        updatersParameters.getVehicleRentalServiceDirectoryFetcherParameters()
      )
    );

    // Register the alert service of each updater that provides one into the application-wide
    // aggregating alert service.
    for (var it : updaters) {
      if (it instanceof TransitAlertProvider provider) {
        transitAlertService.addDelegate(provider.getTransitAlertService());
      }
    }

    var transitWriterService = GraphWriterService.forTransitDomain(
      transitUpdateManager,
      timetableRepositoryHandle,
      realtimeVehicleRepositoryHandle,
      shapeRepositoryHandle,
      elevatorStatusRepositoryHandle,
      regularTransferRepositoryHandle,
      transitRepository
    );
    var streetWriterService = GraphWriterService.forStreetDomain(streetUpdateManager, graph);
    var updaterManager = new GraphUpdaterManager(
      new WriteToGraphCallbacks()
        .with(WriteDomain.TRANSIT, transitWriterService)
        .with(WriteDomain.STREET, streetWriterService),
      () -> {
        try {
          transitWriterService.stop();
        } finally {
          streetWriterService.stop();
        }
      },
      updaters
    );

    updaterManager.startUpdaters();

    // Stop the updater manager if it contains nothing
    if (updaterManager.numberOfUpdaters() == 0) {
      updaterManager.stop();
    }
    // Otherwise add it to the graph
    else {
      transitRepository.initUpdaterManager(updaterManager);
    }
  }

  public static void shutdownGraph(TransitRepository transitRepository) {
    GraphUpdaterManager updaterManager = transitRepository.getUpdaterManager();
    if (updaterManager != null) {
      updaterManager.stop();
    }
  }

  /* private methods */

  /**
   * Use the online UpdaterDirectoryService to fetch VehicleRental updaters.
   */
  private List<GraphUpdater<?>> fetchVehicleRentalServicesFromOnlineDirectory(
    VehicleRentalServiceDirectoryFetcherParameters parameters
  ) {
    if (parameters == null) {
      return List.of();
    }
    return VehicleRentalServiceDirectoryFetcher.createUpdatersFromEndpoint(
      parameters,
      gbfsNetworkOverrides,
      linker,
      vehicleRentalRepository
    );
  }

  /**
   * @return a list of GraphUpdaters created from the configuration
   */
  private List<GraphUpdater<?>> createUpdatersFromConfig() {
    OpeningHoursCalendarService openingHoursCalendarService =
      graph.getOpeningHoursCalendarService();

    List<GraphUpdater<?>> updaters = new ArrayList<>();

    if (!updatersParameters.getVehicleRentalParameters().isEmpty()) {
      int maxHttpConnections = updatersParameters.getVehicleRentalParameters().size();
      var otpHttpClientFactory = new OtpHttpClientFactory(maxHttpConnections);
      for (var configItem : updatersParameters.getVehicleRentalParameters()) {
        var source = VehicleRentalDataSourceFactory.create(
          configItem.sourceParameters(),
          otpHttpClientFactory
        );
        updaters.add(new VehicleRentalUpdater(configItem, source, linker, vehicleRentalRepository));
      }
    }
    for (var configItem : updatersParameters.getGtfsRealtimeAlertsUpdaterParameters()) {
      updaters.add(new GtfsRealtimeAlertsUpdater(configItem));
    }
    for (var configItem : updatersParameters.getPollingStoptimeUpdaterParameters()) {
      updaters.add(new PollingTripUpdater(configItem, provideGtfsAdapter()));
    }
    for (var configItem : updatersParameters.getVehiclePositionsUpdaterParameters()) {
      updaters.add(new PollingVehiclePositionUpdater(configItem));
    }
    for (var configItem : updatersParameters.getSiriETUpdaterParameters()) {
      updaters.add(
        SiriUpdaterModule.createSiriETUpdater(
          configItem,
          provideSiriAdapter(configItem.fuzzyTripMatching())
        )
      );
    }
    if (OTPFeature.CarPooling.isOn()) {
      for (var configItem : updatersParameters.getSiriETCarpoolingUpdaterParameters()) {
        updaters.add(
          new SiriETCarpoolingUpdater(
            configItem,
            carpoolingRepository,
            routableCarpoolTripResolver,
            carpoolingParameters
          )
        );
      }
    }
    for (var configItem : updatersParameters.getSiriETLiteUpdaterParameters()) {
      updaters.add(
        SiriUpdaterModule.createSiriETUpdater(
          configItem,
          provideSiriAdapter(configItem.fuzzyTripMatching())
        )
      );
    }
    for (var configItem : updatersParameters.getSiriETGooglePubsubUpdaterParameters()) {
      updaters.add(
        new SiriETGooglePubsubUpdater(
          configItem,
          provideSiriAdapter(configItem.fuzzyTripMatching())
        )
      );
    }
    for (var configItem : updatersParameters.getSiriSXUpdaterParameters()) {
      updaters.add(SiriUpdaterModule.createSiriSXUpdater(configItem));
    }
    for (var configItem : updatersParameters.getSiriSXLiteUpdaterParameters()) {
      updaters.add(SiriUpdaterModule.createSiriSXUpdater(configItem));
    }
    for (var configItem : updatersParameters.getSiriFmElevatorUpdaterParameters()) {
      updaters.add(
        new ElevatorStatusUpdater(
          configItem,
          new SiriFmElevatorDataSource(configItem),
          elevatorStatusUpdateService.get()
        )
      );
    }
    for (var configItem : updatersParameters.getMqttGtfsRealtimeUpdaterParameters()) {
      updaters.add(new MqttGtfsRealtimeUpdater(configItem, provideGtfsAdapter()));
    }
    for (var configItem : updatersParameters.getVehicleParkingUpdaterParameters()) {
      switch (configItem.updateType()) {
        case FULL -> {
          var source = VehicleParkingDataSourceFactory.create(
            configItem,
            openingHoursCalendarService
          );
          updaters.add(new VehicleParkingUpdater(configItem, source, linker, parkingRepository));
        }
        case AVAILABILITY_ONLY -> {
          var source = AvailabilityDataSourceFactory.create(configItem);
          updaters.add(
            new VehicleParkingAvailabilityUpdater(configItem, source, parkingRepository)
          );
        }
      }
    }
    for (var configItem : updatersParameters.getSiriAzureETUpdaterParameters()) {
      updaters.add(
        SiriAzureUpdater.createETUpdater(
          configItem,
          provideSiriAdapter(configItem.getFuzzyMatching())
        )
      );
    }
    for (var configItem : updatersParameters.getSiriAzureSXUpdaterParameters()) {
      updaters.add(SiriAzureUpdater.createSXUpdater(configItem));
    }
    for (var configItem : updatersParameters.getMqttSiriETUpdaterParameters()) {
      updaters.add(
        new SiriETMqttUpdater(configItem, provideSiriAdapter(configItem.fuzzyTripMatching()))
      );
    }

    return updaters;
  }

  private SiriRealTimeTripUpdateAdapter provideSiriAdapter(
    SiriFuzzyTripMatchingParameters fuzzyTripMatching
  ) {
    var cache = fuzzyTripMatching.enabled() ? siriFuzzyTripMatcherCache() : null;
    return new SiriRealTimeTripUpdateAdapter(
      transitRepository,
      deduplicator,
      cache,
      fuzzyTripMatching
    );
  }

  private SiriFuzzyTripMatcherCache siriFuzzyTripMatcherCache() {
    if (siriFuzzyTripMatcherCache == null) {
      siriFuzzyTripMatcherCache = SiriFuzzyTripMatcherCache.create(staticTransitService);
    }
    return siriFuzzyTripMatcherCache;
  }

  private GtfsRealTimeTripUpdateAdapter provideGtfsAdapter() {
    return new GtfsRealTimeTripUpdateAdapter(transitRepository, deduplicator, () ->
      LocalDate.now(transitRepository.getTimeZone())
    );
  }
}
