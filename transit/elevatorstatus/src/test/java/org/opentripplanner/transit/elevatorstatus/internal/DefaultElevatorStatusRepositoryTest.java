package org.opentripplanner.transit.elevatorstatus.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.opentripplanner.transit.elevatorstatus.ElevatorStatusChange;
import org.opentripplanner.transit.elevatorstatus.model.ElevatorStatus;

class DefaultElevatorStatusRepositoryTest {

  private static final String A = "Lutz:1";
  private static final String B = "Koch:2";
  private static final String C = "Schindler:3";

  private final ElevatorStatusRepositoryLifecycle lifecycle =
    new ElevatorStatusRepositoryLifecycle();

  @Test
  void allElevatorsAreInServiceInAnEmptyRepository() {
    var snapshot = lifecycle.freeze(new DefaultElevatorStatusRepository());

    assertEquals(Set.of(), snapshot.outOfServiceIds());
  }

  @Test
  void apply() {
    var repository = new DefaultElevatorStatusRepository();
    repository.apply(change(Set.of(), outOfService(A), inService(B), outOfService(C)));

    assertEquals(Set.of(A, C), repository.outOfServiceIds());
    assertEquals(Set.of(A, C), lifecycle.freeze(repository).outOfServiceIds());
  }

  @Test
  void anElevatorNotInTheChangeKeepsItsStatus() {
    var repository = new DefaultElevatorStatusRepository();
    repository.apply(change(Set.of(), outOfService(A), outOfService(B)));
    repository.apply(change(Set.of(), inService(B), outOfService(C)));

    assertEquals(Set.of(A, C), repository.outOfServiceIds());
  }

  @Test
  void anElevatorIsOutOfServiceIfOneOfItsStatusesIs() {
    var change = change(Set.of(), outOfService(A), inService(A), inService(B), inService(B));

    assertEquals(List.of(outOfService(A), inService(B)), List.copyOf(change.statuses()));
    assertEquals(Set.of(A), change.outOfServiceIds());

    var repository = new DefaultElevatorStatusRepository();
    repository.apply(change);

    assertEquals(Set.of(A), repository.outOfServiceIds());
  }

  @Test
  void theChangeIsPreparedAgainstTheSnapshot() {
    var change = change(Set.of(A, B), inService(B), outOfService(C));

    assertEquals(Set.of(A, C), change.outOfServiceIds());
    assertTrue(change.outOfServiceChanged());
  }

  @Test
  void theChangeTellsWhetherTheElevatorsOutOfServiceChanged() {
    assertFalse(change(Set.of(A), inService(B), outOfService(A)).outOfServiceChanged());
    assertFalse(change(Set.of(), inService(C)).outOfServiceChanged());
    assertTrue(change(Set.of(A), inService(A)).outOfServiceChanged());
  }

  @Test
  void theChangeIsAppliedToTheCurrentStateNotTheSnapshot() {
    // Prepared when nothing was out of service, B is out of service when it is applied
    var change = change(Set.of(), outOfService(A));
    var repository = new DefaultElevatorStatusRepository(Set.of(B));

    repository.apply(change);

    assertEquals(Set.of(A, B), repository.outOfServiceIds());
  }

  @Test
  void aChangeCanOnlyBePreparedOnce() {
    var builder = new DefaultElevatorStatusRepositorySnapshot(Set.of()).changeElevatorStatus();
    builder.prepare();

    assertThrows(IllegalStateException.class, builder::prepare);
  }

  @Test
  void aNewTransactionStartsFromTheLastSnapshotAndDoesNotChangeIt() {
    var repository = new DefaultElevatorStatusRepository();
    repository.apply(change(Set.of(), outOfService(A)));
    var first = lifecycle.freeze(repository);

    var next = lifecycle.copyOnWrite(first);
    assertEquals(Set.of(A), next.outOfServiceIds());

    next.apply(
      first
        .changeElevatorStatus()
        .setStatuses(List.of(inService(A), outOfService(B)))
        .prepare()
    );
    var second = lifecycle.freeze(next);

    assertEquals(Set.of(A), first.outOfServiceIds());
    assertEquals(Set.of(B), second.outOfServiceIds());
  }

  private static ElevatorStatus inService(String elevatorId) {
    return new ElevatorStatus(elevatorId, true);
  }

  private static ElevatorStatus outOfService(String elevatorId) {
    return new ElevatorStatus(elevatorId, false);
  }

  /** A change of the given statuses, prepared against a snapshot with {@code outOfServiceIds}. */
  private static ElevatorStatusChange change(
    Set<String> outOfServiceIds,
    ElevatorStatus... statuses
  ) {
    return new DefaultElevatorStatusRepositorySnapshot(outOfServiceIds)
      .changeElevatorStatus()
      .setStatuses(List.of(statuses))
      .prepare();
  }
}
