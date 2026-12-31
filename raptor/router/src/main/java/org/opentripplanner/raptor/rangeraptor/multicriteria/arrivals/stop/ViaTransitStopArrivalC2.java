package org.opentripplanner.raptor.rangeraptor.multicriteria.arrivals.stop;

import org.opentripplanner.raptor.spi.RaptorTripSchedule;

/**
 * A transit arrival which is part of a via visit, see {@link ViaTransitStopArrival}.
 *
 * @param <T> The TripSchedule type defined by the user of the raptor API.
 */
final class ViaTransitStopArrivalC2<T extends RaptorTripSchedule> extends TransitStopArrivalC2<T> {

  private final int viaWaitTime;

  /**
   * @param arrival the arrival to add the wait time to
   * @param slack   the wait time to add
   */
  ViaTransitStopArrivalC2(TransitStopArrivalC2<T> arrival, int slack) {
    super(
      arrival.previous(),
      arrival.stop(),
      arrival.arrivalTime() + slack,
      arrival.c1(),
      arrival.c2(),
      arrival.boardStopPosition(),
      arrival.trip()
    );
    this.viaWaitTime = arrival.viaWaitTime() + slack;
  }

  @Override
  public int viaWaitTime() {
    return viaWaitTime;
  }

  @Override
  public McStopArrival<T> addSlackToArrivalTime(int slack) {
    return new ViaTransitStopArrivalC2<>(this, slack);
  }
}
