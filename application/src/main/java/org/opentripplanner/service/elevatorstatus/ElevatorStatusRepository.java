package org.opentripplanner.service.elevatorstatus;

import java.util.Collection;
import java.util.Set;
import org.opentripplanner.service.elevatorstatus.model.ElevatorStatus;

/**
 * The mutable repository of the status of the elevators: the transactional record of which
 * elevators are out of service. An elevator without a status is in service. The street edges have
 * their own status, see {@code ElevatorHopEdge}.
 * <p>
 * The status of an elevator is replaced by each status reported for it, and is kept until then. So
 * several sources can report the status of their own elevators without knowing about each other.
 * <p>
 * It is managed by the transaction framework of the transit domain: a new repository, initialized
 * from the last committed {@link ElevatorStatusRepositorySnapshot}, is created for each
 * transaction that writes to it, and is only used on the transit writer thread. A new snapshot is
 * published when the transaction commits.
 */
public interface ElevatorStatusRepository {
  /**
   * Set the status of the given elevators. The elevators not in {@code statuses} keep their status.
   * If {@code statuses} has more than one status for an elevator, it is out of service if one of
   * them is.
   *
   * @return whether the elevators out of service changed
   */
  boolean update(Collection<ElevatorStatus> statuses);

  /** The ids of the elevators that are out of service. */
  Set<String> outOfServiceIds();
}
