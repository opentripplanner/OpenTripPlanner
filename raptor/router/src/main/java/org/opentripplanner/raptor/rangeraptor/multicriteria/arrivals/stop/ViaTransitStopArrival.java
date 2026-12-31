package org.opentripplanner.raptor.rangeraptor.multicriteria.arrivals.stop;

import org.opentripplanner.raptor.spi.RaptorTripSchedule;

/**
 * A transit arrival which is part of a via visit. The visit has added a wait time to the arrival
 * time, see {@link #viaWaitTime()}. The wait time is the sum, if the arrival is a visit of more than
 * one via location.
 *
 * @param <T> The TripSchedule type defined by the user of the raptor API.
 */
final class ViaTransitStopArrival<T extends RaptorTripSchedule> extends TransitStopArrival<T> {

  private final int viaWaitTime;

  /**
   * @param arrival the arrival to add the wait time to
   * @param slack   the wait time to add
   */
  ViaTransitStopArrival(TransitStopArrival<T> arrival, int slack) {
    super(
      arrival.previous(),
      arrival.stop(),
      arrival.arrivalTime() + slack,
      arrival.c1(),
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
    return new ViaTransitStopArrival<>(this, slack);
  }
}
