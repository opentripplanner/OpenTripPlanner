package org.opentripplanner.transit.elevatorstatus.internal;

import org.opentripplanner.core.model.transaction.RepositoryLifecycle;
import org.opentripplanner.transit.elevatorstatus.ElevatorStatusRepository;
import org.opentripplanner.transit.elevatorstatus.ElevatorStatusRepositorySnapshot;

/**
 * Copy-on-write and freeze of the elevator status repository. Each transaction that writes the
 * status gets a new mutable repository initialized from the last committed snapshot, and a new
 * immutable snapshot is published when the transaction commits.
 */
public class ElevatorStatusRepositoryLifecycle
  implements RepositoryLifecycle<ElevatorStatusRepositorySnapshot, ElevatorStatusRepository>
{

  @Override
  public ElevatorStatusRepository copyOnWrite(ElevatorStatusRepositorySnapshot snapshot) {
    // the cast is safe: all snapshots are created by freeze() below
    return ((DefaultElevatorStatusRepositorySnapshot) snapshot).copyOnWrite();
  }

  @Override
  public ElevatorStatusRepositorySnapshot freeze(ElevatorStatusRepository repository) {
    // the cast is safe: DefaultElevatorStatusRepository is the only implementation
    return ((DefaultElevatorStatusRepository) repository).freeze();
  }
}
