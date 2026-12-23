package org.opentripplanner.model;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.stream.IntStream;
import org.jspecify.annotations.Nullable;
import org.opentripplanner.core.model.i18n.I18NString;
import org.opentripplanner.transit.model.network.ReplacedByRelation;
import org.opentripplanner.transit.model.network.TripPattern;
import org.opentripplanner.transit.model.site.StopLocation;
import org.opentripplanner.transit.model.timetable.OccupancyStatus;
import org.opentripplanner.transit.model.timetable.RealTimeTripState;
import org.opentripplanner.transit.model.timetable.StopTimeKey;
import org.opentripplanner.transit.model.timetable.Timetable;
import org.opentripplanner.transit.model.timetable.Trip;
import org.opentripplanner.transit.model.timetable.TripTimes;
import org.opentripplanner.transit.model.timetable.booking.BookingInfo;
import org.opentripplanner.utils.lang.IntUtils;
import org.opentripplanner.utils.tostring.ToStringBuilder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Represents a Trip at a specific stop index and on a specific service day. This is a read-only
 * data transfer object used to pass information from the OTP internal model to the APIs.
 */
public class TripTimeOnDate {

  private static final Logger LOG = LoggerFactory.getLogger(TripTimeOnDate.class);

  public static final int UNDEFINED = -1;

  private final TripTimes<?> tripTimes;
  private final int stopPosition;
  // This is only needed because TripTimes has no reference to TripPattern
  private final TripPattern tripPattern;

  @Nullable
  private final LocalDate serviceDate;

  private final long midnight;

  public TripTimeOnDate(TripTimes<?> tripTimes, int stopPosition, TripPattern tripPattern) {
    this.tripTimes = tripTimes;
    this.stopPosition = stopPosition;
    this.tripPattern = tripPattern;
    this.serviceDate = null;
    this.midnight = UNDEFINED;
  }

  public TripTimeOnDate(
    TripTimes<?> tripTimes,
    int stopPosition,
    TripPattern tripPattern,
    @Nullable LocalDate serviceDate,
    @Nullable Instant midnight
  ) {
    this.tripTimes = tripTimes;
    this.stopPosition = stopPosition;
    this.tripPattern = tripPattern;
    this.serviceDate = serviceDate;
    this.midnight = midnight != null ? midnight.getEpochSecond() : UNDEFINED;
  }

  /**
   * Must pass in both Timetable and Trip, because TripTimes do not have a reference to
   * StopPatterns.
   *
   * @return null if the trip does not exist in the timetable
   */
  @Nullable
  public static List<TripTimeOnDate> fromTripTimes(Timetable table, Trip trip) {
    var times = table.getTripTimes(trip);
    if (times == null) {
      return null;
    }
    List<TripTimeOnDate> out = new ArrayList<>();
    for (int i = 0; i < times.getNumStops(); ++i) {
      out.add(new TripTimeOnDate(times, i, table.getPattern()));
    }
    return out;
  }

  /**
   * Must pass in both Timetable and Trip, because TripTimes do not have a reference to
   * StopPatterns. <br>
   * If the timetable does not contain the trip, scheduledTimetable is used instead.
   *
   * @param table       the timetable for the service day
   * @param serviceDate service day to set
   */
  public static List<TripTimeOnDate> fromTripTimesWithScheduleFallback(
    Timetable table,
    Trip trip,
    LocalDate serviceDate,
    Instant midnight
  ) {
    var times = table.getTripTimes(trip);
    if (times == null) {
      Timetable scheduledTimetable = table.getPattern().getScheduledTimetable();
      return fromTripTimes(scheduledTimetable, trip);
    }
    List<TripTimeOnDate> out = new ArrayList<>();
    for (int i = 0; i < times.getNumStops(); ++i) {
      out.add(new TripTimeOnDate(times, i, table.getPattern(), serviceDate, midnight));
    }
    return out;
  }

  /**
   * Must pass in both Timetable and Trip, because TripTimes do not have a reference to
   * StopPatterns. <br>
   * The timetable given must correspond to the service day so that it must contain the trip.
   *
   * @param table       the timetable for the service day
   * @param serviceDate service day to set
   */
  public static List<TripTimeOnDate> fromTripTimes(
    Timetable table,
    Trip trip,
    LocalDate serviceDate,
    Instant midnight
  ) {
    // The timetable given should always contain the trip.
    // if the trip doesn't run on the date, the scheduled timetable should be given.
    var times = Objects.requireNonNull(table.getTripTimes(trip));
    List<TripTimeOnDate> out = new ArrayList<>();
    for (int i = 0; i < times.getNumStops(); ++i) {
      out.add(new TripTimeOnDate(times, i, table.getPattern(), serviceDate, midnight));
    }
    return out;
  }

  /**
   * Get first stop TripTimeOnDate from Timetable.
   */
  public static TripTimeOnDate firstFromTripTimes(
    Timetable table,
    Trip trip,
    LocalDate serviceDate,
    Instant midnight
  ) {
    var times = table.getTripTimes(trip);
    return new TripTimeOnDate(times, 0, table.getPattern(), serviceDate, midnight);
  }

  /**
   * Get last stop TripTimeOnDate from Timetable.
   */
  public static TripTimeOnDate lastFromTripTimes(
    Timetable table,
    Trip trip,
    LocalDate serviceDate,
    Instant midnight
  ) {
    var times = table.getTripTimes(trip);
    return new TripTimeOnDate(
      times,
      times.getNumStops() - 1,
      table.getPattern(),
      serviceDate,
      midnight
    );
  }

  /**
   * A comparator that uses real time departure if it is available, otherwise the scheduled
   * departure.
   */
  public static Comparator<TripTimeOnDate> compareByDeparture() {
    return Comparator.comparing(t -> t.getServiceDayMidnight() + t.getRealtimeDeparture());
  }

  /**
   * A comparator that uses the scheduled departure time only.
   */
  public static Comparator<TripTimeOnDate> compareByScheduledDeparture() {
    return Comparator.comparing(t -> t.getServiceDayMidnight() + t.getScheduledDeparture());
  }

  public StopLocation getStop() {
    return tripPattern.getStop(stopPosition);
  }

  /**
   * The scheduled stop for this call, equal to {@link #getStop()} unless the stop was changed by a
   * real time update. Falls back to the real time stop for extra calls and if the real-time stops
   * of the trip can't be matched to the scheduled stops.
   */
  public StopLocation getScheduledStop(TripPattern scheduledTripPattern) {
    var scheduledPos = scheduledStopPosition(scheduledTripPattern);
    return scheduledPos.isPresent()
      ? scheduledTripPattern.getStop(scheduledPos.getAsInt())
      : getStop();
  }

  /**
   * Find the originally scheduled stop for this call. It differs from {@link #getStop()} if the
   * stop, for example the platform, was changed by a real-time update.
   * <p>
   * Returns {@code null} if the call has no scheduled stop: if the trip or the call was added by a
   * real-time update, or if the real-time stops of the trip can't be matched to the scheduled
   * stops.
   */
  @Nullable
  public StopLocation findScheduledStop(TripPattern scheduledTripPattern) {
    if (tripTimes.isAdded()) {
      return null;
    }
    var scheduledPos = scheduledStopPosition(scheduledTripPattern);
    return scheduledPos.isPresent() ? scheduledTripPattern.getStop(scheduledPos.getAsInt()) : null;
  }

  /**
   * Whether this call is the visit at the given stop position in the scheduled pattern. This is
   * used to find the real-time call of a trip that a real-time update moved to another pattern.
   * <p>
   * Returns {@code false} for extra calls and if the real-time stops of the trip can't be matched
   * to the scheduled stops.
   */
  public boolean isScheduledAt(TripPattern scheduledTripPattern, int scheduledStopPosition) {
    var scheduledPos = scheduledStopPosition(scheduledTripPattern);
    return scheduledPos.isPresent() && scheduledPos.getAsInt() == scheduledStopPosition;
  }

  /**
   * The position of this call in the given scheduled pattern, which differs from
   * {@link #getStopPosition()} if extra calls have been added to the trip by a real-time update.
   * <p>
   * The real-time stops of the trip can be matched to the scheduled stops if they are the
   * scheduled stops plus any extra calls. This is not the case if, for example, a replacement trip
   * calls at more or fewer stops than scheduled.
   *
   * @return empty if this call is an extra call, which is not part of the scheduled pattern, or if
   *         the real-time stops of the trip can't be matched to the scheduled stops
   */
  private OptionalInt scheduledStopPosition(TripPattern scheduledTripPattern) {
    if (isExtraCall()) {
      return OptionalInt.empty();
    }
    int numberOfStops = tripPattern.numberOfStops();
    int numberOfScheduledStops = numberOfStops - numberOfExtraCallsBefore(numberOfStops);
    if (numberOfScheduledStops != scheduledTripPattern.numberOfStops()) {
      return OptionalInt.empty();
    }
    return OptionalInt.of(stopPosition - numberOfExtraCallsBefore(stopPosition));
  }

  /** The number of extra calls in this trip before the given stop position. */
  private int numberOfExtraCallsBefore(int position) {
    return (int) IntStream.range(0, position).filter(tripTimes::isExtraCall).count();
  }

  public int getStopPosition() {
    return stopPosition;
  }

  public TripTimes<?> getTripTimes() {
    return tripTimes;
  }

  /**
   * Returns true if there is either a scheduled arrival or a scheduled departure time. If neither
   * is the case, this indicates that it's a flexible time window instead.
   */
  public boolean hasScheduledTimes() {
    return (
      tripTimes.getScheduledArrivalTime(stopPosition) != StopTime.MISSING_VALUE &&
      tripTimes.getScheduledDepartureTime(stopPosition) != StopTime.MISSING_VALUE
    );
  }

  public int getScheduledArrival() {
    return tripTimes.getScheduledArrivalTime(stopPosition);
  }

  /**
   * Returns the scheduled arrival as an Instant.
   */
  public Instant scheduledArrival() {
    return toInstant(getScheduledArrival());
  }

  /**
   * @return The GTFS stop sequence of the stop time.
   */
  public int getGtfsSequence() {
    return tripTimes.gtfsSequenceOfStopIndex(stopPosition);
  }

  public int getScheduledDeparture() {
    return tripTimes.getScheduledDepartureTime(stopPosition);
  }

  /**
   * Returns the scheduled departure as an Instant.
   */
  public Instant scheduledDeparture() {
    return toInstant(getScheduledDeparture());
  }

  public int getRealtimeArrival() {
    return isCancelledStop() || isNoDataStop()
      ? tripTimes.getScheduledArrivalTime(stopPosition)
      : tripTimes.getArrivalTime(stopPosition);
  }

  public int getRealtimeDeparture() {
    return isCancelledStop() || isNoDataStop()
      ? tripTimes.getScheduledDepartureTime(stopPosition)
      : tripTimes.getDepartureTime(stopPosition);
  }

  /**
   * Returns the actual arrival time if available. Otherwise -1 is returned.
   */
  public int getActualArrival() {
    return hasArrived() ? tripTimes.getArrivalTime(stopPosition) : UNDEFINED;
  }

  /**
   * Returns the actual departure time if available. Otherwise -1 is returned.
   */
  public int getActualDeparture() {
    return hasDeparted() ? tripTimes.getDepartureTime(stopPosition) : UNDEFINED;
  }

  public int getArrivalDelay() {
    return isCancelledStop() || isNoDataStop() ? 0 : tripTimes.getArrivalDelay(stopPosition);
  }

  public int getDepartureDelay() {
    return isCancelledStop() || isNoDataStop() ? 0 : tripTimes.getDepartureDelay(stopPosition);
  }

  public boolean isTimepoint() {
    return tripTimes.isTimepoint(stopPosition);
  }

  public boolean isRealtime() {
    return tripTimes.hasAnyUpdates() && !isNoDataStop();
  }

  public RealTimeTripState realtimeTripState() {
    return tripTimes.realtimeTripState();
  }

  public boolean isCancelledStop() {
    return (
      tripTimes.isCanceledStop(stopPosition) ||
      tripPattern.isBoardAndAlightAt(stopPosition, PickDrop.CANCELLED)
    );
  }

  public boolean isExtraCall() {
    return tripTimes.isExtraCall(stopPosition);
  }

  public boolean isNotExpectedArrival() {
    return tripTimes.isNotExpectedArrival(stopPosition);
  }

  public boolean isNotExpectedDeparture() {
    return tripTimes.isNotExpectedDeparture(stopPosition);
  }

  public boolean isPredictionInaccurate() {
    return tripTimes.isPredictionInaccurate(stopPosition);
  }

  /** Return {code true} if stop is cancelled, or trip is canceled/replaced */
  public boolean isCanceledEffectively() {
    return (
      isCancelledStop() ||
      tripTimes.isCanceledOrDeleted() ||
      tripTimes.getTrip().getNetexAlteration().isCanceledOrReplaced()
    );
  }

  public boolean isNoDataStop() {
    return tripTimes.isNoDataStop(stopPosition);
  }

  /// True if there is realtime information indicating that the trip has arrived at the stop.
  public boolean hasArrived() {
    return tripTimes.hasArrived(stopPosition);
  }

  /// True if there is realtime information indicating that the trip has departed from the stop.
  public boolean hasDeparted() {
    return tripTimes.hasDeparted(stopPosition);
  }

  public OccupancyStatus getOccupancyStatus() {
    return tripTimes.getOccupancyStatus(stopPosition);
  }

  public long getServiceDayMidnight() {
    return midnight;
  }

  public LocalDate getServiceDay() {
    return serviceDate;
  }

  public Trip getTrip() {
    return tripTimes.getTrip();
  }

  public I18NString getHeadsign() {
    return tripTimes.getHeadsign(stopPosition);
  }

  /** @return a list of via names visible at this stop, or an empty list if there are no vias. */
  public List<String> getHeadsignVias() {
    return tripTimes.getHeadsignVias(stopPosition);
  }

  public PickDrop getPickupType() {
    if (tripTimes.isDeleted()) {
      LOG.warn(
        "Returning pickup type for a deleted trip {} on pattern {} on date {}. This indicates a bug.",
        tripTimes.getTrip().getId(),
        tripPattern.getId(),
        serviceDate
      );

      return tripPattern.getBoardType(stopPosition);
    }

    return tripTimes.isCanceled() || tripTimes.isCanceledStop(stopPosition)
      ? PickDrop.CANCELLED
      : tripPattern.getBoardType(stopPosition);
  }

  public PickDrop getDropoffType() {
    if (tripTimes.isDeleted()) {
      LOG.warn(
        "Returning dropoff type for a deleted trip {} on pattern {} on date {}. This indicates a bug.",
        tripTimes.getTrip().getId(),
        tripPattern.getId(),
        serviceDate
      );

      return tripPattern.getAlightType(stopPosition);
    }

    return tripTimes.isCanceled() || tripTimes.isCanceledStop(stopPosition)
      ? PickDrop.CANCELLED
      : tripPattern.getAlightType(stopPosition);
  }

  /**
   * The pickup type at this call in the given scheduled pattern.
   * <p>
   * It is regrettable that you have to pass in the scheduled pattern, but the current transit model
   * requires this awkward workaround. We hope to refactor this in the future.
   *
   * @param scheduledTripPattern the pattern of the trip without real-time updates
   * @return null if this call is an extra call added by a real-time update, or if the real-time
   *         stops of the trip can't be matched to the scheduled stops, since it then has no
   *         scheduled pickup type
   */
  @Nullable
  public PickDrop getScheduledPickupType(TripPattern scheduledTripPattern) {
    var scheduledPos = scheduledStopPosition(scheduledTripPattern);
    return scheduledPos.isPresent()
      ? scheduledTripPattern.getBoardType(scheduledPos.getAsInt())
      : null;
  }

  /**
   * The drop off type at this call in the given scheduled pattern.
   * <p>
   * It is regrettable that you have to pass in the scheduled pattern, but the current transit model
   * requires this awkward workaround. We hope to refactor this in the future.
   *
   * @param scheduledTripPattern the pattern of the trip without real-time updates
   * @return null if this call is an extra call added by a real-time update, or if the real-time
   *         stops of the trip can't be matched to the scheduled stops, since it then has no
   *         scheduled drop off type
   */
  @Nullable
  public PickDrop getScheduledDropoffType(TripPattern scheduledTripPattern) {
    var scheduledPos = scheduledStopPosition(scheduledTripPattern);
    return scheduledPos.isPresent()
      ? scheduledTripPattern.getAlightType(scheduledPos.getAsInt())
      : null;
  }

  public StopTimeKey getStopTimeKey() {
    return StopTimeKey.of(tripTimes.getTrip().getId(), stopPosition).build();
  }

  public BookingInfo getPickupBookingInfo() {
    return tripTimes.getPickupBookingInfo(stopPosition);
  }

  public BookingInfo getDropOffBookingInfo() {
    return tripTimes.getDropOffBookingInfo(stopPosition);
  }

  public List<ReplacedByRelation> getArrivalReplacedBys() {
    return tripTimes.getArrivalReplacedByRelations(stopPosition);
  }

  public List<ReplacedByRelation> getDepartureReplacedBys() {
    return tripTimes.getDepartureReplacedByRelations(stopPosition);
  }

  @Override
  public boolean equals(Object o) {
    if (o == null || getClass() != o.getClass()) {
      return false;
    }
    TripTimeOnDate that = (TripTimeOnDate) o;
    return (
      stopPosition == that.stopPosition &&
      midnight == that.midnight &&
      Objects.equals(tripTimes, that.tripTimes) &&
      Objects.equals(tripPattern, that.tripPattern) &&
      Objects.equals(serviceDate, that.serviceDate)
    );
  }

  @Override
  public int hashCode() {
    return Objects.hash(tripTimes, stopPosition, tripPattern, serviceDate, midnight);
  }

  public TripPattern pattern() {
    return tripPattern;
  }

  /**
   * Returns the previous stop times in the trip. If it's the first stop in the trip, it returns an
   * empty list.
   */
  public List<TripTimeOnDate> previousTimes() {
    return previousTimes(stopPosition);
  }

  /**
   * Returns the previous {@code count} stop times in the trip. If it's the first stop in the trip,
   * it returns an empty list.
   */
  public List<TripTimeOnDate> previousTimes(int count) {
    count = Math.min(count, stopPosition);
    // IntStream.range is (inclusive, exclusive)
    return IntStream.range(stopPosition - count, stopPosition)
      .mapToObj(this::atStopPosition)
      .toList();
  }

  /**
   * Returns the next stop times in the trip. If it's the last stop in the trip it returns an empty
   * list.
   */
  public List<TripTimeOnDate> nextTimes() {
    return nextTimes(tripTimes.getNumStops() - stopPosition - 1);
  }

  /**
   * Returns the next {@code count} stop times in the trip. If it's the last stop in the trip it
   * returns an empty list.
   */
  public List<TripTimeOnDate> nextTimes(int count) {
    count = Math.min(count, tripTimes.getNumStops() - stopPosition - 1);
    // IntStream.range is (inclusive, exclusive)
    return IntStream.range(stopPosition + 1, stopPosition + count + 1)
      .mapToObj(this::atStopPosition)
      .toList();
  }

  /**
   * Returns the real-time arrival, if available.
   */
  public Optional<Instant> realtimeArrival() {
    return optionalInstant(getRealtimeArrival());
  }

  /**
   * Returns the real-time departure, if available.
   */
  public Optional<Instant> realtimeDeparture() {
    return optionalInstant(getRealtimeDeparture());
  }

  private TripTimeOnDate atStopPosition(int stopPosition) {
    IntUtils.requireInRange(stopPosition, 0, tripTimes.getNumStops() - 1, "stopPosition");
    return new TripTimeOnDate(
      tripTimes,
      stopPosition,
      tripPattern,
      serviceDate,
      Instant.ofEpochSecond(midnight)
    );
  }

  /**
   * If real time data is available for this stop (call) then it is returned or an empty Optional
   * otherwise.
   */
  private Optional<Instant> optionalInstant(int secondsSinceMidnight) {
    if (isCancelledStop() || isRealtime()) {
      return Optional.of(toInstant(secondsSinceMidnight));
    } else {
      return Optional.empty();
    }
  }

  private Instant toInstant(int secondsSinceMidnight) {
    return Instant.ofEpochSecond(midnight).plusSeconds(secondsSinceMidnight);
  }

  @Override
  public String toString() {
    return ToStringBuilder.of(TripTimeOnDate.class)
      .addObj("trip", tripTimes.getTrip())
      .addNum("stopPosition", stopPosition)
      .addServiceTime("arrival", getScheduledArrival())
      .addServiceTime("departure", getScheduledArrival())
      .addDate("serviceDate", serviceDate)
      .toString();
  }
}
