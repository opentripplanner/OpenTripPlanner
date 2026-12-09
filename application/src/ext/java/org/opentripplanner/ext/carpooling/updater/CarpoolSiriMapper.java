package org.opentripplanner.ext.carpooling.updater;

import static org.opentripplanner.ext.carpooling.model.CarpoolStop.DEFAULT_ONBOARD_COUNT;
import static org.opentripplanner.ext.carpooling.model.CarpoolTrip.DEFAULT_TOTAL_CAPACITY;

import java.math.BigInteger;
import java.time.Duration;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import net.opengis.gml.siri.LinearRingType;
import net.opengis.gml.siri.PolygonType;
import org.jspecify.annotations.Nullable;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.LinearRing;
import org.locationtech.jts.geom.Polygon;
import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.ext.carpooling.model.BookingUrlTemplate;
import org.opentripplanner.ext.carpooling.model.CarpoolStop;
import org.opentripplanner.ext.carpooling.model.CarpoolTrip;
import org.opentripplanner.ext.carpooling.model.CarpoolTripBuilder;
import org.opentripplanner.street.geometry.SphericalDistanceLibrary;
import org.opentripplanner.street.geometry.WgsCoordinate;
import org.opentripplanner.street.model.StreetConstants;
import org.opentripplanner.transit.model.organization.ContactInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import uk.org.siri.siri21.AimedFlexibleArea;
import uk.org.siri.siri21.CircularAreaStructure;
import uk.org.siri.siri21.EstimatedCall;
import uk.org.siri.siri21.EstimatedVehicleJourney;
import uk.org.siri.siri21.SimpleContactStructure;

/**
 * Maps SIRI EstimatedVehicleJourney messages to {@link CarpoolTrip} instances. Extracts stop
 * geometry, timing, capacity and occupancy from the SIRI data.
 */
public class CarpoolSiriMapper {

  private static final Logger LOG = LoggerFactory.getLogger(CarpoolSiriMapper.class);
  private static final GeometryFactory GEOMETRY_FACTORY = new GeometryFactory();

  private final String feedId;
  private final Duration maxTripDuration;

  /**
   * @param feedId the feed prefix used for every {@link FeedScopedId} this mapper produces. Owned
   *               by the enclosing updater instance and supplied from {@code router-config.json},
   *               so one OTP can run multiple carpool updaters side-by-side without trip-id
   *               collisions across feeds.
   */
  public CarpoolSiriMapper(String feedId, Duration maxTripDuration) {
    this.feedId = feedId;
    this.maxTripDuration = maxTripDuration;
  }

  /**
   * Returns the trip id for the given journey.
   */
  FeedScopedId tripId(EstimatedVehicleJourney journey) {
    return new FeedScopedId(feedId, journey.getEstimatedVehicleJourneyCode());
  }

  private static boolean isCancelled(EstimatedCall call) {
    return Boolean.TRUE.equals(call.isCancellation());
  }

  /**
   * Maps a SIRI {@link EstimatedVehicleJourney} to a {@link CarpoolTrip}. Calls flagged as
   * cancelled are filtered out before stops are built. Returns {@code null} when fewer than 2
   * non-cancelled calls remain.
   *
   * @throws IllegalArgumentException if the raw message is malformed (fewer than 2 calls before
   *                                  filtering, calls out of order, missing flexible areas, no
   *                                  departure time on the first call or no arrival time on the
   *                                  last call, end time not after start time, etc.) or if the trip
   *                                  span or its straight-line drive time exceeds the maximum trip
   *                                  duration
   */
  @Nullable
  public CarpoolTrip mapSiriToCarpoolTrip(EstimatedVehicleJourney journey) {
    var calls = journey.getEstimatedCalls().getEstimatedCalls();
    if (calls.size() < 2) {
      throw new IllegalArgumentException(
        "Carpool trips must have at least 2 stops (origin and destination)."
      );
    }

    var tripId = journey.getEstimatedVehicleJourneyCode();
    var activeCalls = calls
      .stream()
      .filter(c -> !isCancelled(c))
      .toList();
    if (activeCalls.size() < 2) {
      LOG.info(
        "Trip {}: fewer than 2 non-cancelled calls remain ({} of {}), treating as cancellation",
        tripId,
        activeCalls.size(),
        calls.size()
      );
      return null;
    }

    validateEstimatedCallOrder(activeCalls);

    List<CarpoolStop> stops = new ArrayList<>();

    for (int i = 0; i < activeCalls.size(); i++) {
      EstimatedCall call = activeCalls.get(i);
      boolean isFirst = i == 0;
      boolean isLast = i == activeCalls.size() - 1;

      var stop = buildCarpoolStopForPosition(call, tripId, i, isFirst, isLast);
      stops.add(stop);
    }

    // Extract start/end times from first/last stops
    var firstStop = stops.getFirst();
    var lastStop = stops.getLast();

    var startTime = firstStop.getScheduledDepartureTime();

    var endTime = lastStop.getScheduledArrivalTime();

    validateStartAndEnd(tripId, startTime, endTime);
    validateDuration(tripId, startTime, endTime, lastStop);
    validateDriveDuration(tripId, stops);

    int totalCapacity = extractTotalCapacity(tripId, activeCalls);

    var builder = new CarpoolTripBuilder(new FeedScopedId(feedId, tripId))
      .withStartTime(startTime)
      .withEndTime(endTime)
      .withProvider(journey.getOperatorRef().getValue())
      .withTotalCapacity(totalCapacity)
      .withStops(stops)
      .withRecordedAt(journey.getRecordedAtTime());

    var publicContact = journey.getPublicContact();
    if (publicContact != null) {
      var contactInformation = mapPublicContact(publicContact, tripId);
      if (contactInformation != null) {
        builder.withPublicContactInformation(contactInformation);
      }
    }

    return builder.build();
  }

  /**
   * Maps the journey's public contact, dropping a booking URL the passenger could not open.
   *
   * @return the contact information, or {@code null} if neither channel survives.
   */
  @Nullable
  private static ContactInfo mapPublicContact(SimpleContactStructure publicContact, String tripId) {
    var phoneNumber = publicContact.getPhoneNumber();
    var bookingUrl = usableBookingUrl(publicContact.getUrl(), tripId);

    if (phoneNumber == null && bookingUrl == null) {
      return null;
    }
    return ContactInfo.of().withPhoneNumber(phoneNumber).withBookingUrl(bookingUrl).build();
  }

  /**
   * Returns the booking URL template, or {@code null} when it would expand to a URL the passenger
   * cannot open.
   */
  @Nullable
  private static String usableBookingUrl(@Nullable String bookingUrl, String tripId) {
    if (bookingUrl == null) {
      return null;
    }
    if (!BookingUrlTemplate.isUsable(bookingUrl)) {
      LOG.info("Trip {}: dropping unusable public contact booking URL '{}'.", tripId, bookingUrl);
      return null;
    }
    return bookingUrl;
  }

  private static void validateStartAndEnd(
    String tripId,
    @Nullable ZonedDateTime startTime,
    @Nullable ZonedDateTime endTime
  ) {
    if (startTime == null) {
      throw new IllegalArgumentException(
        "Trip " + tripId + ": first call has neither expected nor aimed departure time."
      );
    }
    if (endTime == null) {
      throw new IllegalArgumentException(
        "Trip " + tripId + ": last call has neither expected nor aimed arrival time."
      );
    }
    if (!endTime.isAfter(startTime)) {
      throw new IllegalArgumentException(
        String.format(
          "Trip %s: end time (%s) is not after start time (%s).",
          tripId,
          endTime,
          startTime
        )
      );
    }
  }

  private void validateDuration(
    String tripId,
    ZonedDateTime startTime,
    ZonedDateTime endTime,
    CarpoolStop lastStop
  ) {
    // Reject over-long trips at ingestion. A malformed feed (e.g. a wrong date on one call) could
    // otherwise create an absurdly long trip whose access/egress routing expands street search
    // trees across the network and degrades every later request. When the destination has no
    // latest expected arrival, its scheduled arrival plus the default deviation budget is used —
    // the same default the destination stop itself receives when the feed omits a latest arrival.
    var latestArrival =
      lastStop.getLatestExpectedArrivalTime() != null
        ? lastStop.getLatestExpectedArrivalTime()
        : endTime.plus(CarpoolStop.DEFAULT_DEVIATION_BUDGET);
    var tripDuration = Duration.between(startTime, latestArrival);
    if (tripDuration.compareTo(maxTripDuration) > 0) {
      throw new IllegalArgumentException(
        String.format(
          "Trip %s: duration (%s) exceeds the maximum of %s (start %s, latest arrival %s).",
          tripId,
          tripDuration,
          maxTripDuration,
          startTime,
          latestArrival
        )
      );
    }
  }

  private void validateDriveDuration(String tripId, List<CarpoolStop> stops) {
    // The timetable bounds only the claimed schedule, which says nothing about how far apart the
    // waypoints are. Tree-expansion cost is driven by distance, so reject a trip whose waypoints
    // cannot be reached in order within the same bound even at the maximum modelled car speed:
    // such a trip is malformed and would expand street trees far beyond a real carpool trip.
    var minimumDriveDuration = minimumDriveDuration(stops);
    if (minimumDriveDuration.compareTo(maxTripDuration) > 0) {
      throw new IllegalArgumentException(
        String.format(
          "Trip %s: straight-line drive time (%s) exceeds the maximum of %s; its waypoints are too" +
            " far apart to be a real carpool trip whatever the schedule claims.",
          tripId,
          minimumDriveDuration,
          maxTripDuration
        )
      );
    }
  }

  /**
   * Lower bound on the time needed to drive the trip's waypoints in order, summing the straight-
   * line distance between consecutive stops at {@link StreetConstants#DEFAULT_MAX_CAR_SPEED}.
   */
  private static Duration minimumDriveDuration(List<CarpoolStop> stops) {
    double meters = 0;
    for (int i = 1; i < stops.size(); i++) {
      var from = stops.get(i - 1).getCoordinate();
      var to = stops.get(i).getCoordinate();
      meters += SphericalDistanceLibrary.fastDistance(from.asJtsCoordinate(), to.asJtsCoordinate());
    }
    return Duration.ofSeconds((long) (meters / StreetConstants.DEFAULT_MAX_CAR_SPEED));
  }

  /**
   * Build a CarpoolStop from an EstimatedCall with special handling for first/last positions.
   *
   * @param call      The SIRI EstimatedCall containing stop information
   * @param tripId    The trip ID for generating unique stop IDs
   * @param stopIndex The 0-based index of this stop in the call list
   * @param isFirst   true if this is the first stop (origin)
   * @param isLast    true if this is the last stop (destination)
   * @return A CarpoolStop representing the stop
   */
  private CarpoolStop buildCarpoolStopForPosition(
    EstimatedCall call,
    String tripId,
    int stopIndex,
    boolean isFirst,
    boolean isLast
  ) {
    var stopId = isFirst
      ? tripId + "_trip_origin"
      : isLast
        ? tripId + "_trip_destination"
        : tripId + "_stop_" + stopIndex;

    return toCarpoolStop(call, stopId, tripId, isFirst, isLast);
  }

  /**
   * Extracts the total capacity from the EstimatedCalls' ExpectedDepartureCapacities. Expects the
   * cancelled calls to have already been filtered out. Only the first element of each call's
   * capacities list is inspected; additional entries are ignored. Uses the value from the first
   * call that has it; a differing value in a later call is ignored. Returns
   * {@link CarpoolTrip#DEFAULT_TOTAL_CAPACITY} if no call has capacity data or if the value is
   * invalid.
   */
  private int extractTotalCapacity(String tripId, List<EstimatedCall> calls) {
    Integer firstCapacity = null;
    int firstCapacityIndex = -1;

    for (int i = 0; i < calls.size(); i++) {
      var capacities = calls.get(i).getExpectedDepartureCapacities();
      if (capacities == null || capacities.isEmpty()) {
        continue;
      }
      BigInteger value = capacities.getFirst().getTotalCapacity();
      if (value == null) {
        continue;
      }
      int intValue = value.intValue();
      if (firstCapacity == null) {
        firstCapacity = intValue;
        firstCapacityIndex = i;
      } else if (intValue != firstCapacity) {
        LOG.info(
          "Trip {}: totalCapacity differs between calls (call {} has {}, call {} has {})",
          tripId,
          firstCapacityIndex,
          firstCapacity,
          i,
          intValue
        );
      }
    }

    if (firstCapacity == null) {
      return DEFAULT_TOTAL_CAPACITY;
    }
    if (firstCapacity <= 0) {
      LOG.info(
        "Trip {}: invalid totalCapacity {} at call {}, using default {}",
        tripId,
        firstCapacity,
        firstCapacityIndex,
        DEFAULT_TOTAL_CAPACITY
      );
      return DEFAULT_TOTAL_CAPACITY;
    }
    return firstCapacity;
  }

  /**
   * Extracts the onboard count from the EstimatedCall's ExpectedDepartureOccupancies. Only the
   * first element of the occupancies list is inspected; additional entries are ignored. Returns
   * {@link CarpoolStop#DEFAULT_ONBOARD_COUNT} if not present or if the value is invalid.
   */
  private int extractOnboardCount(String tripId, EstimatedCall call) {
    var occupancies = call.getExpectedDepartureOccupancies();
    if (occupancies != null && !occupancies.isEmpty()) {
      BigInteger onboardCount = occupancies.getFirst().getOnboardCount();
      if (onboardCount != null) {
        int value = onboardCount.intValue();
        if (value <= 0) {
          LOG.info(
            "Trip {}: invalid onboardCount {}, using default {}",
            tripId,
            value,
            DEFAULT_ONBOARD_COUNT
          );
          return DEFAULT_ONBOARD_COUNT;
        }
        return value;
      }
    }
    return DEFAULT_ONBOARD_COUNT;
  }

  /**
   * Extracts the deviation budget from the EstimatedCall by computing the difference between
   * {@code latestExpectedArrivalTime} and the arrival time ({@code expectedArrivalTime} if present,
   * otherwise {@code aimedArrivalTime}).
   * <p>
   * The result is the <em>remaining</em> slack at this stop, not an initial contract:
   * {@code expectedArrivalTime} already reflects detours committed by prior passenger insertions,
   * and {@code latestExpectedArrivalTime} is the unchanged commitment to the passenger at this
   * stop. Each time this mapper runs against a fresh SIRI snapshot, the extracted value therefore
   * shrinks in step with the consumed slack.
   * <p>
   * Fallbacks:
   * <ul>
   *   <li>Returns {@link CarpoolStop#DEFAULT_DEVIATION_BUDGET} if either timestamp is missing. This
   *       is intentionally permissive — the absence of a commitment should not block insertions.</li>
   *   <li>Returns {@link Duration#ZERO} if {@code latestExpectedArrivalTime} is before the arrival
   *       time — the schedule has slipped past the commitment, so no further deviation is
   *       acceptable.</li>
   * </ul>
   */
  private Duration extractDeviationBudget(EstimatedCall call) {
    var latestExpected = call.getLatestExpectedArrivalTime();
    var arrivalTime =
      call.getExpectedArrivalTime() != null
        ? call.getExpectedArrivalTime()
        : call.getAimedArrivalTime();

    if (latestExpected == null || arrivalTime == null) {
      return CarpoolStop.DEFAULT_DEVIATION_BUDGET;
    }

    Duration budget = Duration.between(arrivalTime, latestExpected);
    if (budget.isNegative()) {
      LOG.info(
        "latestExpectedArrivalTime ({}) is before arrivalTime ({}), using zero deviation budget",
        latestExpected,
        arrivalTime
      );
      return Duration.ZERO;
    }
    return budget;
  }

  /**
   * Validates that the EstimatedCalls are properly ordered in time. Ensures intermediate stops
   * occur between the first (boarding) and last (alighting) calls.
   */
  private void validateEstimatedCallOrder(List<EstimatedCall> calls) {
    ZonedDateTime firstTime = calls.getFirst().getAimedDepartureTime();
    ZonedDateTime lastTime = calls.getLast().getAimedArrivalTime();

    if (firstTime == null || lastTime == null) {
      LOG.info("Cannot validate call order - missing timing information in first or last call");
      return;
    }

    if (firstTime.isAfter(lastTime)) {
      throw new IllegalArgumentException(
        String.format(
          "Invalid call order: first call time (%s) is after last call time (%s)",
          firstTime,
          lastTime
        )
      );
    }

    // Validate intermediate calls are between first and last
    for (int i = 1; i < calls.size() - 1; i++) {
      EstimatedCall intermediateCall = calls.get(i);
      ZonedDateTime intermediateTime =
        intermediateCall.getAimedDepartureTime() != null
          ? intermediateCall.getAimedDepartureTime()
          : intermediateCall.getAimedArrivalTime();

      if (intermediateTime == null) {
        LOG.info("Intermediate call at index {} has no timing information", i);
        continue;
      }

      if (intermediateTime.isBefore(firstTime) || intermediateTime.isAfter(lastTime)) {
        throw new IllegalArgumentException(
          String.format(
            "Invalid call order: intermediate call at index %d (time: %s) is not between first (%s) and last (%s) calls",
            i,
            intermediateTime,
            firstTime,
            lastTime
          )
        );
      }
    }
  }

  /**
   * Builds a {@link CarpoolStop} from a SIRI call. The origin (when {@code isFirst} is true) always
   * gets {@link Duration#ZERO} as its deviation budget — the trip cannot start later than scheduled
   * — regardless of any value extracted from the call.
   */
  private CarpoolStop toCarpoolStop(
    EstimatedCall call,
    String id,
    String tripId,
    boolean isFirst,
    boolean isLast
  ) {
    var flexibleArea = toFlexibleArea(call);
    var circleLocation = flexibleArea.getCircularArea();
    var legacyGeometry = flexibleArea.getPolygon();
    var centroid =
      circleLocation == null
        ? toWgsCoordinate(toPolygon(legacyGeometry))
        : toWgsCoordinate(circleLocation);

    return CarpoolStop.of(new FeedScopedId(feedId, id))
      .withCoordinate(centroid)
      .withAimedDepartureTime(isLast ? null : call.getAimedDepartureTime())
      .withExpectedDepartureTime(isLast ? null : call.getExpectedDepartureTime())
      .withAimedArrivalTime(isFirst ? null : call.getAimedArrivalTime())
      .withExpectedArrivalTime(isFirst ? null : call.getExpectedArrivalTime())
      .withLatestExpectedArrivalTime(isFirst ? null : call.getLatestExpectedArrivalTime())
      .withOnboardCount(extractOnboardCount(tripId, call))
      .withDeviationBudget(isFirst ? Duration.ZERO : extractDeviationBudget(call))
      .build();
  }

  private AimedFlexibleArea toFlexibleArea(EstimatedCall et) {
    var stopAssignments = et.getDepartureStopAssignments();
    if (stopAssignments == null || stopAssignments.isEmpty()) {
      stopAssignments = et.getArrivalStopAssignments();
    }

    if (stopAssignments == null || stopAssignments.size() != 1) {
      throw new IllegalArgumentException("Expected exactly one stop assignment for call: " + et);
    }
    var flexibleArea = stopAssignments.getFirst().getExpectedFlexibleArea();

    if (
      flexibleArea == null ||
      (flexibleArea.getPolygon() == null && flexibleArea.getCircularArea() == null)
    ) {
      throw new IllegalArgumentException("Missing flexible area for stop");
    }

    return flexibleArea;
  }

  private Polygon toPolygon(PolygonType gmlPolygon) {
    var abstractRing = gmlPolygon.getExterior().getAbstractRing().getValue();

    if (!(abstractRing instanceof LinearRingType linearRing)) {
      throw new IllegalArgumentException("Expected LinearRingType for polygon exterior");
    }

    List<Double> values = linearRing.getPosList().getValues();

    // Convert to JTS coordinates (lon lat pairs)
    Coordinate[] coords = new Coordinate[values.size() / 2];
    for (int i = 0; i < values.size(); i += 2) {
      coords[i / 2] = new Coordinate(values.get(i), values.get(i + 1));
    }

    LinearRing shell = GEOMETRY_FACTORY.createLinearRing(coords);
    return GEOMETRY_FACTORY.createPolygon(shell);
  }

  private WgsCoordinate toWgsCoordinate(CircularAreaStructure circle) {
    double lat = circle.getLatitude().doubleValue();
    double lon = circle.getLongitude().doubleValue();

    return new WgsCoordinate(lat, lon);
  }

  private WgsCoordinate toWgsCoordinate(Polygon geometry) {
    var centroid = geometry.getCentroid();

    double lon = centroid.getX();
    double lat = centroid.getY();

    return new WgsCoordinate(lat, lon);
  }
}
