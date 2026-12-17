package org.opentripplanner.transit.elevatorstatus.model;

import java.util.Collection;
import java.util.Set;
import org.opentripplanner.transit.elevatorstatus.ElevatorStatusRepository;
import org.opentripplanner.transit.elevatorstatus.ElevatorStatusRepositorySnapshot;

/**
 * A change of the elevator status, prepared against a snapshot with
 * {@link ElevatorStatusRepositorySnapshot#prepareChange}, and applied with
 * {@link ElevatorStatusRepository#apply}. After it is handed over to the writer thread, the thread
 * that prepared it must not use it.
 */
public interface ElevatorStatusChange {
  /**
   * The status of each elevator of the change, one per elevator. If more than one status was set
   * for an elevator, it is out of service if one of them is.
   */
  Collection<ElevatorStatus> statuses();

  /** The ids of the elevators that are out of service after the change, against its snapshot. */
  Set<String> outOfServiceIds();

  /** Whether the elevators out of service are different from the ones of the snapshot. */
  boolean outOfServiceChanged();
}
