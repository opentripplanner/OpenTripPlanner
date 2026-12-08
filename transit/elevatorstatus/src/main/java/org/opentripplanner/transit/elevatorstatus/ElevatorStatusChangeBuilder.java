package org.opentripplanner.transit.elevatorstatus;

import java.util.Collection;
import org.opentripplanner.transit.elevatorstatus.model.ElevatorStatus;

/**
 * Builds a change of the elevator status against a snapshot, see
 * {@link ElevatorStatusRepositorySnapshot#changeElevatorStatus()}. The builder is used on one
 * thread, and does not write to the repository: the change it prepares is applied with
 * {@link ElevatorStatusRepository#apply}.
 */
public interface ElevatorStatusChangeBuilder {
  /**
   * Set the status of the given elevators. The elevators not in {@code statuses} keep their status.
   * If {@code statuses} has more than one status for an elevator, it is out of service if one of
   * them is.
   */
  ElevatorStatusChangeBuilder setStatuses(Collection<ElevatorStatus> statuses);

  /**
   * Create the change. May only be called once.
   *
   * @throws IllegalStateException if the change is already prepared
   */
  ElevatorStatusChange prepare();
}
