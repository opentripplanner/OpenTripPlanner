package org.opentripplanner.standalone.configure;

import io.micrometer.core.instrument.Metrics;
import io.micrometer.prometheusmetrics.PrometheusConfig;
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry;
import java.util.Objects;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.opentripplanner.core.model.deduplicator.DeduplicatorService;
import org.opentripplanner.core.model.transaction.RepositoryHandle;
import org.opentripplanner.datastore.api.DataSource;
import org.opentripplanner.ext.actuatorconfig.resource.ActuatorConfigResource;
import org.opentripplanner.ext.carpooling.CarpoolingParameters;
import org.opentripplanner.ext.carpooling.CarpoolingRepository;
import org.opentripplanner.ext.carpooling.corridor.RoutableCarpoolTripResolver;
import org.opentripplanner.ext.emission.EmissionRepository;
import org.opentripplanner.ext.empiricaldelay.EmpiricalDelayRepository;
import org.opentripplanner.ext.stopconsolidation.StopConsolidationRepository;
import org.opentripplanner.ext.taxi.TaxiRepository;
import org.opentripplanner.framework.application.LogMDCSupport;
import org.opentripplanner.framework.application.OTPFeature;
import org.opentripplanner.graph_builder.GraphBuilder;
import org.opentripplanner.graph_builder.GraphBuilderDataSources;
import org.opentripplanner.graph_builder.issue.api.DataImportIssueSummary;
import org.opentripplanner.place.api.NearbyStop;
import org.opentripplanner.raptor.RaptorServiceFactory;
import org.opentripplanner.routing.algorithm.raptoradapter.transit.RaptorTransitData;
import org.opentripplanner.routing.algorithm.raptoradapter.transit.TripSchedule;
import org.opentripplanner.routing.algorithm.raptoradapter.transit.mappers.RaptorTransitDataMapper;
import org.opentripplanner.routing.fares.FareServiceFactory;
import org.opentripplanner.routing.util.EllipsoidUtils;
import org.opentripplanner.service.realtimevehicles.RealtimeVehicleRepository;
import org.opentripplanner.service.realtimevehicles.RealtimeVehicleRepositorySnapshot;
import org.opentripplanner.service.shape.ScheduledShapeData;
import org.opentripplanner.service.shape.dataimport.ShapeDataImport;
import org.opentripplanner.service.vehicleparking.VehicleParkingRepository;
import org.opentripplanner.service.vehicleparking.VehicleParkingService;
import org.opentripplanner.service.vehiclerental.VehicleRentalRepository;
import org.opentripplanner.service.worldenvelope.WorldEnvelopeRepository;
import org.opentripplanner.standalone.config.BuildConfig;
import org.opentripplanner.standalone.config.CommandLineParameters;
import org.opentripplanner.standalone.config.ConfigModel;
import org.opentripplanner.standalone.config.DebugUiConfig;
import org.opentripplanner.standalone.config.OtpConfig;
import org.opentripplanner.standalone.config.RouterConfig;
import org.opentripplanner.standalone.server.ActuatorApiComponents;
import org.opentripplanner.standalone.server.ActuatorWebApplication;
import org.opentripplanner.standalone.server.GrizzlyServer;
import org.opentripplanner.standalone.server.GrizzlyServer.ActuatorEndpoint;
import org.opentripplanner.standalone.server.JerseyComponents;
import org.opentripplanner.standalone.server.OTPWebApplication;
import org.opentripplanner.street.StreetRepository;
import org.opentripplanner.street.graph.Graph;
import org.opentripplanner.street.linking.VertexLinker;
import org.opentripplanner.street.service.osminfo.OsmInfoGraphBuildRepository;
import org.opentripplanner.street.service.streetdetails.StreetDetailsRepository;
import org.opentripplanner.transfer.regular.TransferRepository;
import org.opentripplanner.transit.dataimport.TimetableDataImport;
import org.opentripplanner.transit.repository.ScheduledTimetableData;
import org.opentripplanner.transit.service.TransitRepository;
import org.opentripplanner.transit.transfer.regular.RegularTransferBuildRepository;
import org.opentripplanner.updater.configure.UpdaterConfigurator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * This class is responsible for creating the top level services like the {@link OTPWebApplication}
 * and {@link GraphBuilder}. The purpose of this class is to wire the application, creating the
 * necessary Services and modules and putting them together. It is NOT responsible for starting or
 * running the application. The whole idea of this class is to separate application construction
 * from running it.
 * <p>
 * The top level construction class(this class) may delegate to other construction classes to
 * inject configuration and services into submodules. An instance of this class is created using the
 * {@link LoadApplication} - An application is constructed AFTER config and input files are loaded.
 * <p>
 * THIS CLASS IS NOT THREAD SAFE - THE APPLICATION SHOULD BE CREATED IN ONE THREAD. The
 * constructor performs the heavy Raptor data mapping before handing results to Dagger; all other
 * wiring is fast (no IO beyond config file reads).
 */
public class ConstructApplication {

  private static final Logger LOG = LoggerFactory.getLogger(ConstructApplication.class);

  private final CommandLineParameters cli;
  private final GraphBuilderDataSources graphBuilderDataSources;
  /**
   * The OSM Info is injected into the graph-builder, but not the web-server; Hence not part of the
   * application context.
   */
  private final OsmInfoGraphBuildRepository osmInfoGraphBuildRepository;
  private final ConstructApplicationFactory factory;

  /**
   * The mutable scheduled data of the graph build. Only kept if a graph is going to be built (and
   * saved); otherwise it is converted into the immutable scheduled data and released, so the
   * scheduled data is not held twice while the server runs.
   */
  @Nullable
  private final TimetableDataImport timetableDataImport;

  /**
   * The mutable shape data of the graph build, kept under the same conditions as TimetableDataImport.
   */
  @Nullable
  private final ShapeDataImport shapeDataImport;

  /**
   * Create a new OTP configuration instance for a given directory.
   */
  ConstructApplication(
    CommandLineParameters cli,
    Graph graph,
    OsmInfoGraphBuildRepository osmInfoGraphBuildRepository,
    StreetDetailsRepository streetDetailsRepository,
    TransitRepository transitRepository,
    TimetableDataImport timetableDataImport,
    ShapeDataImport shapeDataImport,
    TransferRepository transferRepository,
    RegularTransferBuildRepository<NearbyStop> regularTransferBuildRepository,
    WorldEnvelopeRepository worldEnvelopeRepository,
    ConfigModel config,
    GraphBuilderDataSources graphBuilderDataSources,
    DataImportIssueSummary issueSummary,
    @Nullable EmissionRepository emissionRepository,
    @Nullable TaxiRepository taxiRepository,
    @Nullable EmpiricalDelayRepository empiricalDelayRepository,
    VehicleParkingRepository vehicleParkingRepository,
    @Nullable StopConsolidationRepository stopConsolidationRepository,
    StreetRepository streetRepository,
    FareServiceFactory fareServiceFactory
  ) {
    this.cli = cli;
    boolean buildGraph = cli.doBuildStreet() || cli.doBuildTransit();
    this.timetableDataImport = buildGraph ? timetableDataImport : null;
    this.shapeDataImport = buildGraph ? shapeDataImport : null;
    this.graphBuilderDataSources = graphBuilderDataSources;
    this.osmInfoGraphBuildRepository = osmInfoGraphBuildRepository;

    // Compute Raptor data before Dagger construction so it can be injected as instances.
    // This is intentionally done here rather than in a Dagger provider because the mapping
    // is heavy and should not run inside the DI container's initialization.
    var tuningParameters = config.routerConfig().transitTuningConfig();
    // The immutable scheduled data.
    // Converting freezes the timetable data import, so when a graph is going to be built it is not
    // converted: it is still empty here and must stay modifiable for the graph build. The server
    // then starts without scheduled data, like it starts without Raptor data, see #7948.
    var scheduledTimetableData = buildGraph
      ? ScheduledTimetableData.empty()
      : timetableDataImport.toScheduledTimetableData();
    // The shape data follows the timetable data: empty while a graph is built.
    var scheduledShapeData = buildGraph
      ? ScheduledShapeData.empty()
      : shapeDataImport.toScheduledShapeData();
    if (scheduledTimetableData.getTripCalendars().isEmpty() || !transitRepository.isIndexed()) {
      LOG.warn(
        "Cannot create Raptor data, that requires the graph to have transit data and be indexed."
      );
    }
    LOG.info("Creating transit layer for Raptor routing.");
    transitRepository.initRaptorTransitData(
      RaptorTransitDataMapper.map(tuningParameters, transitRepository, scheduledTimetableData)
    );
    var scheduledRaptorTransitData = new RaptorTransitData(
      transitRepository.getRaptorTransitData()
    );

    ConstructApplicationFactory.Builder builder = DaggerConstructApplicationFactory.builder();
    this.factory = builder
      .configModel(config)
      .graph(graph)
      .streetDetailsRepository(streetDetailsRepository)
      .transitRepository(transitRepository)
      .scheduledTimetableData(scheduledTimetableData)
      .scheduledShapeData(scheduledShapeData)
      .transferRepository(transferRepository)
      .regularTransferBuildRepository(regularTransferBuildRepository)
      .worldEnvelopeRepository(worldEnvelopeRepository)
      .vehicleParkingRepository(vehicleParkingRepository)
      .emissionRepository(emissionRepository)
      .taxiRepository(taxiRepository)
      .empiricalDelayRepository(empiricalDelayRepository)
      .dataImportIssueSummary(issueSummary)
      .stopConsolidationRepository(stopConsolidationRepository)
      .streetStreetRepository(streetRepository)
      .schema(config.routerConfig().routingRequestDefaults())
      .fareServiceFactory(fareServiceFactory)
      .scheduledRaptorTransitData(scheduledRaptorTransitData)
      .build();
  }

  public ConstructApplicationFactory getFactory() {
    return factory;
  }

  /**
   * Create a new Grizzly server - call this method once, the new instance is created every time
   * this method is called.
   */
  public GrizzlyServer createGrizzlyServer() {
    LOG.info("Wiring up and configuring server.");
    setupTransitRoutingServer();

    // The actuator config API is an internal API, served on the actuator port if there is one
    var actuatorConfig = createActuatorConfigApi();

    return switch (cli.actuatorApiPlacement(OTPFeature.ActuatorAPI.isOn())) {
      case DISABLED -> createServer(actuatorConfig, null);
      case MAIN_PORT -> createServer(createActuatorApi().plus(actuatorConfig), null);
      case SEPARATE_PORT -> createServer(
        JerseyComponents.EMPTY,
        new ActuatorEndpoint(
          new ActuatorWebApplication(
            this::requestScopedFactory,
            createActuatorApi().plus(actuatorConfig)
          ),
          cli.actuatorPort
        )
      );
    };
  }

  private static JerseyComponents createActuatorConfigApi() {
    return OTPFeature.ActuatorConfigApi.isOn()
      ? new JerseyComponents(Set.of(ActuatorConfigResource.class), Set.of())
      : JerseyComponents.EMPTY;
  }

  /**
   * Create the default graph builder.
   */
  public GraphBuilder createGraphBuilder() {
    LOG.info("Wiring up and configuring graph builder task.");
    return GraphBuilder.create(
      buildConfig(),
      otpConfig().gbfsNetworks,
      graphBuilderDataSources,
      graph(),
      osmInfoGraphBuildRepository,
      factory.streetDetailsRepository(),
      fareServiceFactory(),
      factory.streetRepository(),
      factory.transitRepository(),
      timetableDataImport(),
      shapeDataImport(),
      factory.transferRepository(),
      factory.regularTransferBuildRepository(),
      factory.worldEnvelopeRepository(),
      factory.vehicleParkingRepository(),
      factory.emissionRepository(),
      factory.taxiRepository(),
      factory.empiricalDelayRepository(),
      factory.stopConsolidationRepository(),
      cli.doLoadStreetGraph(),
      cli.doSaveStreetGraph()
    );
  }

  /**
   * The output data source to use for saving the serialized graph.
   * <p>
   * This method will return {@code null} if the graph should NOT be saved. The business logic to
   * make that decision is in the {@link GraphBuilderDataSources}.
   */
  @Nullable
  public DataSource graphOutputDataSource() {
    return graphBuilderDataSources.getOutputGraph();
  }

  public GraphBuilderDataSources graphBuilderDataSources() {
    return graphBuilderDataSources;
  }

  private GrizzlyServer createServer(
    JerseyComponents additionalComponents,
    @Nullable ActuatorEndpoint actuatorEndpoint
  ) {
    return new GrizzlyServer(
      cli,
      new OTPWebApplication(
        routerConfig().server(),
        this::requestScopedFactory,
        additionalComponents
      ),
      actuatorEndpoint,
      routerConfig().server().apiProcessingTimeout()
    );
  }

  /**
   * Create the Actuator API with its Prometheus registry. Call this once: the registry is added to
   * the global registry, so it collects the metrics of all of OTP.
   */
  private static JerseyComponents createActuatorApi() {
    var prometheusRegistry = new PrometheusMeterRegistry(PrometheusConfig.DEFAULT);
    Metrics.globalRegistry.add(prometheusRegistry);
    return ActuatorApiComponents.create(prometheusRegistry);
  }

  private void setupTransitRoutingServer() {
    enableRequestTraceLogging();
    createMetricsLogging();

    // Repositories must be registered before the updaters start writing, not lazily by the first
    // request - registration is not thread-safe.
    factory.regularTransferRepositoryHandle();

    /* Create updater modules from JSON config. */
    UpdaterConfigurator.configure(
      graph(),
      deduplicatorService(),
      vertexLinker(),
      realtimeVehicleRepositoryHandle(),
      vehicleRentalRepository(),
      vehicleParkingRepository(),
      transitRepository(),
      factory.transitService(),
      carpoolingRepository(),
      routableCarpoolTripResolver(),
      carpoolingParameters(),
      factory.transitUpdateManager(),
      factory.streetUpdateManager(),
      factory.timetableRepositoryHandle(),
      factory.shapeRepositoryHandle(),
      factory.transitAlertService(),
      routerConfig().updaterConfig(),
      otpConfig().gbfsNetworks
    );

    // Start application warmup — runs routing queries to warm up the application
    factory.warmupLauncher().start();

    initEllipsoidToGeoidDifference();

    if (OTPFeature.SandboxAPIGeocoder.isOn()) {
      LOG.info("Initializing geocoder");
      // eagerly initialize the geocoder
      this.factory.luceneIndex();
    }
  }

  private void initEllipsoidToGeoidDifference() {
    try {
      var c = factory.worldEnvelopeService().envelope().orElseThrow().center();
      double value = EllipsoidUtils.computeEllipsoidToGeoidDifference(c.latitude(), c.longitude());
      graph().initEllipsoidToGeoidDifference(value, c.latitude(), c.longitude());
    } catch (Exception e) {
      LOG.error("Error computing ellipsoid/geoid difference");
    }
  }

  public TransitRepository transitRepository() {
    return factory.transitRepository();
  }

  public TimetableDataImport timetableDataImport() {
    return Objects.requireNonNull(
      timetableDataImport,
      "The timetable data import is only available when building a graph."
    );
  }

  public ShapeDataImport shapeDataImport() {
    return Objects.requireNonNull(
      shapeDataImport,
      "The shape data import is only available when building a graph."
    );
  }

  public TransferRepository transferRepository() {
    return factory.transferRepository();
  }

  public RegularTransferBuildRepository<NearbyStop> regularTransferBuildRepository() {
    return factory.regularTransferBuildRepository();
  }

  @Nullable
  public CarpoolingRepository carpoolingRepository() {
    return factory.carpoolingRepository();
  }

  @Nullable
  public RoutableCarpoolTripResolver routableCarpoolTripResolver() {
    return factory.routableCarpoolTripResolver();
  }

  @Nullable
  public CarpoolingParameters carpoolingParameters() {
    return factory.carpoolingParameters();
  }

  public DataImportIssueSummary dataImportIssueSummary() {
    return factory.dataImportIssueSummary();
  }

  public OsmInfoGraphBuildRepository osmInfoGraphBuildRepository() {
    return osmInfoGraphBuildRepository;
  }

  public StopConsolidationRepository stopConsolidationRepository() {
    return factory.stopConsolidationRepository();
  }

  public StreetRepository streetRepository() {
    return factory.streetRepository();
  }

  public RepositoryHandle<
    RealtimeVehicleRepositorySnapshot,
    RealtimeVehicleRepository
  > realtimeVehicleRepositoryHandle() {
    return factory.realtimeVehicleRepositoryHandle();
  }

  public VehicleRentalRepository vehicleRentalRepository() {
    return factory.vehicleRentalRepository();
  }

  public VehicleParkingService vehicleParkingService() {
    return factory.vehicleParkingService();
  }

  public VehicleParkingRepository vehicleParkingRepository() {
    return factory.vehicleParkingRepository();
  }

  public Graph graph() {
    return factory.graph();
  }

  public VertexLinker vertexLinker() {
    return factory.vertexLinker();
  }

  public DeduplicatorService deduplicatorService() {
    return factory.deduplicatorService();
  }

  public WorldEnvelopeRepository worldEnvelopeRepository() {
    return factory.worldEnvelopeRepository();
  }

  public OtpConfig otpConfig() {
    return factory.config().otpConfig();
  }

  public RouterConfig routerConfig() {
    return factory.config().routerConfig();
  }

  public BuildConfig buildConfig() {
    return factory.config().buildConfig();
  }

  public DebugUiConfig debugUiConfig() {
    return factory.config().debugUiConfig();
  }

  public RaptorServiceFactory<TripSchedule> raptorServiceFactory() {
    return factory.raptorServiceFactory();
  }

  private RequestScopedFactory requestScopedFactory() {
    return factory.requestScopedFactoryBuilder().build();
  }

  private void enableRequestTraceLogging() {
    if (routerConfig().server().requestTraceLoggingEnabled()) {
      LogMDCSupport.enable();
    }
  }

  private void createMetricsLogging() {
    factory.metricsLogging();
  }

  @Nullable
  public EmissionRepository emissionRepository() {
    return factory.emissionRepository();
  }

  @Nullable
  public TaxiRepository taxiRepository() {
    return factory.taxiRepository();
  }

  public StreetDetailsRepository streetDetailsRepository() {
    return factory.streetDetailsRepository();
  }

  @Nullable
  public EmpiricalDelayRepository empiricalDelayRepository() {
    return factory.empiricalDelayRepository();
  }

  public FareServiceFactory fareServiceFactory() {
    return factory.fareServiceFactory();
  }
}
