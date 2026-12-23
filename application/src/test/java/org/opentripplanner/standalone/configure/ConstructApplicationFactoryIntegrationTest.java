package org.opentripplanner.standalone.configure;

import static org.opentripplanner.standalone.configure.DaggerBindingKey.of;

import graphql.schema.GraphQLSchema;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.opentripplanner.apis.gtfs.configure.GtfsSchema;
import org.opentripplanner.apis.transmodel.configure.TransmodelSchema;
import org.opentripplanner.core.framework.transaction.configure.StreetDomain;
import org.opentripplanner.core.framework.transaction.configure.TransitDomain;
import org.opentripplanner.core.model.deduplicator.DeduplicatorService;
import org.opentripplanner.core.model.transaction.RepositoryHandle;
import org.opentripplanner.core.model.transaction.UpdateManager;
import org.opentripplanner.ext.carpooling.CarpoolingParameters;
import org.opentripplanner.ext.carpooling.CarpoolingRepository;
import org.opentripplanner.ext.carpooling.CarpoolingService;
import org.opentripplanner.ext.carpooling.corridor.RoutableCarpoolTripResolver;
import org.opentripplanner.ext.emission.EmissionRepository;
import org.opentripplanner.ext.empiricaldelay.EmpiricalDelayRepository;
import org.opentripplanner.ext.geocoder.LuceneIndex;
import org.opentripplanner.ext.sorlandsbanen.SorlandsbanenNorwayService;
import org.opentripplanner.ext.stopconsolidation.StopConsolidationRepository;
import org.opentripplanner.ext.taxi.TaxiRepository;
import org.opentripplanner.graph_builder.issue.api.DataImportIssueSummary;
import org.opentripplanner.place.api.NearbyStop;
import org.opentripplanner.raptor.RaptorServiceFactory;
import org.opentripplanner.routing.algorithm.raptoradapter.transit.TripSchedule;
import org.opentripplanner.routing.api.request.RouteRequest;
import org.opentripplanner.routing.fares.FareServiceFactory;
import org.opentripplanner.routing.linking.LinkingContextFactory;
import org.opentripplanner.routing.via.ViaCoordinateTransferFactory;
import org.opentripplanner.service.realtimevehicles.RealtimeVehicleRepository;
import org.opentripplanner.service.realtimevehicles.RealtimeVehicleRepositorySnapshot;
import org.opentripplanner.service.shape.ShapeRepository;
import org.opentripplanner.service.shape.ShapeRepositorySnapshot;
import org.opentripplanner.service.transitalert.TransitAlertRepository;
import org.opentripplanner.service.transitalert.TransitAlertRepositorySnapshot;
import org.opentripplanner.service.vehicleparking.VehicleParkingRepository;
import org.opentripplanner.service.vehicleparking.VehicleParkingService;
import org.opentripplanner.service.vehiclerental.VehicleRentalRepository;
import org.opentripplanner.service.vehiclerental.VehicleRentalService;
import org.opentripplanner.service.worldenvelope.WorldEnvelopeRepository;
import org.opentripplanner.service.worldenvelope.WorldEnvelopeService;
import org.opentripplanner.standalone.config.ConfigModel;
import org.opentripplanner.standalone.configure.DaggerBindingKey.GenericType;
import org.opentripplanner.standalone.server.MetricsLogging;
import org.opentripplanner.street.StreetRepository;
import org.opentripplanner.street.graph.Graph;
import org.opentripplanner.street.linking.VertexLinker;
import org.opentripplanner.street.service.streetdetails.StreetDetailsRepository;
import org.opentripplanner.transfer.regular.TransferRepository;
import org.opentripplanner.transit.configure.StaticTransitService;
import org.opentripplanner.transit.elevatorstatus.ElevatorStatusRepository;
import org.opentripplanner.transit.elevatorstatus.ElevatorStatusRepositorySnapshot;
import org.opentripplanner.transit.repository.TimetableRepository;
import org.opentripplanner.transit.repository.TimetableRepositorySnapshot;
import org.opentripplanner.transit.service.TransitRepository;
import org.opentripplanner.transit.service.TransitService;
import org.opentripplanner.transit.transfer.regular.RegularTransferBuildRepository;
import org.opentripplanner.transit.transfer.regular.RegularTransferRepository;
import org.opentripplanner.transit.transfer.regular.RegularTransferRepositorySnapshot;
import org.opentripplanner.updater.elevator.ElevatorStatusUpdateService;
import org.opentripplanner.warmup.WarmupLauncher;

/**
 * Verifies, by reflecting over every no-arg accessor on {@link ConstructApplicationFactory}, that
 * each exposed service actually has the DI scope its binding is supposed to have. Every accessor's
 * binding (return type plus qualifier annotation, if any) must be classified into exactly one of
 * the three lists below; an unclassified accessor fails the test.
 */
class ConstructApplicationFactoryIntegrationTest {

  /** Correctly scoped as application-wide singletons today. */
  private static final List<DaggerBindingKey> SINGLETONS = List.of(
    of(ConfigModel.class),
    of(DataImportIssueSummary.class),
    of(DeduplicatorService.class),
    of(FareServiceFactory.class),
    of(ElevatorStatusUpdateService.class),
    of(Graph.class),
    of(GraphQLSchema.class, GtfsSchema.class),
    of(GraphQLSchema.class, TransmodelSchema.class),
    of(MetricsLogging.class),
    of(new GenericType<RaptorServiceFactory<TripSchedule>>() {}),
    of(
      new GenericType<
        RepositoryHandle<RealtimeVehicleRepositorySnapshot, RealtimeVehicleRepository>
      >() {}
    ),
    of(new GenericType<RepositoryHandle<TimetableRepositorySnapshot, TimetableRepository>>() {}),
    of(new GenericType<RepositoryHandle<ShapeRepositorySnapshot, ShapeRepository>>() {}),
    of(
      new GenericType<
        RepositoryHandle<ElevatorStatusRepositorySnapshot, ElevatorStatusRepository>
      >() {}
    ),
    of(
      new GenericType<RepositoryHandle<TransitAlertRepositorySnapshot, TransitAlertRepository>>() {}
    ),
    of(new GenericType<RegularTransferBuildRepository<NearbyStop>>() {}),
    of(
      new GenericType<
        RepositoryHandle<
          RegularTransferRepositorySnapshot<NearbyStop, RouteRequest>,
          RegularTransferRepository<NearbyStop>
        >
      >() {}
    ),
    of(StreetDetailsRepository.class),
    of(StreetRepository.class),
    of(TransferRepository.class),
    of(TransitRepository.class),
    of(TransitService.class, StaticTransitService.class),
    of(UpdateManager.class, StreetDomain.class),
    of(UpdateManager.class, TransitDomain.class),
    of(VehicleParkingRepository.class),
    of(VehicleParkingService.class),
    of(VehicleRentalRepository.class),
    of(VehicleRentalService.class),
    of(WarmupLauncher.class),
    of(WorldEnvelopeRepository.class),
    of(WorldEnvelopeService.class),
    // Sandbox
    of(CarpoolingParameters.class),
    of(CarpoolingRepository.class),
    of(CarpoolingService.class),
    of(EmissionRepository.class),
    of(EmpiricalDelayRepository.class),
    of(LuceneIndex.class),
    of(RoutableCarpoolTripResolver.class),
    of(SorlandsbanenNorwayService.class),
    of(StopConsolidationRepository.class),
    of(TaxiRepository.class)
  );

  /**
   * Meant to be application singletons, but the underlying binding is unscoped, so Dagger builds a
   * fresh instance on every access. Move a binding to {@link #SINGLETONS} once it's fixed.
   */
  private static final List<DaggerBindingKey> KNOWN_UNSCOPED_BUGS = List.of(
    of(LinkingContextFactory.class),
    of(VertexLinker.class),
    of(ViaCoordinateTransferFactory.class)
  );

  /** Dagger subcomponent builders are cheap and mutable — a fresh one every call is by design. */
  private static final List<DaggerBindingKey> PROTOTYPE_BY_DESIGN = List.of(
    of(RequestScopedFactory.Builder.class)
  );

  @Test
  void everyExposedServiceHasTheExpectedScope() {
    var factory = TestConstructApplicationFactoryBuilder.of().build();
    DaggerScopeAssertions.singleInstanceScope(ConstructApplicationFactory.class, factory)
      .singletons(SINGLETONS)
      .knownUnscopedBugs(KNOWN_UNSCOPED_BUGS)
      .prototypeByDesign(PROTOTYPE_BY_DESIGN)
      .assertScopes();
  }
}
