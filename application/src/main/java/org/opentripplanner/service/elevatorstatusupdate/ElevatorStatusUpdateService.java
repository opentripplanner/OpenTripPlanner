package org.opentripplanner.service.elevatorstatusupdate;

import java.util.Collection;
import org.opentripplanner.service.elevatorstatus.model.ElevatorStatus;

/**
 * Updates the status of the elevators, and the data that depends on it: the status in the
 * elevator status repository, on the street edges of the elevators, and the closed facilities of
 * the regular transfers. The facility id of an elevator is its id.
 * <p>
 * An update has two steps, so the heavy work, re-costing the transfers, is not done on the writer
 * thread:
 * <ol>
 *   <li>{@link #prepare} on any thread, against the last committed snapshots. It changes the
 *   street edges at once.</li>
 *   <li>{@link PreparedElevatorStatusUpdate#apply} on the transit writer thread. The repositories
 *   change when the transaction commits.</li>
 * </ol>
 * From the prepare until the transaction commits, a request can see the new status on the street
 * with the old transfers. The commit may wait for the next snapshot of the transit domain.
 * <p>
 * The status of an elevator is kept until it is reported again, so several sources can each
 * update their own elevators. The service keeps no state of its own and is thread-safe.
 */
public interface ElevatorStatusUpdateService {
  /**
   * Prepare an update with the given statuses. The elevators not in {@code statuses} keep their
   * status. The street edges of the elevators in {@code statuses} get their new status here, before
   * the transfers are re-costed, since the re-costing traverses the edges.
   */
  PreparedElevatorStatusUpdate prepare(Collection<ElevatorStatus> statuses);
}
