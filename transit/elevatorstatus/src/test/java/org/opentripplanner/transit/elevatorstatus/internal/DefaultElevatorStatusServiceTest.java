package org.opentripplanner.transit.elevatorstatus.internal;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;
import org.junit.jupiter.api.Test;

class DefaultElevatorStatusServiceTest {

  private static final String OUT_OF_SERVICE = "Lutz:1";
  private static final String IN_SERVICE = "Koch:2";

  private final DefaultElevatorStatusService subject = new DefaultElevatorStatusService(
    new DefaultElevatorStatusRepositorySnapshot(Set.of(OUT_OF_SERVICE))
  );

  @Test
  void anElevatorOfTheSnapshotIsOutOfService() {
    assertTrue(subject.isOutOfService(OUT_OF_SERVICE));
  }

  @Test
  void anElevatorWithoutStatusIsInService() {
    assertFalse(subject.isOutOfService(IN_SERVICE));
  }
}
