package org.opentripplanner.transit.service;

import java.time.LocalDate;
import org.opentripplanner.transit.model.timetable.TripTimes;

/**
 * Helper class for filtering TripTimes.
 */
public class TripTimesHelper {

  /**
   * Returns true if the {@code tripTimes} should be considered cancelled on the given service date
   * and {@code includeCancellation} is {@code false}.
   * <p>
   * Always returns {@code true} if the trip times is deleted.
   */
  public static boolean skipByTripCancellationOrDeletion(
    TripTimes<?> tripTimes,
    LocalDate serviceDate,
    boolean includeCancellations
  ) {
    if (tripTimes.isDeleted()) {
      return true;
    }

    return (
      (tripTimes.isCanceled() || tripTimes.getTrip().isNetexCanceledOrReplaced(serviceDate)) &&
      !includeCancellations
    );
  }
}
