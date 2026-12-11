package org.opentripplanner.updater.elevator;

import java.util.function.Supplier;
import org.opentripplanner.transit.elevatorstatus.ElevatorStatusRepository;
import org.opentripplanner.transit.transfer.regular.RegularTransferRepository;

/**
 * An update of the elevator status prepared by {@link ElevatorStatusUpdateService#prepare}. It is
 * owned by one thread at a time: after it is handed over to the writer thread, the thread that
 * prepared it must not use it.
 */
public interface PreparedElevatorStatusUpdate {
  /**
   * Apply the update to the mutable repositories of a transaction, on the transit writer thread.
   * The statuses are applied to the current state of the elevator status, which may have changed
   * since the update was prepared, for example by another update in the same transaction. The
   * transfers are then updated for the elevators out of service, only if they changed. The
   * prepared transfers are used if they still match, else they are prepared again here.
   * <p>
   * The transfer repository is only taken from {@code transfers} if the elevators out of service
   * changed, since taking it publishes a new snapshot of the transfers at commit.
   *
   * @return whether the transfers were prepared again here
   */
  boolean apply(
    ElevatorStatusRepository elevatorStatus,
    Supplier<? extends RegularTransferRepository<?>> transfers
  );
}
