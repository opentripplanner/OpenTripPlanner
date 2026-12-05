package org.opentripplanner.raptor.rangeraptor.multicriteria.ride;

import org.opentripplanner.raptor.rangeraptor.multicriteria.arrivals.stop.McStopArrival;
import org.opentripplanner.raptor.spi.RaptorTripPattern;
import org.opentripplanner.raptor.spi.RaptorTripSchedule;

public interface PatternRideFactory<
  T extends RaptorTripSchedule,
  R extends AbstractPatternRide<T>
> {
  R createPatternRide(
    McStopArrival<T> prevArrival,
    int boardStopPosition,
    int boardTime,
    int boardCost1,
    int relativeCost1,
    T trip
  );

  /**
   * The c2 of the ride {@link #createPatternRide} creates for the given previous arrival. With
   * it, a ride can be compared with other rides before it is created.
   */
  int rideC2(McStopArrival<T> prevArrival);

  /**
   * This method is called for each pattern before boarding. It allows the factory to compute and
   * cache values for each pattern, which can be used when creating rides. This optimization make
   * sure the pattern is accesses once - before potentially hundreds of boardings.
   */
  default void prepareForTransitWith(RaptorTripPattern pattern) {}
}
