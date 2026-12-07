package org.opentripplanner.service.elevatorstatus.internal;

import java.util.Set;
import org.opentripplanner.service.elevatorstatus.ElevatorStatusChangeBuilder;
import org.opentripplanner.service.elevatorstatus.ElevatorStatusRepositorySnapshot;

/** The immutable state of the elevator status repository, published at commit. */
class DefaultElevatorStatusRepositorySnapshot implements ElevatorStatusRepositorySnapshot {

  private final Set<String> outOfServiceIds;

  DefaultElevatorStatusRepositorySnapshot(Set<String> outOfServiceIds) {
    this.outOfServiceIds = Set.copyOf(outOfServiceIds);
  }

  @Override
  public Set<String> outOfServiceIds() {
    return outOfServiceIds;
  }

  @Override
  public ElevatorStatusChangeBuilder changeElevatorStatus() {
    return new DefaultElevatorStatusChangeBuilder(outOfServiceIds);
  }

  /** Create a mutable repository initialized with this state. */
  DefaultElevatorStatusRepository copyOnWrite() {
    return new DefaultElevatorStatusRepository(outOfServiceIds);
  }
}
