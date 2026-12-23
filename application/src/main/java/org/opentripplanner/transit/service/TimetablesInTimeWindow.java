package org.opentripplanner.transit.service;

import static org.opentripplanner.utils.time.ServiceDateUtils.calculateRunningDates;

import com.carrotsearch.hppc.IntSet;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.opentripplanner.transit.model.network.TripPattern;
import org.opentripplanner.transit.model.timetable.Timetable;

/**
 * Finds the timetables of a pattern with trips that may call at a stop within a time window: one
 * timetable for each service date whose trips can reach the window. This includes earlier service
 * dates for overnight and multi-day trips, and the trips delayed into the window by real-time
 * updates.
 * <p>
 * The departure boards of {@link StopTimesHelper} and the {@link StopCallSearch} both use it. Each
 * of them applies its own rules for which calls in the timetables are in the window.
 */
final class TimetablesInTimeWindow {

  private TimetablesInTimeWindow() {}

  /**
   * Called for each service date of a pattern that needs to be searched.
   */
  @FunctionalInterface
  interface TimetableConsumer {
    /**
     * @param serviceDate     The service date of the trips in the timetable.
     * @param timetable       The real-time timetable of the pattern on the service date, or the
     *                        scheduled one if there are no real-time updates.
     * @param servicesRunning The service codes running on the service date. Trips with other
     *                        service codes do not run on this date, and must be skipped.
     */
    void accept(LocalDate serviceDate, Timetable timetable, IntSet servicesRunning);
  }

  /**
   * Call the consumer with each service date and timetable of the pattern that may have trips in
   * the time window {@code [startTime, startTime + timeRange]}, in the order of the service dates.
   */
  static void forEach(
    TransitService transitService,
    TripPattern pattern,
    Instant startTime,
    Duration timeRange,
    TimetableConsumer consumer
  ) {
    int maxTripSpanDays = pattern.getScheduledTimetable().getMaxTripSpanDays();

    // The `maxTripSpanDays + 1` "overselects" the running dates to account for delays of up to
    // 24 hours. Searching the extra day had a performance overhead of ~25% (Bergen, Norway), so it
    // is skipped below unless real-time updates have delayed its trips into the next service day.
    List<LocalDate> runningDates = calculateRunningDates(
      startTime,
      timeRange,
      transitService.getTimeZone(),
      maxTripSpanDays + 1
    );

    for (int i = 0; i < runningDates.size(); i++) {
      LocalDate serviceDate = runningDates.get(i);
      Timetable timetable = transitService.findTimetable(pattern, serviceDate);

      // The extra first day is only needed if the real-time trips span more days than the
      // scheduled ones. This is never the case if there is no real-time data for the day.
      if (i == 0 && timetable.getMaxTripSpanDays() == maxTripSpanDays) {
        continue;
      }
      consumer.accept(
        serviceDate,
        timetable,
        transitService.getServiceCodesRunningForDate(serviceDate)
      );
    }
  }
}
