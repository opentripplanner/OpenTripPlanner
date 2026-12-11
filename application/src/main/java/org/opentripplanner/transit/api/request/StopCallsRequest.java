package org.opentripplanner.transit.api.request;

import java.time.Instant;
import java.util.Collection;
import java.util.Objects;
import java.util.Set;
import org.opentripplanner.transit.model.site.StopLocation;
import org.opentripplanner.transit.service.ArrivalDeparture;
import org.opentripplanner.utils.lang.IntUtils;

/**
 * A request for the calls at a set of stops within a time window, as shown on a departure or
 * arrival board. The calls of all stops are merged into one list, sorted by the time of the call
 * and limited to {@link #numberOfCalls()}.
 * <p>
 * The time of a call is its real-time time, falling back to the scheduled time when there is no
 * real-time data. It is the departure time, or the arrival time for calls where only alighting is
 * possible and for all calls when only {@link ArrivalDeparture#ARRIVALS} are requested.
 */
public class StopCallsRequest {

  private final Set<StopLocation> stopLocations;
  private final Instant startTime;
  private final Instant endTime;
  private final ArrivalDeparture arrivalDeparture;
  private final int numberOfCalls;
  private final CancellationPolicy cancellationPolicy;

  StopCallsRequest(
    Collection<StopLocation> stopLocations,
    Instant startTime,
    Instant endTime,
    ArrivalDeparture arrivalDeparture,
    int numberOfCalls,
    CancellationPolicy cancellationPolicy
  ) {
    this.stopLocations = Set.copyOf(stopLocations);
    this.startTime = Objects.requireNonNull(startTime);
    this.endTime = Objects.requireNonNull(endTime);
    this.arrivalDeparture = Objects.requireNonNull(arrivalDeparture);
    this.numberOfCalls = IntUtils.requireNotNegative(numberOfCalls, "numberOfCalls");
    this.cancellationPolicy = Objects.requireNonNull(cancellationPolicy);

    if (endTime.isBefore(startTime)) {
      throw new IllegalArgumentException(
        "The end time must not be before the start time: %s < %s".formatted(endTime, startTime)
      );
    }
  }

  /**
   * @param startTime the inclusive start of the time window
   * @param endTime   the exclusive end of the time window
   */
  public static StopCallsRequestBuilder of(
    Collection<StopLocation> stopLocations,
    Instant startTime,
    Instant endTime
  ) {
    return new StopCallsRequestBuilder(stopLocations, startTime, endTime);
  }

  /** The stops to find the calls for. For a station, these are its child stops. */
  public Set<StopLocation> stopLocations() {
    return stopLocations;
  }

  /** The inclusive start of the time window. */
  public Instant startTime() {
    return startTime;
  }

  /** The exclusive end of the time window. */
  public Instant endTime() {
    return endTime;
  }

  /**
   * Whether calls where boarding is possible, calls where alighting is possible, or both are
   * returned. Boarding is never possible at the last call of a trip, and alighting never at the
   * first, regardless of the pick-up and drop-off types in the data.
   */
  public ArrivalDeparture arrivalDeparture() {
    return arrivalDeparture;
  }

  /** The maximum number of calls returned, counted after merging and sorting. */
  public int numberOfCalls() {
    return numberOfCalls;
  }

  public CancellationPolicy cancellationPolicy() {
    return cancellationPolicy;
  }
}
