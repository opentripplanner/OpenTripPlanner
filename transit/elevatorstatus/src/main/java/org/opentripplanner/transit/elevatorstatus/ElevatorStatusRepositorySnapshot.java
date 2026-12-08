package org.opentripplanner.transit.elevatorstatus;

import java.util.Set;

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

  /** Start a change of the status, prepared against this snapshot. */
  ElevatorStatusChangeBuilder changeElevatorStatus();
}
