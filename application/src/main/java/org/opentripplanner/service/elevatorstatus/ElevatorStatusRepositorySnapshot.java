package org.opentripplanner.service.elevatorstatus;

import java.util.Set;

/**
 * An immutable, read-only snapshot of the {@link ElevatorStatusRepository}. A new snapshot is
 * published each time a transaction that touched the repository commits.
 */
public interface ElevatorStatusRepositorySnapshot {
  /** The ids of the elevators that are out of service. */
  Set<String> outOfServiceIds();
}
