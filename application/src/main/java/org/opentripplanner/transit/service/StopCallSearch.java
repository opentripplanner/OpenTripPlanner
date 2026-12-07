package org.opentripplanner.transit.service;

import static org.opentripplanner.utils.time.ServiceDateUtils.calculateRunningDates;

import com.google.common.collect.MinMaxPriorityQueue;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.opentripplanner.model.PickDrop;
import org.opentripplanner.model.TripTimeOnDate;
import org.opentripplanner.transit.api.request.StopCallsRequest;
import org.opentripplanner.transit.model.network.TripPattern;
import org.opentripplanner.transit.model.site.StopLocation;
import org.opentripplanner.transit.model.timetable.Timetable;
import org.opentripplanner.transit.model.timetable.Trip;
import org.opentripplanner.transit.model.timetable.TripTimes;
import org.opentripplanner.utils.time.ServiceDateUtils;

/**
 * Finds the calls at a set of stops within a time window, as described by
 * {@link StopCallsRequest}.
 * <p>
 * A real-time update that changes the stops of a trip, for example its platform, moves the trip to
 * a new pattern and marks it as deleted in its scheduled pattern. The call of such a trip is
 * looked up in the new pattern, so that it is found both at its scheduled and at its real-time
 * stop.
 * <p>
 * Only the {@link StopCallsRequest#numberOfCalls()} earliest calls are kept while searching, so a
 * small limit keeps the memory use low even for a large time window.
 */
class StopCallSearch {

  private final TransitService transitService;
  private final StopCallsRequest request;
  private final ZoneId timeZone;
  private final Comparator<TripTimeOnDate> byCallTime;
  private final long startEpochSecond;
  private final long endEpochSecond;

  StopCallSearch(TransitService transitService, StopCallsRequest request) {
    this.transitService = transitService;
    this.request = request;
    this.timeZone = transitService.getTimeZone();
    // Call times are whole seconds, so rounding the window up keeps [startTime, endTime) exact
    this.startEpochSecond = ceilEpochSecond(request.startTime());
    this.endEpochSecond = ceilEpochSecond(request.endTime());
    // Calls at the same time are sorted by trip and stop position to get a stable order
    this.byCallTime = Comparator.comparingLong(this::callTime)
      .thenComparing(call -> call.getTrip().getId())
      .thenComparingInt(TripTimeOnDate::getStopPosition);
  }

  List<TripTimeOnDate> search() {
    if (request.numberOfCalls() == 0) {
      return List.of();
    }
    MinMaxPriorityQueue<TripTimeOnDate> calls = MinMaxPriorityQueue.orderedBy(byCallTime)
      .maximumSize(request.numberOfCalls())
      .create();
    for (StopLocation stop : request.stopLocations()) {
      for (TripPattern pattern : transitService.findPatterns(stop, true)) {
        searchPattern(stop, pattern, calls);
      }
    }
    var result = new ArrayList<>(calls);
    result.sort(byCallTime);
    return result;
  }

  private void searchPattern(
    StopLocation stop,
    TripPattern pattern,
    MinMaxPriorityQueue<TripTimeOnDate> calls
  ) {
    int maxTripSpanDays = pattern.getScheduledTimetable().getMaxTripSpanDays();
    // One extra day is searched in case real-time delays push a trip into the next service date
    var runningDates = calculateRunningDates(
      request.startTime(),
      Duration.between(request.startTime(), request.endTime()),
      timeZone,
      maxTripSpanDays + 1
    );
    var firstDate = runningDates.getFirst();

    for (LocalDate serviceDate : runningDates) {
      Timetable timetable = transitService.findTimetable(pattern, serviceDate);
      // The extra day is only needed if the real-time trips span more days than the scheduled ones
      if (serviceDate.equals(firstDate) && timetable.getMaxTripSpanDays() == maxTripSpanDays) {
        continue;
      }
      searchTimetable(stop, timetable, serviceDate, calls);
    }
  }

  private void searchTimetable(
    StopLocation stop,
    Timetable timetable,
    LocalDate serviceDate,
    MinMaxPriorityQueue<TripTimeOnDate> calls
  ) {
    var pattern = timetable.getPattern();
    var midnight = ServiceDateUtils.asStartOfService(serviceDate, timeZone).toInstant();
    var servicesRunning = transitService.getServiceCodesRunningForDate(serviceDate);

    for (int stopPos = 0; stopPos < pattern.numberOfStops(); stopPos++) {
      if (pattern.getStop(stopPos) != stop || !isRequestedType(pattern, stopPos)) {
        continue;
      }
      boolean useArrival = usesArrivalTime(pattern, stopPos);
      for (var tripTimes : timetable.getTripTimes()) {
        if (!servicesRunning.contains(tripTimes.getServiceCode())) {
          continue;
        }
        TripTimeOnDate call;
        if (tripTimes.isDeleted()) {
          call = findMovedCall(pattern, stopPos, tripTimes.getTrip(), serviceDate, midnight);
        } else if (mayBeInTimeWindow(tripTimes, stopPos, useArrival, midnight.getEpochSecond())) {
          call = new TripTimeOnDate(tripTimes, stopPos, pattern, serviceDate, midnight);
        } else {
          continue;
        }
        if (call != null && isInTimeWindow(callTime(call)) && isRequestedCancellation(call)) {
          calls.add(call);
        }
      }
    }
  }

  /**
   * Find the call of a trip that a real-time update moved from the given scheduled pattern to a
   * new pattern, for example because of a platform change. Returns {@code null} if
   * <ul>
   *   <li>the trip was deleted rather than moved,</li>
   *   <li>the call is at one of the requested stops in the new pattern, since it is found there, or
   *   </li>
   *   <li>the call in the new pattern is not of the requested type, for example because boarding
   *   is no longer possible.</li>
   * </ul>
   */
  @Nullable
  private TripTimeOnDate findMovedCall(
    TripPattern scheduledPattern,
    int scheduledStopPos,
    Trip trip,
    LocalDate serviceDate,
    Instant midnight
  ) {
    var pattern = transitService.findNewTripPatternForModifiedTrip(trip.getId(), serviceDate);
    if (pattern == null) {
      return null;
    }
    var tripTimes = transitService.findTimetable(pattern, serviceDate).getTripTimes(trip);
    if (tripTimes == null) {
      return null;
    }
    for (int stopPos = 0; stopPos < pattern.numberOfStops(); stopPos++) {
      var call = new TripTimeOnDate(tripTimes, stopPos, pattern, serviceDate, midnight);
      if (!call.isScheduledAt(scheduledPattern, scheduledStopPos)) {
        continue;
      }
      if (request.stopLocations().contains(call.getStop())) {
        return null;
      }
      if (!isRequestedType(pattern, stopPos)) {
        return null;
      }
      return call;
    }
    return null;
  }

  private boolean isRequestedType(TripPattern pattern, int stopPos) {
    return switch (request.arrivalDeparture()) {
      case BOTH -> isDeparture(pattern, stopPos) || isArrival(pattern, stopPos);
      case DEPARTURES -> isDeparture(pattern, stopPos);
      case ARRIVALS -> isArrival(pattern, stopPos);
    };
  }

  /**
   * A cheap check on the primitive times before a call is created. The time of the call is either
   * its real-time or its scheduled time, see {@link #callTime(TripTimeOnDate)}.
   */
  private boolean mayBeInTimeWindow(
    TripTimes<?> tripTimes,
    int stopPos,
    boolean useArrival,
    long midnight
  ) {
    int realTime = useArrival
      ? tripTimes.getArrivalTime(stopPos)
      : tripTimes.getDepartureTime(stopPos);
    int scheduled = useArrival
      ? tripTimes.getScheduledArrivalTime(stopPos)
      : tripTimes.getScheduledDepartureTime(stopPos);
    return isInTimeWindow(midnight + realTime) || isInTimeWindow(midnight + scheduled);
  }

  private boolean isInTimeWindow(long epochSecond) {
    return epochSecond >= startEpochSecond && epochSecond < endEpochSecond;
  }

  private boolean isRequestedCancellation(TripTimeOnDate call) {
    var policy = request.cancellationPolicy();
    return call.isCanceledEffectively()
      ? policy.includesCancellations()
      : !policy.onlyCancellations();
  }

  /**
   * The time of the call in epoch seconds: the real-time departure, falling back to the scheduled
   * departure. The arrival is used instead if only alighting is possible, or if only arrivals are
   * requested.
   */
  private long callTime(TripTimeOnDate call) {
    int time = usesArrivalTime(call.pattern(), call.getStopPosition())
      ? call.getRealtimeArrival()
      : call.getRealtimeDeparture();
    return call.getServiceDayMidnight() + time;
  }

  private boolean usesArrivalTime(TripPattern pattern, int stopPos) {
    return (
      request.arrivalDeparture() == ArrivalDeparture.ARRIVALS || !isDeparture(pattern, stopPos)
    );
  }

  /**
   * Whether the call at this stop position is a departure, i.e. boarding is possible. Unlike
   * {@link TripPattern#canBoard(int)}, the last stop of a trip is never a departure, whatever the
   * pick-up type in the data says, and a canceled pick-up still counts, so that canceled calls can
   * be returned.
   */
  private static boolean isDeparture(TripPattern pattern, int stopPos) {
    return (
      stopPos < pattern.numberOfStops() - 1 && !pattern.getBoardType(stopPos).is(PickDrop.NONE)
    );
  }

  /**
   * Whether the call at this stop position is an arrival, i.e. alighting is possible. Unlike
   * {@link TripPattern#canAlight(int)}, the first stop of a trip is never an arrival, whatever the
   * drop-off type in the data says, and a canceled drop-off still counts, so that canceled calls
   * can be returned.
   */
  private static boolean isArrival(TripPattern pattern, int stopPos) {
    return stopPos > 0 && !pattern.getAlightType(stopPos).is(PickDrop.NONE);
  }

  /** The first whole epoch second at or after the given instant. */
  private static long ceilEpochSecond(Instant instant) {
    return instant.getNano() == 0 ? instant.getEpochSecond() : instant.getEpochSecond() + 1;
  }
}
