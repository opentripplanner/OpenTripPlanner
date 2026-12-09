package org.opentripplanner.transit.elevatorstatus.internal;

import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import org.opentripplanner.transit.elevatorstatus.ElevatorStatusChange;
import org.opentripplanner.transit.elevatorstatus.ElevatorStatusRepository;
import org.opentripplanner.transit.elevatorstatus.ElevatorStatusRepositorySnapshot;
import org.opentripplanner.transit.elevatorstatus.model.ElevatorStatus;

/**
 * The mutable repository of the elevator status. A new instance is created for each transaction
 * that writes to it, initialized from the last committed snapshot, and only used on the writer
 * thread.
 */
public class DefaultElevatorStatusRepository implements ElevatorStatusRepository {

  private Set<String> outOfServiceIds;

  /** Create an empty repository: all elevators are in service. */
  public DefaultElevatorStatusRepository() {
    this(Set.of());
  }

  DefaultElevatorStatusRepository(Set<String> outOfServiceIds) {
    this.outOfServiceIds = outOfServiceIds;
  }

  @Override
  public void apply(ElevatorStatusChange change) {
    // the cast is safe: all changes are prepared by DefaultElevatorStatusRepositorySnapshot
    outOfServiceIds = outOfServiceIdsAfter(
      outOfServiceIds,
      ((DefaultElevatorStatusChange) change).statuses()
    );
  }

  /**
   * The elevators out of service after {@code statuses} are set on {@code outOfServiceIds}. The
   * statuses have one status per elevator.
   */
  static Set<String> outOfServiceIdsAfter(
    Set<String> outOfServiceIds,
    Collection<ElevatorStatus> statuses
  ) {
    var result = new HashSet<>(outOfServiceIds);
    for (var status : statuses) {
      if (status.inService()) {
        result.remove(status.elevatorId());
      } else {
        result.add(status.elevatorId());
      }
    }
    return Set.copyOf(result);
  }

  @Override
  public Set<String> outOfServiceIds() {
    return outOfServiceIds;
  }

  /** Produce an immutable snapshot of the state. */
  ElevatorStatusRepositorySnapshot freeze() {
    return new DefaultElevatorStatusRepositorySnapshot(outOfServiceIds);
  }
}
