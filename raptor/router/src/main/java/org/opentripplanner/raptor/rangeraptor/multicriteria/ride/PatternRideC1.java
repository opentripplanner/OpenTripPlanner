package org.opentripplanner.raptor.rangeraptor.multicriteria.ride;

import org.opentripplanner.raptor.rangeraptor.multicriteria.arrivals.stop.McStopArrival;
import org.opentripplanner.raptor.spi.RaptorCostCalculator;
import org.opentripplanner.raptor.spi.RaptorTripSchedule;
import org.opentripplanner.raptor.util.paretoset.ParetoComparator;
import org.opentripplanner.utils.tostring.ToStringBuilder;

/**
 * A {@link AbstractPatternRide} with support for c1 {@code generalized-cost}.
 */
public final class PatternRideC1<T extends RaptorTripSchedule> extends AbstractPatternRide<T> {

  // Pareto vector: [relativeCost, tripSortIndex]

  public PatternRideC1(
    McStopArrival<T> prevArrival,
    int boardStopPosition,
    int boardTime,
    int boardC1,
    int relativeC1,
    int tripSortIndex,
    T trip
  ) {
    super(prevArrival, boardStopPosition, boardTime, boardC1, relativeC1, tripSortIndex, trip);
  }

  public static <T extends RaptorTripSchedule> PatternRideFactory<T, PatternRideC1<T>> factory() {
    return new PatternRideFactory<T, PatternRideC1<T>>() {
      @Override
      public PatternRideC1<T> createPatternRide(
        McStopArrival<T> prevArrival,
        int boardStopPosition,
        int boardTime,
        int boardCost1,
        int relativeCost1,
        T trip
      ) {
        return new PatternRideC1<>(
          prevArrival,
          boardStopPosition,
          boardTime,
          boardCost1,
          relativeCost1,
          trip.tripSortIndex(),
          trip
        );
      }

      @Override
      public int rideC2(McStopArrival<T> prevArrival) {
        return RaptorCostCalculator.ZERO_COST;
      }
    };
  }

  public static <T extends RaptorTripSchedule> ParetoComparator<
    PatternRideC1<T>
  > paretoComparatorRelativeCost() {
    return (l, r) -> l.compareArrivalTime(r) || l.compareC1(r);
  }

  /**
   * Compares the criteria of two rides as {@link #paretoComparatorRelativeCost()} compares two
   * rides. The c2 is not used.
   */
  public static PatternRideCriteriaComparator compareRelativeCost() {
    return (lt, lc1, lc2, rt, rc1, rc2) -> lt < rt || lc1 < rc1;
  }

  @Override
  public final int c2() {
    return RaptorCostCalculator.ZERO_COST;
  }

  @Override
  public String toString() {
    return toString(ToStringBuilder.of(PatternRideC1.class), null);
  }
}
