package org.opentripplanner.raptor.rangeraptor.destination;

import org.opentripplanner.raptor.api.view.ArrivalView;
import org.opentripplanner.raptor.path.PathBuilder;
import org.opentripplanner.raptor.spi.RaptorConstants;
import org.opentripplanner.raptor.spi.RaptorCostCalculator;
import org.opentripplanner.raptor.spi.RaptorTripSchedule;

/**
 * Add a transfer leg to the {@link PathBuilder} for a transfer arrival. The transfer used is not
 * kept in the Raptor state, so the duration and the cost are restored here:
 * <ul>
 *   <li>The duration is the time between the two arrivals, minus the wait time added by a via
 *       visit, see {@link ArrivalView#viaWaitTime()}.</li>
 *   <li>The cost is the c1 difference between the two arrivals if c1 is part of the state (McRaptor).
 *       Otherwise, the cost is zero. A search without c1 in the state does not compute the cost of
 *       the path either.</li>
 *   <li>The transfer of a via connection is kept in the state and used as is.</li>
 *   <li>The wait time of a via visit is added to the leg, so it is not part of the wait cost of
 *       the next leg.</li>
 * </ul>
 */
final class TransferLegMapper {

  private TransferLegMapper() {}

  /**
   * @param toStop      the stop the transfer arrives at, in the direction from origin to
   *                    destination.
   * @param viaWaitTime the wait time of a via visit at the {@code toStop}, after the transfer
   */
  static <T extends RaptorTripSchedule> void addTransfer(
    PathBuilder<T> pathBuilder,
    ArrivalView<T> transferArrival,
    int toStop,
    int viaWaitTime
  ) {
    var viaTransfer = transferArrival.viaTransfer();
    if (viaTransfer != null) {
      pathBuilder.viaTransfer(viaTransfer, toStop, viaWaitTime);
      return;
    }
    int duration = transferDuration(transferArrival);
    int c1 = transferArrival.transferC1();

    if (c1 == RaptorConstants.NOT_SET) {
      c1 = RaptorCostCalculator.ZERO_COST;
    }
    pathBuilder.transfer(toStop, duration, c1, viaWaitTime);
  }

  /**
   * The duration of the transfer of an arrival. The wait time of a via visit is part of the time
   * between the arrivals, but not of the transfer.
   */
  static int transferDuration(ArrivalView<?> transferArrival) {
    var viaTransfer = transferArrival.viaTransfer();
    if (viaTransfer != null) {
      return viaTransfer.durationInSeconds();
    }
    return transferArrival.hopDuration() - transferArrival.viaWaitTime();
  }
}
