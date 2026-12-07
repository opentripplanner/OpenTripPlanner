package org.opentripplanner.service.elevatorstatusupdate.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.opentripplanner.service.elevatorstatus.model.ElevatorStatusTestFactory.inService;
import static org.opentripplanner.service.elevatorstatus.model.ElevatorStatusTestFactory.outOfService;
import static org.opentripplanner.street.model.StreetModelForTest.intersectionVertex;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.opentripplanner.core.framework.transaction.configure.TransactionFactory;
import org.opentripplanner.core.model.accessibility.Accessibility;
import org.opentripplanner.core.model.transaction.RepositoryHandle;
import org.opentripplanner.core.model.transaction.RepositoryLifecycle;
import org.opentripplanner.core.model.transaction.RepositoryRegistry;
import org.opentripplanner.core.model.transaction.UpdateManager;
import org.opentripplanner.core.model.transaction.WriteContext;
import org.opentripplanner.service.elevatorstatus.ElevatorStatusRepository;
import org.opentripplanner.service.elevatorstatus.ElevatorStatusRepositorySnapshot;
import org.opentripplanner.service.elevatorstatus.configure.ElevatorStatusRepositoryModule;
import org.opentripplanner.service.elevatorstatus.model.ElevatorStatus;
import org.opentripplanner.street.elevator.ElevatorEdgeIndex;
import org.opentripplanner.street.graph.Graph;
import org.opentripplanner.street.model.StreetTraversalPermission;
import org.opentripplanner.street.model.edge.ElevatorHopEdge;
import org.opentripplanner.street.search.request.StreetSearchRequest;
import org.opentripplanner.street.search.state.State;
import org.opentripplanner.transit.transfer.regular.RegularTransferChange;
import org.opentripplanner.transit.transfer.regular.RegularTransferChangeBuilder;
import org.opentripplanner.transit.transfer.regular.RegularTransferRepository;
import org.opentripplanner.transit.transfer.regular.RegularTransferRepositorySnapshot;
import org.opentripplanner.transit.transfer.regular.api.RegularTransfersService;
import org.opentripplanner.transit.transfer.regular.api.preferences.AbstractUserPreferences;
import org.opentripplanner.transit.transfer.regular.api.report.RegularTransferCacheMetrics;
import org.opentripplanner.transit.transfer.regular.api.report.RegularTransferCacheReport;

class DefaultElevatorStatusUpdateServiceTest {

  private static final String A = "Lutz:1";
  private static final String B = "Koch:2";

  private final Graph graph = new Graph();
  private final RepositoryRegistry registry = TransactionFactory.createRepositoryRegistry();
  private final RepositoryHandle<
    ElevatorStatusRepositorySnapshot,
    ElevatorStatusRepository
  > handle = ElevatorStatusRepositoryModule.elevatorStatusRepositoryHandle(registry);
  private final RepositoryHandle<RecordingTransfers, RecordingTransfers> transfersHandle =
    registry.registerRepository(
      new RecordingTransfers(List.of()),
      new RecordingTransfersLifecycle()
    );
  private final UpdateManager transitUpdateManager =
    TransactionFactory.createUpdateManagerWithAtomicCommits(
      "test",
      registry,
      Executors.defaultThreadFactory()
    );
  /** Whether elevator A was out of service on the street when each transfer change was prepared. */
  private final List<Boolean> aOutOfServiceOnTheStreetAtPrepare = new ArrayList<>();
  private final DefaultElevatorStatusUpdateService subject;

  /** Run on the writer thread, in the task of the next update, before it is applied. */
  private Consumer<WriteContext> beforeNextApply = context -> {};

  DefaultElevatorStatusUpdateServiceTest() {
    elevator("A", A);
    elevator("B", B);
    subject = new DefaultElevatorStatusUpdateService(
      ElevatorEdgeIndex.of(graph),
      registry,
      handle,
      transfersHandle
    );
  }

  @AfterEach
  void tearDown() {
    transitUpdateManager.shutdown();
  }

  @Test
  void setsTheElevatorsOutOfServiceOnTheStreetAndInTheRepositoryAndClosesThemInTheTransfers()
    throws Exception {
    update(outOfService(A), inService(B));

    assertTrue(isOutOfService(A));
    assertFalse(isOutOfService(B));
    assertEquals(Set.of(A), snapshot().outOfServiceIds());
    assertEquals(List.of(applied(A)), transferChanges());
  }

  @Test
  void anElevatorNotInThePollKeepsItsStatus() throws Exception {
    update(outOfService(A));
    update(outOfService(B));

    assertTrue(isOutOfService(A));
    assertTrue(isOutOfService(B));
    assertEquals(List.of(applied(A), applied(A, B)), transferChanges());
  }

  @Test
  void anElevatorReportedInServiceIsInServiceAgain() throws Exception {
    update(outOfService(A));
    update(inService(A));

    assertFalse(isOutOfService(A));
    assertEquals(Set.of(), snapshot().outOfServiceIds());
    assertEquals(List.of(applied(A), applied()), transferChanges());
  }

  @Test
  void theTransfersDoNotChangeIfTheElevatorsOutOfServiceDidNotChange() throws Exception {
    update(outOfService(A), inService(B));
    update(inService(B), outOfService(A));
    update(outOfService(A));

    assertEquals(List.of(applied(A)), transferChanges());
  }

  @Test
  void anElevatorIsOutOfServiceIfOneOfItsStatusesIs() throws Exception {
    update(inService(A), outOfService(A), inService(B), inService(B));

    assertTrue(isOutOfService(A));
    assertFalse(isOutOfService(B));
    assertEquals(List.of(applied(A)), transferChanges());
  }

  @Test
  void anElevatorIsOutOfServiceIfOneOfItsStatusesIsWhateverTheOrder() throws Exception {
    update(outOfService(A), inService(A));

    assertTrue(isOutOfService(A));
    assertEquals(Set.of(A), snapshot().outOfServiceIds());
    assertEquals(List.of(applied(A)), transferChanges());
  }

  @Test
  void noTransferSnapshotIsPublishedIfTheElevatorsOutOfServiceDidNotChange() throws Exception {
    update(outOfService(A));
    var transfers = transfersHandle.repositorySnapshot(registry.scope());

    update(outOfService(A), inService(B));

    assertSame(transfers, transfersHandle.repositorySnapshot(registry.scope()));
  }

  @Test
  void theStreetIsUpdatedWhenTheUpdateIsPrepared() {
    subject.prepare(List.of(outOfService(A), inService(B)));

    assertTrue(isOutOfService(A));
    assertFalse(isOutOfService(B));
    assertEquals(Set.of(), snapshot().outOfServiceIds());
  }

  @Test
  void theTransfersArePreparedAfterTheStreetIsUpdated() throws Exception {
    update(outOfService(A));
    update(inService(A));

    // The transfers are re-costed when they are prepared, so the street has the new status then
    assertEquals(List.of(true, false), aOutOfServiceOnTheStreetAtPrepare);
  }

  @Test
  void anElevatorNotInTheGraphIsClosedInTheTransfers() throws Exception {
    update(outOfService("unknown"));

    assertEquals(List.of(applied("unknown")), transferChanges());
  }

  @Test
  void twoSourcesReportTheirOwnElevators() throws Exception {
    update(outOfService(A));
    update(outOfService(B));
    update(inService(A));

    assertFalse(isOutOfService(A));
    assertTrue(isOutOfService(B));
    assertEquals(List.of(applied(A), applied(A, B), applied(B)), transferChanges());
  }

  @Test
  void theTransfersAreAppliedForTheElevatorsOutOfServiceInTheTransaction() throws Exception {
    // Another update sets B out of service after the snapshot, in the same transaction
    beforeNextApply = context -> {
      var change = handle
        .repositorySnapshot(registry.scope())
        .changeElevatorStatus()
        .setStatuses(List.of(outOfService(B)))
        .prepare();
      context.repository(handle).apply(change);
    };

    update(outOfService(A));

    assertEquals(Set.of(A, B), snapshot().outOfServiceIds());
    assertEquals(List.of(applied(Set.of(A), Set.of(A, B))), transferChanges());
  }

  private static String applied(String... closedFacilityIds) {
    var closed = Set.of(closedFacilityIds);
    return applied(closed, closed);
  }

  /**
   * @param prepared the closed facilities the change was prepared for
   * @param closed   the closed facilities the change was applied with
   */
  private static String applied(Set<String> prepared, Set<String> closed) {
    return prepared.equals(closed)
      ? "apply " + new TreeSet<>(closed)
      : "apply " + new TreeSet<>(prepared) + " as " + new TreeSet<>(closed);
  }

  private void update(ElevatorStatus... statuses) throws Exception {
    var update = subject.prepare(List.of(statuses));
    transitUpdateManager
      .submit(context -> {
        beforeNextApply.accept(context);
        beforeNextApply = c -> {};
        update.apply(context.repository(handle), () -> context.repository(transfersHandle));
      })
      .get();
  }

  private ElevatorStatusRepositorySnapshot snapshot() {
    return handle.repositorySnapshot(registry.scope());
  }

  /** The changes of the transfers in committed transactions. */
  private List<String> transferChanges() {
    return transfersHandle.repositorySnapshot(registry.scope()).changes;
  }

  private boolean isOutOfService(String id) {
    for (var edge : graph.findEdges(ElevatorHopEdge.class)) {
      if (edge.id().filter(id::equals).isPresent()) {
        var request = StreetSearchRequest.of().build();
        return State.isEmpty(edge.traverse(new State(edge.getFromVertex(), request)));
      }
    }
    throw new IllegalArgumentException(id);
  }

  private void elevator(String label, String id) {
    var from = intersectionVertex(label + "0", 0, 0);
    var to = intersectionVertex(label + "1", 0, 0);
    graph.addVertex(from);
    graph.addVertex(to);
    ElevatorHopEdge.bidirectional(
      from,
      to,
      StreetTraversalPermission.ALL,
      Accessibility.POSSIBLE,
      1,
      -1,
      id
    );
  }

  private record ClosedFacilities(Set<String> closedFacilityIds) implements RegularTransferChange {}

  /**
   * Records the changes of the transfers. It is the snapshot and the repository: the snapshot is
   * never written to, the repository of a transaction is a copy.
   */
  private class RecordingTransfers
    implements RegularTransferRepositorySnapshot<String, String>, RegularTransferRepository<String>
  {

    private final List<String> changes;

    private RecordingTransfers(List<String> changes) {
      this.changes = new ArrayList<>(changes);
    }

    @Override
    public RegularTransferChangeBuilder changeTransfers() {
      return new RegularTransferChangeBuilder() {
        private Set<String> closed = Set.of();

        @Override
        public RegularTransferChangeBuilder closeFacilities(Set<String> closedFacilityIds) {
          closed = Set.copyOf(closedFacilityIds);
          return this;
        }

        @Override
        public RegularTransferChange prepare() {
          aOutOfServiceOnTheStreetAtPrepare.add(isOutOfService(A));
          return new ClosedFacilities(closed);
        }
      };
    }

    @Override
    public void apply(RegularTransferChange change, Set<String> closedFacilityIds) {
      changes.add(applied(((ClosedFacilities) change).closedFacilityIds(), closedFacilityIds));
    }

    @Override
    public void closeFacilities(Set<String> closedFacilityIds) {
      throw new UnsupportedOperationException();
    }

    @Override
    public void replaceTransfersFrom(
      AbstractUserPreferences<?> profile,
      int fromStop,
      Map<Integer, String> pathsByToStop
    ) {
      throw new UnsupportedOperationException();
    }

    @Override
    public void resetTransfersFrom(AbstractUserPreferences<?> profile, int fromStop) {
      throw new UnsupportedOperationException();
    }

    @Override
    public RegularTransfersService<String> forRequest(String request) {
      throw new UnsupportedOperationException();
    }

    @Override
    public void warmUp() {
      throw new UnsupportedOperationException();
    }

    @Override
    public RegularTransferCacheReport cacheReport() {
      throw new UnsupportedOperationException();
    }

    @Override
    public RegularTransferCacheMetrics cacheMetrics() {
      throw new UnsupportedOperationException();
    }
  }

  private class RecordingTransfersLifecycle
    implements RepositoryLifecycle<RecordingTransfers, RecordingTransfers>
  {

    @Override
    public RecordingTransfers copyOnWrite(RecordingTransfers snapshot) {
      return new RecordingTransfers(snapshot.changes);
    }

    @Override
    public RecordingTransfers freeze(RecordingTransfers repository) {
      return repository;
    }
  }
}
