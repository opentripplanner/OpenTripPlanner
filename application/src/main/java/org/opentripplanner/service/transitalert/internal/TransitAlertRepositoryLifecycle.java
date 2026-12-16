package org.opentripplanner.service.transitalert.internal;

import org.opentripplanner.core.model.transaction.RepositoryLifecycle;
import org.opentripplanner.service.transitalert.TransitAlertRepository;
import org.opentripplanner.service.transitalert.TransitAlertRepositorySnapshot;

/**
 * Copy-on-write / freeze lifecycle for the transit-alert repository. Each transaction that writes
 * alerts gets a new mutable repository initialized from the last committed snapshot, and a new
 * immutable snapshot is published when the transaction commits.
 */
public class TransitAlertRepositoryLifecycle
  implements RepositoryLifecycle<TransitAlertRepositorySnapshot, TransitAlertRepository>
{

  @Override
  public TransitAlertRepository copyOnWrite(TransitAlertRepositorySnapshot snapshot) {
    // the cast is safe: all snapshots are created by freeze() below
    return ((DefaultTransitAlertRepositorySnapshot) snapshot).copyOnWrite();
  }

  @Override
  public TransitAlertRepositorySnapshot freeze(TransitAlertRepository repository) {
    // the cast is safe: all repositories are created by copyOnWrite() above or by the module
    return ((DefaultTransitAlertRepository) repository).freeze();
  }
}
