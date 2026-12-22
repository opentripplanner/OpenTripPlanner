package org.opentripplanner.transit.elevatorstatus;

import java.util.Collection;
import java.util.Set;
import org.opentripplanner.transit.elevatorstatus.model.ElevatorStatus;
import org.opentripplanner.transit.elevatorstatus.model.ElevatorStatusChange;

/**
 * An immutable, read-only snapshot of the {@link ElevatorStatusRepository}. A new snapshot is
 * published each time a transaction that touched the repository commits.
 */
public interface ElevatorStatusRepositorySnapshot {
  /**
   * The ids of the elevators that are out of service. This is the committed status of the
   * elevators, for reading it in a transaction scope, while the repository is only written on the
   * writer thread.
   */
  Set<String> outOfServiceIds();

  /**
   * Prepare a change that sets the status of the given elevators, against this snapshot. The
   * elevators not in {@code statuses} keep their status. If {@code statuses} has more than one
   * status for an elevator, it is out of service if one of them is. The snapshot is not changed:
   * the change is applied with {@link ElevatorStatusRepository#apply}.
   */
  ElevatorStatusChange prepareChange(Collection<ElevatorStatus> statuses);
}
