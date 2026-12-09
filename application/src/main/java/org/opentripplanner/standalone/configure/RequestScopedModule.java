package org.opentripplanner.standalone.configure;

import dagger.Module;
import dagger.Provides;
import io.micrometer.core.instrument.Metrics;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.opentripplanner.apis.gtfs.GtfsApiParameters;
import org.opentripplanner.apis.gtfs.GtfsGraphQLRequestContext;
import org.opentripplanner.apis.transmodel.TransmodelAPIParameters;
import org.opentripplanner.apis.transmodel.TransmodelGraphQLRequestContext;
import org.opentripplanner.core.framework.transaction.configure.TransitDomain;
import org.opentripplanner.core.model.transaction.RepositoryHandle;
import org.opentripplanner.core.model.transaction.RepositoryRegistry;
import org.opentripplanner.core.model.transaction.TransactionScope;
import org.opentripplanner.ext.carpooling.CarpoolingService;
import org.opentripplanner.ext.dataoverlay.configuration.DataOverlayParameterBindings;
import org.opentripplanner.ext.flex.FlexParameters;
import org.opentripplanner.ext.interactivelauncher.api.LauncherRequestDecorator;
import org.opentripplanner.ext.ojp.parameters.OjpApiParameters;
import org.opentripplanner.ext.ojp.parameters.TriasApiParameters;
import org.opentripplanner.ext.realtimeresolver.RealtimeResolver;
import org.opentripplanner.ext.ridehailing.RideHailingService;
import org.opentripplanner.ext.sorlandsbanen.SorlandsbanenNorwayService;
import org.opentripplanner.ext.stopconsolidation.StopConsolidationService;
import org.opentripplanner.ext.taxi.TaxiService;
import org.opentripplanner.framework.application.OTPFeature;
import org.opentripplanner.place.api.NearbyStop;
import org.opentripplanner.raptor.RaptorServiceFactory;
import org.opentripplanner.routing.algorithm.filterchain.ext.EmissionDecorator;
import org.opentripplanner.routing.algorithm.filterchain.framework.spi.ItineraryDecorator;
import org.opentripplanner.routing.algorithm.raptoradapter.transit.TripSchedule;
import org.opentripplanner.routing.api.RoutingService;
import org.opentripplanner.routing.api.request.RouteRequest;
import org.opentripplanner.routing.linking.LinkingContextFactory;
import org.opentripplanner.routing.refetch.ItineraryRefetchService;
import org.opentripplanner.routing.service.DefaultRoutingService;
import org.opentripplanner.routing.services.TransitAlertService;
import org.opentripplanner.routing.via.ViaCoordinateTransferFactory;
import org.opentripplanner.service.realtimevehicles.RealtimeVehicleRepository;
import org.opentripplanner.service.realtimevehicles.RealtimeVehicleRepositorySnapshot;
import org.opentripplanner.service.realtimevehicles.RealtimeVehicleService;
import org.opentripplanner.service.realtimevehicles.internal.DefaultRealtimeVehicleService;
import org.opentripplanner.service.shape.ShapeRepository;
import org.opentripplanner.service.shape.ShapeRepositorySnapshot;
import org.opentripplanner.service.shape.ShapeService;
import org.opentripplanner.service.shape.internal.DefaultShapeService;
import org.opentripplanner.service.vehiclerental.VehicleRentalService;
import org.opentripplanner.standalone.api.HttpRequestScoped;
import org.opentripplanner.standalone.config.RouterConfig;
import org.opentripplanner.standalone.config.routerconfig.TransitRoutingConfig;
import org.opentripplanner.standalone.config.routerconfig.VectorTileConfig;
import org.opentripplanner.street.graph.Graph;
import org.opentripplanner.street.service.StreetLimitationParametersService;
import org.opentripplanner.street.service.streetdetails.StreetDetailsService;
import org.opentripplanner.transfer.regular.FlexTransferService;
import org.opentripplanner.transit.elevatorstatus.ElevatorStatusRepository;
import org.opentripplanner.transit.elevatorstatus.ElevatorStatusRepositorySnapshot;
import org.opentripplanner.transit.elevatorstatus.ElevatorStatusService;
import org.opentripplanner.transit.elevatorstatus.configure.ElevatorStatusFactory;
import org.opentripplanner.transit.repository.TimetableRepository;
import org.opentripplanner.transit.repository.TimetableRepositorySnapshot;
import org.opentripplanner.transit.service.DefaultTransitService;
import org.opentripplanner.transit.service.TransitRepository;
import org.opentripplanner.transit.service.TransitService;
import org.opentripplanner.transit.transfer.regular.RegularTransferRepository;
import org.opentripplanner.transit.transfer.regular.RegularTransferRepositorySnapshot;
import org.opentripplanner.transit.transfer.regular.api.report.RegularTransferCacheReport;

/**
 * Provides the bindings that live inside {@link RequestScopedFactory}. A single
 * {@link TransactionScope} is captured once per request, and every other binding here is derived
 * from that same scope, so they all see a consistent, pinned view of real-time data.
 * <p>
 * Every {@code @Provides} method below <b>must</b> also be annotated {@link HttpRequestScoped}
 * (enforced by {@link RequestScopedModuleTest}). Without it, Dagger treats the binding as unscoped
 * and re-invokes the provider — constructing a brand-new instance — every single time something
 * depends on that type, even within the same {@link RequestScopedFactory} instance. That matters
 * because {@link org.opentripplanner.standalone.server.DaggerToJerseyBridge} registers a separate
 * HK2 accessor lambda for every binding here, and different resources handling the same HTTP
 * request pull from those lambdas lazily, at different times. An unscoped binding would let two
 * resources in one request each trigger a fresh call and get two different instances — e.g. two
 * {@link TransitService}s each wrapping a different {@code
 * TimetableRepositorySnapshot} if real-time data changed in between. {@code @HttpRequestScoped} is
 * what turns "derived from the same scope" into an actual guarantee: one instance per request,
 * shared by every consumer, instead of silently rebuilt on each lookup.
 */
@Module
public class RequestScopedModule {

  /**
   * The request scope is captured from the transit domain's registry only: the street domain's
   * registry holds no transactional repositories yet. When street repositories are migrated onto
   * the transaction framework, requests will need one scope per registry.
   */
  @Provides
  @HttpRequestScoped
  static TransactionScope transactionScope(@TransitDomain RepositoryRegistry repositoryRegistry) {
    return repositoryRegistry.scope();
  }

  @Provides
  @HttpRequestScoped
  static TransitService transitService(
    TransitRepository transitRepository,
    RepositoryHandle<TimetableRepositorySnapshot, TimetableRepository> timetableRepositoryHandle,
    TransactionScope transactionScope
  ) {
    var timetableSnapshot = timetableRepositoryHandle.repositorySnapshot(transactionScope);
    return new DefaultTransitService(transitRepository, timetableSnapshot);
  }

  /**
   * The regular-transfer snapshot of this request's {@link TransactionScope}, so the transfers
   * used for routing and the paths recovered for the itineraries come from the same snapshot.
   */
  @Provides
  @HttpRequestScoped
  static RegularTransferRepositorySnapshot<NearbyStop, RouteRequest> regularTransfers(
    RepositoryHandle<
      RegularTransferRepositorySnapshot<NearbyStop, RouteRequest>,
      RegularTransferRepository<NearbyStop>
    > regularTransferRepositoryHandle,
    TransactionScope transactionScope
  ) {
    return regularTransferRepositoryHandle.repositorySnapshot(transactionScope);
  }

  /**
   * The elevator status of this request's {@link TransactionScope}. It is the committed status, so
   * it may lag shortly behind the status set on the street edges, which changes at once.
   */
  @Provides
  @HttpRequestScoped
  static ElevatorStatusService elevatorStatusService(
    RepositoryHandle<
      ElevatorStatusRepositorySnapshot,
      ElevatorStatusRepository
    > elevatorStatusRepositoryHandle,
    TransactionScope transactionScope
  ) {
    return ElevatorStatusFactory.createService(
      elevatorStatusRepositoryHandle.repositorySnapshot(transactionScope)
    );
  }

  /** The report of the cache of the Raptor transfers, for the report API. */
  @Provides
  @HttpRequestScoped
  static RegularTransferCacheReport regularTransferCacheReport(
    RegularTransferRepositorySnapshot<NearbyStop, RouteRequest> regularTransfers
  ) {
    return regularTransfers.cacheReport();
  }

  @Provides
  @Nullable
  @HttpRequestScoped
  RealtimeResolver realTimeResolver(
    ItineraryRefetchService itineraryRefetchService,
    TransitService transitService,
    ShapeService shapeService,
    TransitAlertService transitAlertService
  ) {
    return OTPFeature.RealtimeResolver.isOn()
      ? new RealtimeResolver(
          itineraryRefetchService,
          transitService,
          shapeService,
          transitAlertService
        )
      : null;
  }

  @Provides
  @HttpRequestScoped
  static ItineraryRefetchService itineraryRefetchService(
    Graph graph,
    TransitService transitService,
    ShapeService shapeService,
    TransitAlertService transitAlertService,
    RegularTransferRepositorySnapshot<NearbyStop, RouteRequest> regularTransfers,
    StreetDetailsService streetDetailsService,
    LinkingContextFactory linkingContextFactory,
    StreetLimitationParametersService streetLimitationParametersService
  ) {
    return new ItineraryRefetchService(
      graph,
      transitService,
      shapeService,
      transitAlertService,
      regularTransfers,
      streetDetailsService,
      linkingContextFactory,
      streetLimitationParametersService
    );
  }

  @Provides
  @HttpRequestScoped
  static RouteRequest defaultRouteRequest(
    RouterConfig routerConfig,
    LauncherRequestDecorator launcherRequestDecorator
  ) {
    return launcherRequestDecorator.intercept(routerConfig.routingRequestDefaults());
  }

  @Provides
  @HttpRequestScoped
  static VectorTileConfig vectorTileConfig(RouterConfig routerConfig) {
    return routerConfig.vectorTileConfig();
  }

  @Provides
  @HttpRequestScoped
  static GtfsApiParameters gtfsApiParameters(RouterConfig routerConfig) {
    return routerConfig.gtfsApiParameters();
  }

  @Provides
  @HttpRequestScoped
  static TransmodelAPIParameters transmodelAPIParameters(RouterConfig routerConfig) {
    return routerConfig.transmodelApi();
  }

  @Provides
  @HttpRequestScoped
  static OjpApiParameters ojpApiParameters(RouterConfig routerConfig) {
    return routerConfig.ojpApiParameters();
  }

  @Provides
  @HttpRequestScoped
  static TriasApiParameters triasApiParameters(RouterConfig routerConfig) {
    return routerConfig.triasApiParameters();
  }

  @Provides
  @HttpRequestScoped
  static FlexParameters flexParameters(RouterConfig routerConfig) {
    return routerConfig.flexParameters();
  }

  @Provides
  @HttpRequestScoped
  static TransitRoutingConfig transitRoutingConfig(RouterConfig routerConfig) {
    return routerConfig.transitTuningConfig();
  }

  @Provides
  @HttpRequestScoped
  static RoutingService routingService(
    TransitService transitService,
    ShapeService shapeService,
    TransitAlertService transitAlertService,
    Graph graph,
    RaptorServiceFactory<TripSchedule> raptorServiceFactory,
    StreetLimitationParametersService streetLimitationParametersService,
    VehicleRentalService vehicleRentalService,
    StreetDetailsService streetDetailsService,
    FlexTransferService transferService,
    RegularTransferRepositorySnapshot<NearbyStop, RouteRequest> regularTransfers,
    FlexParameters flexParameters,
    List<RideHailingService> rideHailingServices,
    @Nullable DataOverlayParameterBindings dataOverlayParameterBindings,
    @Nullable SorlandsbanenNorwayService sorlandsbanenService,
    ViaCoordinateTransferFactory viaTransferResolver,
    @Nullable CarpoolingService carpoolingService,
    @Nullable TaxiService taxiService,
    @Nullable @EmissionDecorator ItineraryDecorator emissionItineraryDecorator,
    @Nullable StopConsolidationService stopConsolidationService,
    LinkingContextFactory linkingContextFactory,
    TransitRoutingConfig transitRoutingConfig,
    @Nullable RealtimeResolver realtimeResolver
  ) {
    return new DefaultRoutingService(
      transitService,
      shapeService,
      graph,
      raptorServiceFactory,
      Metrics.globalRegistry,
      streetLimitationParametersService,
      vehicleRentalService,
      streetDetailsService,
      transferService,
      regularTransfers,
      transitAlertService,
      flexParameters,
      rideHailingServices,
      dataOverlayParameterBindings,
      sorlandsbanenService,
      viaTransferResolver,
      carpoolingService,
      taxiService,
      emissionItineraryDecorator,
      stopConsolidationService,
      linkingContextFactory,
      // transitRoutingConfig implements 2 roles; hence the repetition below
      transitRoutingConfig,
      transitRoutingConfig,
      realtimeResolver
    );
  }

  @Provides
  @HttpRequestScoped
  static ShapeService shapeService(
    RepositoryHandle<ShapeRepositorySnapshot, ShapeRepository> shapeRepositoryHandle,
    TransactionScope transactionScope
  ) {
    return new DefaultShapeService(shapeRepositoryHandle.repositorySnapshot(transactionScope));
  }

  @Provides
  @HttpRequestScoped
  static RealtimeVehicleService realtimeVehicleService(
    RepositoryHandle<
      RealtimeVehicleRepositorySnapshot,
      RealtimeVehicleRepository
    > realtimeVehicleRepositoryHandle,
    TransactionScope transactionScope,
    TransitService transitService
  ) {
    var realtimeVehicleSnapshot = realtimeVehicleRepositoryHandle.repositorySnapshot(
      transactionScope
    );
    return new DefaultRealtimeVehicleService(realtimeVehicleSnapshot, transitService);
  }

  /**
   * Request context for the Transmodel API's GraphQL data fetchers. Every accessor delegates to the
   * enclosing {@link RequestScopedFactory}, so a dependency is only resolved if a data fetcher
   * actually asks for it.
   */
  @Provides
  @HttpRequestScoped
  static TransmodelGraphQLRequestContext transmodelRequestContext(RequestScopedFactory factory) {
    return new DaggerTransmodelGraphQLRequestContext(factory);
  }

  /**
   * Request context for the GTFS API's GraphQL data fetchers. Every accessor delegates to the
   * enclosing {@link RequestScopedFactory}, so a dependency is only resolved if a data fetcher
   * actually asks for it.
   */
  @Provides
  @HttpRequestScoped
  static GtfsGraphQLRequestContext graphQLRequestContext(RequestScopedFactory factory) {
    return new DaggerGtfsGraphQLRequestContext(factory);
  }
}
