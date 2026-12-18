package org.opentripplanner.transit.elevatorstatus.internal;

import java.util.Collection;
import java.util.Set;
import org.opentripplanner.transit.elevatorstatus.ElevatorStatusRepositorySnapshot;
import org.opentripplanner.transit.elevatorstatus.model.ElevatorStatus;
import org.opentripplanner.transit.elevatorstatus.model.ElevatorStatusChange;

/** The immutable state of the elevator status repository, published at commit. */
class DefaultElevatorStatusRepositorySnapshot implements ElevatorStatusRepositorySnapshot {

  private final Set<String> outOfServiceIds;

  DefaultElevatorStatusRepositorySnapshot(Set<String> outOfServiceIds) {
    // Ensure immutable; Set.copyOf returns the same instance if the set already is immutable
    this.outOfServiceIds = Set.copyOf(outOfServiceIds);
  }

  @Override
  public Set<String> outOfServiceIds() {
    return outOfServiceIds;
  }

  @Override
  public ElevatorStatusChange prepareChange(Collection<ElevatorStatus> statuses) {
    return DefaultElevatorStatusChange.prepare(outOfServiceIds, statuses);
  }

  /** Create a mutable repository initialized with this state. */
  DefaultElevatorStatusRepository copyOnWrite() {
    return new DefaultElevatorStatusRepository(outOfServiceIds);
  }
}
