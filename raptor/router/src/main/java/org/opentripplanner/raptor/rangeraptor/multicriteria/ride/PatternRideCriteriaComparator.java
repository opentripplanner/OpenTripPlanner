package org.opentripplanner.raptor.rangeraptor.multicriteria.ride;

/**
 * Compares the criteria of two pattern rides for pareto dominance: the trip sort index, the
 * relative {@code c1} and {@code c2}. The criteria are passed as values, so a ride can be compared
 * with other rides before it is created.
 */
@FunctionalInterface
public interface PatternRideCriteriaComparator {
  /**
   * Returns {@code true} if at least one criterion of the left ride is better than the
   * corresponding criterion of the right ride.
   */
  boolean leftDominanceExist(
    int leftTripSortIndex,
    int leftRelativeC1,
    int leftC2,
    int rightTripSortIndex,
    int rightRelativeC1,
    int rightC2
  );
}
