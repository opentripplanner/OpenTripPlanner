package org.opentripplanner.updater.elevator.internal;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.opentripplanner.transit.elevatorstatus.model.ElevatorStatusTestFactory.inService;
import static org.opentripplanner.transit.elevatorstatus.model.ElevatorStatusTestFactory.outOfService;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.opentripplanner.core.framework.transaction.configure.TransactionFactory;
import org.opentripplanner.core.model.accessibility.Accessibility;
import org.opentripplanner.core.model.transaction.RepositoryHandle;
import org.opentripplanner.core.model.transaction.RepositoryRegistry;
import org.opentripplanner.core.model.transaction.UpdateManager;
import org.opentripplanner.framework.application.OTPFeature;
import org.opentripplanner.graph_builder.issue.api.DataImportIssueStore;
import org.opentripplanner.place.api.NearbyStop;
import org.opentripplanner.routing.algorithm.GraphRoutingTest;
import org.opentripplanner.routing.api.request.RouteRequest;
import org.opentripplanner.street.elevator.ElevatorEdgeIndex;
import org.opentripplanner.street.geometry.WgsCoordinate;
import org.opentripplanner.street.graph.Graph;
import org.opentripplanner.street.model.StreetTraversalPermission;
import org.opentripplanner.street.model.edge.ElevatorAlightEdge;
import org.opentripplanner.street.model.edge.ElevatorBoardEdge;
import org.opentripplanner.street.model.edge.ElevatorHopEdge;
import org.opentripplanner.street.model.vertex.StreetVertex;
import org.opentripplanner.street.model.vertex.TransitStopVertex;
import org.opentripplanner.streetadapter.VertexFactory;
import org.opentripplanner.transfer.configure.StreetTransferFactory;
import org.opentripplanner.transfer.dataimport.RegularTransitTransferGenerator;
import org.opentripplanner.transfer.dataimport.StopsAllowedForModes;
import org.opentripplanner.transfer.dataimport.StopsVisitedByPatterns;
import org.opentripplanner.transit.dataimport.TimetableDataImport;
import org.opentripplanner.transit.elevatorstatus.ElevatorStatusRepository;
import org.opentripplanner.transit.elevatorstatus.ElevatorStatusRepositorySnapshot;
import org.opentripplanner.transit.elevatorstatus.configure.ElevatorStatusFactory;
import org.opentripplanner.transit.elevatorstatus.model.ElevatorStatus;
import org.opentripplanner.transit.service.TransitRepository;
import org.opentripplanner.transit.transfer.regular.RegularTransferBuildRepository;
import org.opentripplanner.transit.transfer.regular.RegularTransferRepository;
import org.opentripplanner.transit.transfer.regular.RegularTransferRepositorySnapshot;
import org.opentripplanner.transit.transfer.regular.api.maxduration.MaxDurationsPreference;
import org.opentripplanner.transit.transfer.regular.api.parameters.TransferParameters;
import org.opentripplanner.transit.transfer.regular.api.parameters.TransferProfileType;
import org.opentripplanner.transit.transfer.regular.configure.RegularTransferFactory;

/**
 * The update of the elevator status with the real street graph, regular transfers and transfer
 * cache. Two stops, A and B: the elevator {@code e1} connects them, and a long street is the
 * detour.
 */
class ElevatorStatusUpdateWithStreetTransfersTest extends GraphRoutingTest {

  private static final String E1 = "e1";
  private static final WgsCoordinate ORIGIN = new WgsCoordinate(0.0, 0.0);
  private static final RouteRequest REQUEST = RouteRequest.defaultValue();

  private final RepositoryRegistry registry = TransactionFactory.createRepositoryRegistry();
  private final UpdateManager updateManager =
    TransactionFactory.createUpdateManagerWithAtomicCommits(
      "test",
      registry,
      Executors.defaultThreadFactory()
    );

  private Graph graph;
  private TransitStopVertex stopA;
  private TransitStopVertex stopB;
  private int a;
  private int b;
  private RepositoryHandle<ElevatorStatusRepositorySnapshot, ElevatorStatusRepository> elevators;
  private RepositoryHandle<
    RegularTransferRepositorySnapshot<NearbyStop, RouteRequest>,
    RegularTransferRepository<NearbyStop>
  > transfers;
  private DefaultElevatorStatusUpdateService subject;

  @BeforeEach
  void setUp() {
    var model = modelOf(
      new Builder() {
        @Override
        public void build() {
          var va = intersection("A", ORIGIN);
          var vb = intersection("B", ORIGIN.moveEastMeters(100));
          var detour = intersection("Detour", ORIGIN.moveNorthMeters(500));
          biStreet(va, detour, 500);
          biStreet(detour, vb, 500);
          elevator(E1, va, vb);
          stopA = stop("StopA", va.toWgsCoordinate());
          stopB = stop("StopB", vb.toWgsCoordinate());
          biLink(va, stopA);
          biLink(vb, stopB);
        }

        private void elevator(String id, StreetVertex from, StreetVertex to) {
          var factory = new VertexFactory(graph());
          var fromHop = factory.elevator(from, from.getLabelString() + "_" + id);
          var toHop = factory.elevator(to, to.getLabelString() + "_" + id);
          ElevatorBoardEdge.createElevatorBoardEdge(from, fromHop);
          ElevatorAlightEdge.createElevatorAlightEdge(fromHop, from);
          ElevatorBoardEdge.createElevatorBoardEdge(to, toHop);
          ElevatorAlightEdge.createElevatorAlightEdge(toHop, to);
          ElevatorHopEdge.bidirectional(
            fromHop,
            toHop,
            StreetTraversalPermission.ALL,
            Accessibility.POSSIBLE,
            1,
            -1,
            id
          );
        }
      }
    );
    graph = model.graph();
    // Search the transfers on the streets, not along straight lines
    graph.hasStreets = true;
    var transitRepository = model.transitRepository();
    var siteRepository = transitRepository.getSiteRepository();
    a = siteRepository.getRegularStop(stopA.getId()).getIndex();
    b = siteRepository.getRegularStop(stopB.getId()).getIndex();

    var parameters = new TransferParameters<>(
      List.of(StreetTransferFactory.defaultWalkProfile()),
      Map.of(TransferProfileType.WALK, MaxDurationsPreference.defaultFor(TransferProfileType.WALK)),
      List.of(),
      true
    );
    var buildRepository = RegularTransferFactory.<NearbyStop>createBuildRepository();
    // There are no patterns, so every stop has transfers
    OTPFeature.ConsiderPatternsForDirectTransfers.testOff(() ->
      generate(model.timetableDataImport(), transitRepository, parameters, buildRepository)
    );
    transfers = StreetTransferFactory.registerRepository(
      registry,
      buildRepository,
      parameters,
      graph,
      transitRepository,
      10,
      false
    );
    elevators = ElevatorStatusFactory.registerRepository(registry);
    subject = new DefaultElevatorStatusUpdateService(
      ElevatorEdgeIndex.of(graph),
      registry,
      elevators,
      transfers
    );
  }

  @AfterEach
  void tearDown() {
    updateManager.shutdown();
  }

  @Test
  void theTransfersTakeTheDetourWhileTheElevatorIsOutOfService() throws Exception {
    var distance = distanceFromAToB();
    var duration = durationFromAToB();

    update(outOfService(E1));

    assertTrue(distanceFromAToB() > distance);
    assertTrue(durationFromAToB() > duration);
  }

  @Test
  void theTransfersUseTheElevatorAgainWhenItIsBackInService() throws Exception {
    var distance = distanceFromAToB();
    var duration = durationFromAToB();
    update(outOfService(E1));

    update(inService(E1));

    // The transfer is re-costed through the elevator, so the street has it in service then
    assertEquals(distance, distanceFromAToB());
    assertEquals(duration, durationFromAToB());
  }

  private void generate(
    TimetableDataImport timetableDataImport,
    TransitRepository transitRepository,
    TransferParameters<RouteRequest> parameters,
    RegularTransferBuildRepository<NearbyStop> buildRepository
  ) {
    var stopsVisitedByPatterns = new StopsVisitedByPatterns(timetableDataImport);
    var generator = StreetTransferFactory.createGenerator(
      graph,
      transitRepository,
      parameters,
      buildRepository,
      stopsVisitedByPatterns,
      new StopsAllowedForModes(timetableDataImport, stopsVisitedByPatterns),
      null
    );
    new RegularTransitTransferGenerator(
      () -> generator,
      graph,
      transitRepository,
      stopsVisitedByPatterns,
      DataImportIssueStore.NOOP
    ).buildGraph();
  }

  private void update(ElevatorStatus... statuses) throws Exception {
    var update = subject.prepare(List.of(statuses));
    updateManager
      .submit(context ->
        update.apply(context.repository(elevators), () -> context.repository(transfers))
      )
      .get();
  }

  /** The duration of the Raptor transfer from A to B, in the current snapshot. */
  private int durationFromAToB() {
    var it = transfers
      .repositorySnapshot(registry.scope())
      .forRequest(REQUEST)
      .raptorTransfers()
      .getTransfersFromStop(a);
    var durations = new ArrayList<Integer>();
    while (it.hasNext()) {
      var transfer = it.next();
      if (transfer.stop() == b) {
        durations.add(transfer.durationInSeconds());
      }
    }
    assertThat(durations).hasSize(1);
    return durations.getFirst();
  }

  /** The distance of the path from A to B, in the current snapshot. */
  private double distanceFromAToB() {
    return transfers
      .repositorySnapshot(registry.scope())
      .forRequest(REQUEST)
      .findPath(a, b)
      .distance();
  }
}
