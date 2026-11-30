package org.opentripplanner.service.elevatorstatus.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.opentripplanner.service.elevatorstatus.model.ElevatorStatusTestFactory.inService;
import static org.opentripplanner.service.elevatorstatus.model.ElevatorStatusTestFactory.outOfService;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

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
  void update() {
    var repository = new DefaultElevatorStatusRepository();
    repository.update(List.of(outOfService(A), inService(B), outOfService(C)));

    assertEquals(Set.of(A, C), repository.outOfServiceIds());
    assertEquals(Set.of(A, C), lifecycle.freeze(repository).outOfServiceIds());
  }

  @Test
  void anElevatorNotInTheUpdateKeepsItsStatus() {
    var repository = new DefaultElevatorStatusRepository();
    repository.update(List.of(outOfService(A), outOfService(B)));
    repository.update(List.of(inService(B), outOfService(C)));

    assertEquals(Set.of(A, C), repository.outOfServiceIds());
  }

  @Test
  void anElevatorIsOutOfServiceIfOneOfItsStatusesIs() {
    var repository = new DefaultElevatorStatusRepository();
    repository.update(List.of(outOfService(A), inService(A), inService(B), inService(B)));

    assertEquals(Set.of(A), repository.outOfServiceIds());
  }

  @Test
  void updateReturnsWhetherTheElevatorsOutOfServiceChanged() {
    var repository = new DefaultElevatorStatusRepository();

    assertTrue(repository.update(List.of(outOfService(A), inService(B))));
    assertFalse(repository.update(List.of(inService(B), outOfService(A))));
    assertFalse(repository.update(List.of(inService(C))));
    assertTrue(repository.update(List.of(inService(A))));
  }

  @Test
  void aNewTransactionStartsFromTheLastSnapshotAndDoesNotChangeIt() {
    var repository = new DefaultElevatorStatusRepository();
    repository.update(List.of(outOfService(A)));
    var first = lifecycle.freeze(repository);

    var next = lifecycle.copyOnWrite(first);
    assertEquals(Set.of(A), next.outOfServiceIds());

    next.update(List.of(inService(A), outOfService(B)));
    var second = lifecycle.freeze(next);

    assertEquals(Set.of(A), first.outOfServiceIds());
    assertEquals(Set.of(B), second.outOfServiceIds());
  }
}
