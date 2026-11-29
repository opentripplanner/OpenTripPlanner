package org.opentripplanner.routing.algorithm.raptoradapter.transit.request;

import org.opentripplanner.raptor.spi.RaptorBoardOrAlightEvent;
import org.opentripplanner.raptor.spi.RaptorConstants;
import org.opentripplanner.raptor.spi.RaptorTransferConstraint;
import org.opentripplanner.raptor.spi.RaptorTripSchedule;
import org.opentripplanner.raptor.spi.RaptorTripScheduleSearch;
import org.opentripplanner.raptor.spi.SearchDirection;
import org.opentripplanner.utils.tostring.ToStringBuilder;

/**
 * The purpose of this class is to optimize the search for a trip schedule for a given pattern and
 * stop. Normally the search scan from the upper bound index and down, it can do so because the
 * trips are ordered after the FIRST stop boarding times. We also assume that trips do not pass each
 * other; Hence trips IN SERVICE on a given day will be in order for all other stops too.
 * <p>
 * The search uses a binary search if the number of trip schedules is above a given threshold. A
 * linear search is slow when the number of schedules is very large, let say more than 300 trip
 * schedules.
 * <p>
 * If the trips depart from every stop in trip index order, see
 * {@link TripSearchTimetable#departuresInTripOrder()}, the first trip to board is found with a
 * binary search alone; it is the same trip the scan finds. The binary search starts around the
 * trip found last, since the boardings along a pattern mostly find the same trip, or one close to
 * it.
 *
 * @param <T> The TripSchedule type defined by the user of the raptor API.
 */
public final class TripScheduleBoardSearch<T extends RaptorTripSchedule> implements
  RaptorTripScheduleSearch<T>,
  RaptorBoardOrAlightEvent<T> {

  private final TripSearchTimetable<T> timetable;
  private final int nTrips;
  private final int binarySearchThreshold;
  private final boolean departuresInTripOrder;

  private int earliestBoardTime;
  private int stopPositionInPattern;
  private int tripIndexUpperBound = UNBOUNDED_TRIP_INDEX;

  private T candidateTrip;
  private int candidateTripIndex = RaptorConstants.NOT_FOUND;

  private T lastTrip;
  private int lastTripIndex = RaptorConstants.NOT_FOUND;

  /**
   * Use {@link TripScheduleSearchFactory#create(SearchDirection, TripSearchTimetable)} to create a
   * trip schedule search.
   */
  TripScheduleBoardSearch(TripSearchTimetable<T> timetable, int binarySearchThreshold) {
    this.timetable = timetable;
    this.nTrips = timetable.numberOfTripSchedules();
    this.binarySearchThreshold = binarySearchThreshold;
    this.departuresInTripOrder = timetable.departuresInTripOrder();
  }

  /* TripScheduleBoardOrAlightEvent implementation using fly-weight pattern */

  @Override
  public T trip() {
    return candidateTrip;
  }

  @Override
  public int tripScheduleIndex() {
    return candidateTripIndex;
  }

  @Override
  public int time() {
    return candidateTrip.departure(stopPositionInPattern);
  }

  @Override
  public int earliestBoardTime() {
    return earliestBoardTime;
  }

  /**
   * The trips that depart at or after the earliest board time are the last of the trips searched,
   * and the search finds the first of them. An earlier board time gives another trip once the trip
   * before that one departs at or after it; if there is no trip before it, no time does.
   * <p>
   * The exception is the search of a large set of trips that do not depart in trip order: where
   * it starts depends on the earliest board time, so the margin is unknown.
   */
  @Override
  public int earliestBoardTimeMargin() {
    final boolean unbounded = tripIndexUpperBound == UNBOUNDED_TRIP_INDEX;

    if (unbounded && !departuresInTripOrder && nTrips > binarySearchThreshold) {
      return 0;
    }
    int firstTripToBoard = candidateTripIndex;

    if (firstTripToBoard == RaptorConstants.NOT_FOUND) {
      firstTripToBoard = unbounded ? nTrips : tripIndexUpperBound;
    }
    if (firstTripToBoard <= 0) {
      return Integer.MAX_VALUE;
    }
    return earliestBoardTime - timetable.departureTime(stopPositionInPattern, firstTripToBoard - 1);
  }

  @Override
  public int stopPositionInPattern() {
    return stopPositionInPattern;
  }

  @Override
  public RaptorTransferConstraint transferConstraint() {
    return RaptorTransferConstraint.REGULAR_TRANSFER;
  }

  @Override
  public boolean empty() {
    return candidateTripIndex == RaptorConstants.NOT_FOUND;
  }

  /* TripScheduleSearch implementation */

  /**
   * Find the first trip leaving from the given stop AFTER the the 'earliestTime', but before the
   * given trip ({@code tripIndexUpperBound}).
   *
   * @param earliestTime          The time of arrival at the given stop for the previous trip.
   * @param stopPositionInPattern The stop to board
   * @param tripIndexUpperBound   Upper bound for trip index to search for. Exclusive - search start
   *                              at {@code tripIndexUpperBound - 1}. Use {@code -1} (negative
   *                              value) for an unbounded search.
   */
  @Override
  public RaptorBoardOrAlightEvent<T> search(
    int earliestTime,
    int stopPositionInPattern,
    int tripIndexUpperBound
  ) {
    this.earliestBoardTime = earliestTime;
    this.stopPositionInPattern = stopPositionInPattern;
    this.tripIndexUpperBound = tripIndexUpperBound;
    this.candidateTrip = null;
    this.candidateTripIndex = RaptorConstants.NOT_FOUND;

    // No previous trip is found
    if (tripIndexUpperBound == UNBOUNDED_TRIP_INDEX) {
      if (departuresInTripOrder) {
        return findFirstBoardingInTripOrder();
      }
      if (nTrips > binarySearchThreshold) {
        return findFirstBoardingOptimizedForLargeSetOfTrips();
      } else {
        return findBoardingBySteppingBackwardsInTime(nTrips);
      }
    }
    // We have already found a candidate in a previous search;
    // Hence searching reverse from the upper bound is the fastest way to proceed.
    return findBoardingBySteppingBackwardsInTime(tripIndexUpperBound);
  }

  @Override
  public String toString() {
    return ToStringBuilder.of(TripScheduleBoardSearch.class)
      .addObj("nTrips", nTrips)
      .addObj("earliestBoardTime", earliestBoardTime)
      .addObj("stopPos", stopPositionInPattern)
      .addObj("tripIndex", candidateTripIndex)
      .addObj("trip", candidateTrip)
      .toString();
  }

  /* private methods */

  /**
   * Find the first trip departing at or after the {@code earliestBoardTime} with a binary search.
   * The departure times at the stop must be in trip order; the trips that can be boarded are then
   * the last ones, and the first of them is the trip the scan finds.
   * <p>
   * Before the binary search, the range is narrowed around the trip found last: the trips at a
   * distance of 1, 2, 4 and so on from it are tested until the trip to board lies between two of
   * them. This only changes which trips are compared, not the trip found.
   */
  private RaptorBoardOrAlightEvent<T> findFirstBoardingInTripOrder() {
    // All trips before 'lower' depart too early, all trips from 'upper' can be boarded
    int lower = 0;
    int upper = nTrips;

    final int last = lastTripIndex;

    if (last != RaptorConstants.NOT_FOUND) {
      int step = 1;

      if (timetable.departureTime(stopPositionInPattern, last) >= earliestBoardTime) {
        upper = last;
        while (upper - step >= 0) {
          int i = upper - step;
          if (timetable.departureTime(stopPositionInPattern, i) >= earliestBoardTime) {
            upper = i;
            step <<= 1;
          } else {
            lower = i + 1;
            break;
          }
        }
      } else {
        lower = last + 1;
        while (lower - 1 + step < nTrips) {
          int i = lower - 1 + step;
          if (timetable.departureTime(stopPositionInPattern, i) >= earliestBoardTime) {
            upper = i;
            break;
          } else {
            lower = i + 1;
            step <<= 1;
          }
        }
      }
    }

    while (lower < upper) {
      int m = (lower + upper) >>> 1;

      if (timetable.departureTime(stopPositionInPattern, m) >= earliestBoardTime) {
        upper = m;
      } else {
        lower = m + 1;
      }
    }
    if (lower < nTrips) {
      candidateTripIndex = lower;
      candidateTrip = tripSchedule(lower);
    }
    return this;
  }

  private RaptorBoardOrAlightEvent<T> findFirstBoardingOptimizedForLargeSetOfTrips() {
    int indexBestGuess = binarySearchForTripIndex();

    // Use the upper bound from the binary search to look for a candidate trip
    // We can not use lower bound to exit the search. We need to continue
    // until we find a valid trip in service.
    var result = findBoardingBySteppingBackwardsInTime(indexBestGuess);

    // If a valid result is found and we can return
    if (!result.empty()) {
      return this;
    }

    // No trip schedule below the best guess was found. This may happen if enough
    // trips are not in service.
    //
    // So we have to search for the first valid trip schedule after that.
    return findBoardingBySteppingForwardInTime(indexBestGuess);
  }

  /**
   * This method search for the first scheduled trip boarding, after or equals to the given
   * {@code earliestBoardTime}. Only trips with a trip index smaller than the given
   * {@code tripIndexUpperBound} is considered.
   * <p>
   * The search searches backwards until index 0 is reached (inclusive).
   *
   * @param tripIndexUpperBound The trip index upper bound, where search start (exclusive).
   */
  private RaptorBoardOrAlightEvent<T> findBoardingBySteppingBackwardsInTime(
    int tripIndexUpperBound
  ) {
    for (int i = tripIndexUpperBound - 1; i >= 0; --i) {
      if (timetable.departureTime(stopPositionInPattern, i) >= earliestBoardTime) {
        candidateTripIndex = i;
      } else {
        // this trip arrives too early. We can break out of the loop since
        // trips are sorted by departure time (trips in given schedule)
        // Trips passing another trip is not accounted for if both are in service.
        break;
      }
    }
    if (candidateTripIndex != RaptorConstants.NOT_FOUND) {
      candidateTrip = tripSchedule(candidateTripIndex);
    }
    return this;
  }

  /**
   * This method search for the first scheduled trip boarding, after or equals to the given
   * {@code earliestBoardTime}.
   *
   * @param tripIndexLowerBound The trip index lower bound, where search start (inclusive).
   */
  private RaptorBoardOrAlightEvent<T> findBoardingBySteppingForwardInTime(
    final int tripIndexLowerBound
  ) {
    for (int i = tripIndexLowerBound; i < nTrips; ++i) {
      if (timetable.departureTime(stopPositionInPattern, i) >= earliestBoardTime) {
        candidateTrip = tripSchedule(i);
        candidateTripIndex = i;
        return this;
      }
    }
    return this;
  }

  /**
   * The schedule of the trip with the given index. The last one is cached: the searches of one
   * visit of the route often find the same trip, and the timetable may create a new schedule
   * object every time it is asked for one.
   */
  private T tripSchedule(int tripIndex) {
    if (tripIndex != lastTripIndex) {
      lastTrip = timetable.getTripSchedule(tripIndex);
      lastTripIndex = tripIndex;
    }
    return lastTrip;
  }

  /**
   * Do a binary search to find the approximate upper bound index for where to start the search.
   * <p>
   * This is just a guess and we return when the trip with a best valid departure is in the range
   * of the next {@link #binarySearchThreshold}.
   *
   * @return a better upper bound index (exclusive)
   */
  private int binarySearchForTripIndex() {
    int lower = 0;
    int upper = nTrips;

    // Do a binary search to find where to start the search.
    while (upper - lower > binarySearchThreshold) {
      int m = (lower + upper) / 2;

      if (timetable.departureTime(stopPositionInPattern, m) >= earliestBoardTime) {
        upper = m;
      } else {
        lower = m;
      }
    }
    return upper == nTrips ? nTrips : upper + 1;
  }
}
