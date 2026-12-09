package org.opentripplanner.transit.elevatorstatus.internal;

import java.util.Objects;
import org.opentripplanner.transit.elevatorstatus.ElevatorStatusRepositorySnapshot;
import org.opentripplanner.transit.elevatorstatus.ElevatorStatusService;

/** Reads the status of the elevators from one snapshot of the repository. */
public class DefaultElevatorStatusService implements ElevatorStatusService {

  private final ElevatorStatusRepositorySnapshot snapshot;

  public DefaultElevatorStatusService(ElevatorStatusRepositorySnapshot snapshot) {
    this.snapshot = Objects.requireNonNull(snapshot);
  }

  @Override
  public boolean isOutOfService(String elevatorId) {
    return snapshot.outOfServiceIds().contains(elevatorId);
  }
}
