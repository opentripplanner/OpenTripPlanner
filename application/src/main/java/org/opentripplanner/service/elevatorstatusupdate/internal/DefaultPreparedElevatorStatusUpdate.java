package org.opentripplanner.service.elevatorstatusupdate.internal;

import java.util.function.Supplier;
import org.opentripplanner.service.elevatorstatusupdate.PreparedElevatorStatusUpdate;
import org.opentripplanner.transit.elevatorstatus.ElevatorStatusChange;
import org.opentripplanner.transit.elevatorstatus.ElevatorStatusRepository;
import org.opentripplanner.transit.transfer.regular.RegularTransferChange;
import org.opentripplanner.transit.transfer.regular.RegularTransferRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The prepared changes of the elevator status and of the transfers.
 * <p>
 * The transfers are not touched if the elevators out of service did not change in the transaction:
 * every change of the elevators out of service also updates the transfers, so they already close
 * the elevators out of service.
 */
record DefaultPreparedElevatorStatusUpdate(
  ElevatorStatusChange elevatorChange,
  RegularTransferChange transferChange
) implements PreparedElevatorStatusUpdate {
  private static final Logger LOG = LoggerFactory.getLogger(
    DefaultPreparedElevatorStatusUpdate.class
  );

  @Override
  public void apply(
    ElevatorStatusRepository elevatorStatus,
    Supplier<? extends RegularTransferRepository<?>> transfers
  ) {
    var before = elevatorStatus.outOfServiceIds();
    elevatorStatus.apply(elevatorChange);
    var outOfServiceIds = elevatorStatus.outOfServiceIds();
    if (outOfServiceIds.equals(before)) {
      return;
    }
    LOG.info("{} elevators are out of service", outOfServiceIds.size());
    transfers.get().apply(transferChange, outOfServiceIds);
  }
}
