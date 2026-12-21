package org.opentripplanner.ext.carpooling.routing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.opentripplanner.ext.carpooling.CarpoolStreetPathBuilder.createSegment;
import static org.opentripplanner.ext.carpooling.CarpoolStreetPathBuilder.createSegments;
import static org.opentripplanner.ext.carpooling.CarpoolTestCoordinates.OSLO_CENTER;
import static org.opentripplanner.ext.carpooling.CarpoolTestCoordinates.OSLO_NORTH;
import static org.opentripplanner.ext.carpooling.CarpoolTripTestData.createSimpleTrip;

import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.opentripplanner.ext.carpooling.street.RoutedSegment;

class InsertionCandidateTest {

  private static final Duration STOP_DURATION = Duration.ofMinutes(2);
  private static final RoutedSegment PASSENGER_RIDE = createSegment(Duration.ofMinutes(10));

  @Test
  void getSegmentsBeforePickup_returnsCorrectRange() {
    var trip = createSimpleTrip(OSLO_CENTER, OSLO_NORTH);
    var segments = createSegments(5);

    var candidate = new InsertionCandidate(
      trip,
      2,
      4,
      segments,
      PASSENGER_RIDE,
      STOP_DURATION,
      null,
      null,
      null
    );

    var segmentsBeforePickup = candidate.getSegmentsBeforePickup();
    assertEquals(2, segmentsBeforePickup.size());
    assertEquals(segments.subList(0, 2), segmentsBeforePickup);
  }

  /**
   * Pickup at position 0 would mean boarding at the driver's origin, which the evaluator never
   * produces (a pickup goes into a leg, after its start). The constructor enforces this because
   * {@link InsertionCandidate#getPassengerRideDuration} unconditionally adds the boarding dwell,
   * which only makes sense when the passenger boards mid-trip.
   */
  @Test
  void constructor_pickupAtOrigin_throws() {
    var trip = createSimpleTrip(OSLO_CENTER, OSLO_NORTH);
    var segments = createSegments(3);

    assertThrows(IllegalArgumentException.class, () ->
      new InsertionCandidate(trip, 0, 2, segments, PASSENGER_RIDE, STOP_DURATION, null, null, null)
    );
  }

  /** Dropoff must be strictly after pickup; equal positions would yield an empty shared ride. */
  @Test
  void constructor_dropoffNotAfterPickup_throws() {
    var trip = createSimpleTrip(OSLO_CENTER, OSLO_NORTH);
    var segments = createSegments(3);

    assertThrows(IllegalArgumentException.class, () ->
      new InsertionCandidate(trip, 2, 2, segments, PASSENGER_RIDE, STOP_DURATION, null, null, null)
    );
  }

  @Test
  void getSegmentsWithNewPassenger_returnsCorrectRange() {
    var trip = createSimpleTrip(OSLO_CENTER, OSLO_NORTH);
    var segments = createSegments(5);

    var candidate = new InsertionCandidate(
      trip,
      1,
      3,
      segments,
      PASSENGER_RIDE,
      STOP_DURATION,
      null,
      null,
      null
    );

    var segmentsWithNewPassenger = candidate.getSegmentsWithNewPassenger();
    assertEquals(2, segmentsWithNewPassenger.size());
    assertEquals(segments.subList(1, 3), segmentsWithNewPassenger);
  }

  @Test
  void getSegmentsWithNewPassenger_adjacentPositions_returnsSingleSegment() {
    var trip = createSimpleTrip(OSLO_CENTER, OSLO_NORTH);
    var segments = createSegments(3);

    var candidate = new InsertionCandidate(
      trip,
      1,
      2,
      segments,
      PASSENGER_RIDE,
      STOP_DURATION,
      null,
      null,
      null
    );

    var segmentsWithNewPassenger = candidate.getSegmentsWithNewPassenger();
    assertEquals(1, segmentsWithNewPassenger.size());
  }

  /**
   * The driver stops for another passenger between the pickup and the dropoff: the distance includes
   * that detour, but the geometry is only the passenger's own ride.
   */
  @Test
  void passengerRideGeometryExcludesTheDetourInTheDrivenDistance() {
    var beforePickup = createSegment(Duration.ofMinutes(5));
    var toOtherStop = createSegment(Duration.ofMinutes(8));
    var fromOtherStop = createSegment(Duration.ofMinutes(9));
    var afterDropoff = createSegment(Duration.ofMinutes(7));

    var candidate = new InsertionCandidate(
      createSimpleTrip(OSLO_CENTER, OSLO_NORTH),
      1,
      3,
      List.of(beforePickup, toOtherStop, fromOtherStop, afterDropoff),
      PASSENGER_RIDE,
      STOP_DURATION,
      null,
      null,
      null
    );

    var ride = PASSENGER_RIDE.path();
    assertEquals(ride.geometry(), candidate.passengerRideGeometry());
    assertEquals(ride.fromVertex(), candidate.pickupVertex());
    assertEquals(ride.toVertex(), candidate.dropoffVertex());
    assertEquals(
      toOtherStop.path().traversalDistance() + fromOtherStop.path().traversalDistance(),
      candidate.drivenDistanceMeters(),
      1e-6
    );
  }

  @Test
  void toString_includesKeyInformation() {
    var trip = createSimpleTrip(OSLO_CENTER, OSLO_NORTH);
    var segments = createSegments(3);

    var candidate = new InsertionCandidate(
      trip,
      1,
      2,
      segments,
      PASSENGER_RIDE,
      STOP_DURATION,
      null,
      null,
      null
    );

    var str = candidate.toString();
    assertTrue(str.contains("pickup@1"));
    assertTrue(str.contains("dropoff@2"));
    assertTrue(str.contains("segments=3"));
  }

  /**
   * Single pickup segment → durationUntilPickup = segment duration (boarding excluded). Single
   * shared segment → passengerRideDuration = boarding time + segment duration.
   */
  @Test
  void durations_onePickupSegment_singleSharedSegment() {
    var stopDuration = Duration.ofMinutes(3);
    var segmentBeforePickup = createSegment(Duration.ofMinutes(8));
    var segmentWithNewPassenger = createSegment(Duration.ofMinutes(15));

    var pickupDuration = segmentBeforePickup.duration();
    var durationWithNewPassenger = segmentWithNewPassenger.duration();

    var trip = createSimpleTrip(OSLO_CENTER, OSLO_NORTH);
    var candidate = new InsertionCandidate(
      trip,
      1,
      2,
      List.of(segmentBeforePickup, segmentWithNewPassenger),
      PASSENGER_RIDE,
      stopDuration,
      null,
      null,
      null
    );

    assertEquals(pickupDuration, candidate.getDurationUntilPickupArrival());
    assertEquals(stopDuration.plus(durationWithNewPassenger), candidate.getPassengerRideDuration());
  }

  /**
   * Two pickup segments → travel + 1 intermediate stop, no boarding dwell. Two shared segments →
   * boarding dwell + travel + 1 intermediate stop.
   */
  @Test
  void durations_multiplePickupAndSharedSegments() {
    var stopDuration = Duration.ofMinutes(2);
    var pickup0 = createSegment(Duration.ofMinutes(5));
    var pickup1 = createSegment(Duration.ofMinutes(7));
    var shared0 = createSegment(Duration.ofMinutes(10));
    var shared1 = createSegment(Duration.ofMinutes(12));

    var pickup0Duration = pickup0.duration();
    var pickup1Duration = pickup1.duration();
    var shared0Duration = shared0.duration();
    var shared1Duration = shared1.duration();

    var trip = createSimpleTrip(OSLO_CENTER, OSLO_NORTH);
    var candidate = new InsertionCandidate(
      trip,
      2,
      4,
      List.of(pickup0, pickup1, shared0, shared1),
      PASSENGER_RIDE,
      stopDuration,
      null,
      null,
      null
    );

    // 2 pickup segments: travel + 1 intermediate stop (boarding now belongs to the ride)
    var expectedPickup = pickup0Duration.plus(stopDuration).plus(pickup1Duration);
    assertEquals(expectedPickup, candidate.getDurationUntilPickupArrival());

    // 2 shared segments: boarding dwell + travel + 1 intermediate stop delay
    var expectedRide = stopDuration.plus(shared0Duration).plus(stopDuration).plus(shared1Duration);
    assertEquals(expectedRide, candidate.getPassengerRideDuration());
  }

  /**
   * Larger stop duration scales the durations proportionally.
   */
  @Test
  void durations_scaleWithStopDuration() {
    var pickup = createSegment(Duration.ofMinutes(5));
    var shared0 = createSegment(Duration.ofMinutes(10));
    var shared1 = createSegment(Duration.ofMinutes(10));

    var trip = createSimpleTrip(OSLO_CENTER, OSLO_NORTH);

    var candidateSmall = new InsertionCandidate(
      trip,
      1,
      3,
      List.of(pickup, shared0, shared1),
      PASSENGER_RIDE,
      Duration.ofMinutes(1),
      null,
      null,
      null
    );
    var candidateLarge = new InsertionCandidate(
      trip,
      1,
      3,
      List.of(pickup, shared0, shared1),
      PASSENGER_RIDE,
      Duration.ofMinutes(5),
      null,
      null,
      null
    );

    // Boarding dwell + 1 intermediate stop between the 2 shared segments scales: 2x stopDuration
    // difference.
    var difference = candidateLarge
      .getPassengerRideDuration()
      .minus(candidateSmall.getPassengerRideDuration());
    assertEquals(Duration.ofMinutes(8), difference);
  }

  @Test
  void getPassengerRideWeight_isRideSecondsTimesReluctancePlusBoardCost() {
    var trip = createSimpleTrip(OSLO_CENTER, OSLO_NORTH);
    var candidate = new InsertionCandidate(
      trip,
      1,
      2,
      List.of(createSegment(Duration.ofMinutes(5)), createSegment(Duration.ofMinutes(10))),
      PASSENGER_RIDE,
      STOP_DURATION,
      null,
      null,
      null
    );

    // 10 min shared ride + 2 min boarding dwell
    assertEquals(720 * 4.0 + 2400.0, candidate.getPassengerRideWeight(4.0, 2400));
  }
}
