package org.opentripplanner.apis.gtfs.service;

import static com.google.common.truth.Truth.assertThat;
import static com.google.transit.realtime.GtfsRealtime.TripDescriptor.ScheduleRelationship.CANCELED;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.opentripplanner.core.model.id.FeedScopedIdForTestFactory.id;
import static org.opentripplanner.updater.spi.UpdateResultAssertions.assertSuccess;
import static org.opentripplanner.updater.trip.UpdateIncrementality.FULL_DATASET;

import com.google.transit.realtime.GtfsRealtime;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.opentripplanner.core.model.deduplicator.DeduplicatorService;
import org.opentripplanner.core.model.time.LocalDateRange;
import org.opentripplanner.core.model.time.TimePeriod;
import org.opentripplanner.model.PickDrop;
import org.opentripplanner.model.TripTimeOnDate;
import org.opentripplanner.model.plan.leg.ScheduledTransitLegBuilder;
import org.opentripplanner.model.plan.leg.StreetLeg;
import org.opentripplanner.service.shape.model.TripShapeFactory;
import org.opentripplanner.street.search.TraverseMode;
import org.opentripplanner.transit.model.TransitTestEnvironment;
import org.opentripplanner.transit.model.TransitTestEnvironmentBuilder;
import org.opentripplanner.transit.model.TripInput;
import org.opentripplanner.transit.model.site.RegularStop;
import org.opentripplanner.transit.service.ArrivalDeparture;
import org.opentripplanner.updater.trip.gtfs.GtfsRtTestHelper;
import org.opentripplanner.updater.trip.gtfs.TripUpdateBuilder;

/**
 * This test uses the real-time test environment to establish the condition under test. This pulls
 * in a bunch of dependencies, namely on GTFS-RT classes, that go a bit beyond the scope of this
 * test, however, the other option is to write to the timetable snapshot/repository directly. In a
 * dev meeting this was considered "white box testing" and worse than pulling these dependencies.
 * <p>
 * The core problem is that OTP doesn't have a clear internal API for applying real-time updates.
 */
class ApiTransitServiceTest {

  private static final LocalDate SERVICE_DATE = LocalDate.of(2024, 5, 8);
  private static final ZoneId TIME_ZONE = ZoneId.of("Europe/Paris");
  private static final ZonedDateTime ANY_TIME = ZonedDateTime.parse("2022-01-01T12:00:00+00:00");
  private static final String TRIP_1_ID = "TestTrip1";
  private static final String TRIP_2_ID = "TestTrip2";

  private final TransitTestEnvironmentBuilder envBuilder = TransitTestEnvironment.of(SERVICE_DATE);
  private final RegularStop STOP_A = envBuilder.stop("A", b -> b.withCoordinate(60.0, 10.0));
  private final RegularStop STOP_B = envBuilder.stop("B", b -> b.withCoordinate(60.0, 10.01));
  private final RegularStop STOP_C = envBuilder.stop("C", b -> b.withCoordinate(60.0, 10.02));

  private static final List<LocalDateRange> SERVICE_DATE_RANGES = List.of(
    LocalDateRange.ofExclusiveEnd(SERVICE_DATE, SERVICE_DATE.plusDays(1))
  );

  private final TripInput TRIP1_INPUT = TripInput.of(TRIP_1_ID)
    .addStop(STOP_A, "12:00:00", "12:00:00")
    .addStop(STOP_B, "12:30:00", "12:30:00")
    .addStop(STOP_C, "13:00:00", "13:00:00");

  private final TripInput TRIP2_INPUT = TripInput.of(TRIP_2_ID)
    .addStop(STOP_A, "12:10:00", "12:10:00")
    .addStop(STOP_B, "12:40:00", "12:40:00")
    .addStop(STOP_C, "13:10:00", "13:10:00");

  public final Instant T11_59 = SERVICE_DATE.atTime(LocalTime.NOON.minusMinutes(1))
    .atZone(TIME_ZONE)
    .toInstant();

  @Test
  void justScheduledTrips() {
    var env = envBuilder.addTrip(TRIP1_INPUT).addTrip(TRIP2_INPUT).build();
    var service = new ApiTransitService(env.transitService());

    var pattern = env.tripData(TRIP_1_ID).tripPattern();
    var calls = service.getTripTimeOnDatesForPatternAtStopIncludingTripsWithSkippedStops(
      STOP_A,
      pattern,
      T11_59,
      Duration.ofHours(2),
      Integer.MAX_VALUE,
      ArrivalDeparture.BOTH
    );

    var tripIds = calls
      .stream()
      .map(t -> t.getTrip().getId().getId())
      .toList();
    assertEquals(List.of(TRIP_1_ID, TRIP_2_ID), tripIds);
  }

  /**
   * Tests that you get a single {@link TripTimeOnDate} for a stop in a pattern even if several
   * trips in the pattern have the same stop skipped.
   *
   * @link https://github.com/opentripplanner/OpenTripPlanner/issues/6654
   */
  @Test
  void skipStopInMultipleTripsInPattern() {
    var env = envBuilder.addTrip(TRIP1_INPUT).addTrip(TRIP2_INPUT).build();
    var rt = GtfsRtTestHelper.of(env);

    var res = rt.applyTripUpdates(
      List.of(
        skipSecondStop(rt.tripUpdateScheduled(TRIP_1_ID)),
        skipSecondStop(rt.tripUpdateScheduled(TRIP_2_ID))
      ),
      FULL_DATASET
    );
    assertSuccess(res);
    var transitService = env.transitService();
    var service = new ApiTransitService(transitService);

    var trip = transitService.getTrip(id(TRIP_1_ID));
    var scheduledPattern = env.transitService().findPattern(trip);
    var calls = service.getTripTimeOnDatesForPatternAtStopIncludingTripsWithSkippedStops(
      STOP_A,
      scheduledPattern,
      T11_59,
      Duration.ofHours(2),
      Integer.MAX_VALUE,
      ArrivalDeparture.BOTH
    );

    var tripIds = calls
      .stream()
      .map(t -> t.getTrip().getId().getId())
      .toList();
    assertEquals(List.of(TRIP_1_ID, TRIP_2_ID), tripIds);
  }

  @Test
  void transitLegCalls() {
    var env = envBuilder.addTrip(TRIP1_INPUT).build();
    var service = new ApiTransitService(env.transitService());

    var tripData = env.tripData(TRIP_1_ID);
    var tripTimes = tripData.tripTimes();
    var pattern = tripData.tripPattern();
    var patternGeometry = TripShapeFactory.straightLines(
      pattern.getStopPattern(),
      DeduplicatorService.NOOP
    );

    var leg = new ScheduledTransitLegBuilder()
      .withTripPattern(pattern)
      .withTripShape(patternGeometry)
      .withTripTimes(tripTimes)
      .withStartTime(ANY_TIME)
      .withEndTime(ANY_TIME)
      .withServiceDate(SERVICE_DATE)
      .withZoneId(env.timeZone())
      .withBoardStopIndexInPattern(0)
      .withAlightStopIndexInPattern(2)
      .build();
    var calls = service.findStopCalls(leg);
    assertEquals(
      "[" +
        "TripTimeOnDate{trip: Trip{F:TestTrip1 TestTrip1}, stopPosition: 0, arrival: 12:00, departure: 12:00, serviceDate: 2024-05-08}, " +
        "TripTimeOnDate{trip: Trip{F:TestTrip1 TestTrip1}, stopPosition: 1, arrival: 12:30, departure: 12:30, serviceDate: 2024-05-08}, " +
        "TripTimeOnDate{trip: Trip{F:TestTrip1 TestTrip1}, stopPosition: 2, arrival: 13:00, departure: 13:00, serviceDate: 2024-05-08}" +
        "]",
      calls.toString()
    );
  }

  @Test
  void streetLegCalls() {
    var env = envBuilder.addTrip(TRIP1_INPUT).build();
    var service = new ApiTransitService(env.transitService());

    var leg = StreetLeg.of()
      .withMode(TraverseMode.WALK)
      .withStartTime(ANY_TIME)
      .withEndTime(ANY_TIME)
      .withDistanceMeters(1000)
      .build();
    var calls = service.findStopCalls(leg);
    assertThat(calls).isEmpty();
  }

  @Test
  void canceledStopCalls() {
    var env = envBuilder.addTrip(TRIP1_INPUT).build();
    var rt = GtfsRtTestHelper.of(env);

    assertThat(
      new ApiTransitService(env.transitService()).findCanceledStopCalls(
        STOP_B,
        SERVICE_DATE_RANGES,
        null,
        ArrivalDeparture.BOTH
      )
    ).isEmpty();

    var update = rt.tripUpdate(TRIP_1_ID, CANCELED).build();
    assertSuccess(rt.applyTripUpdate(update));

    var service = new ApiTransitService(env.transitService());
    var calls = service.findCanceledStopCalls(
      STOP_B,
      SERVICE_DATE_RANGES,
      null,
      ArrivalDeparture.BOTH
    );
    assertThat(calls).hasSize(1);
    var call = calls.getFirst();
    assertEquals(TRIP_1_ID, call.stopCall().getTrip().getId().getId());
    assertEquals(STOP_B, call.stopCall().getStop());
    assertEquals(SERVICE_DATE, call.stopCall().getServiceDay());
    assertEquals(TRIP_1_ID, call.tripOnServiceDate().getTrip().getId().getId());
    assertEquals(SERVICE_DATE, call.tripOnServiceDate().getServiceDate());
  }

  @Test
  void skippedStopVisitsAreIncluded() {
    var env = envBuilder.addTrip(TRIP1_INPUT).build();
    var rt = GtfsRtTestHelper.of(env);

    // Skip the visit at STOP_B (stop position 1) while the rest of the trip still runs
    var update = skipSecondStop(rt.tripUpdateScheduled(TRIP_1_ID));
    assertSuccess(rt.applyTripUpdates(List.of(update), FULL_DATASET));

    var service = new ApiTransitService(env.transitService());

    // The skipped visit at STOP_B is returned
    var skippedCalls = service.findCanceledStopCalls(
      STOP_B,
      SERVICE_DATE_RANGES,
      null,
      ArrivalDeparture.BOTH
    );
    assertThat(skippedCalls).hasSize(1);
    var call = skippedCalls.getFirst();
    assertEquals(TRIP_1_ID, call.stopCall().getTrip().getId().getId());
    assertTrue(call.stopCall().isCancelledStop());

    // Stops that are not skipped and whose trip is not canceled are not returned
    assertThat(
      service.findCanceledStopCalls(STOP_A, SERVICE_DATE_RANGES, null, ArrivalDeparture.BOTH)
    ).isEmpty();
  }

  @Test
  void canceledStopCallsFilteredByServiceDate() {
    var env = envBuilder.addTrip(TRIP1_INPUT).build();
    var rt = GtfsRtTestHelper.of(env);

    var update = rt.tripUpdate(TRIP_1_ID, CANCELED).build();
    assertSuccess(rt.applyTripUpdate(update));

    var service = new ApiTransitService(env.transitService());

    // Range that does not include the service date returns nothing
    var outsideRange = List.of(
      LocalDateRange.ofExclusiveEnd(SERVICE_DATE.plusDays(1), SERVICE_DATE.plusDays(2))
    );
    assertThat(
      service.findCanceledStopCalls(STOP_B, outsideRange, null, ArrivalDeparture.BOTH)
    ).isEmpty();

    // Range that includes the service date returns the canceled call
    var insideRange = List.of(
      LocalDateRange.ofExclusiveEnd(SERVICE_DATE, SERVICE_DATE.plusDays(1))
    );
    assertThat(
      service.findCanceledStopCalls(STOP_B, insideRange, null, ArrivalDeparture.BOTH)
    ).hasSize(1);
  }

  @Test
  void canceledStopCallsOmitNonPickups() {
    // TRIP_3 stops at STOP_C for drop-off only (no boarding/pickup allowed).
    var tripInput = TripInput.of("TestTrip3")
      .addStop(STOP_A, "12:00:00", "12:00:00", PickDrop.SCHEDULED, PickDrop.SCHEDULED)
      .addStop(STOP_C, "12:30:00", "12:30:00", PickDrop.NONE, PickDrop.SCHEDULED);
    var env = envBuilder.addTrip(tripInput).build();
    var rt = GtfsRtTestHelper.of(env);

    var update = rt.tripUpdate("TestTrip3", CANCELED).build();
    assertSuccess(rt.applyTripUpdate(update));

    var service = new ApiTransitService(env.transitService());

    // The drop-off-only visit at STOP_C is returned with BOTH but omitted when only departures
    // (pickups) are requested.
    assertThat(
      service.findCanceledStopCalls(STOP_C, SERVICE_DATE_RANGES, null, ArrivalDeparture.BOTH)
    ).hasSize(1);
    assertThat(
      service.findCanceledStopCalls(STOP_C, SERVICE_DATE_RANGES, null, ArrivalDeparture.DEPARTURES)
    ).isEmpty();
  }

  @Test
  void canceledStopCallsFilteredByCallTime() {
    var env = envBuilder.addTrip(TRIP1_INPUT).build();
    var rt = GtfsRtTestHelper.of(env);

    var update = rt.tripUpdate(TRIP_1_ID, CANCELED).build();
    assertSuccess(rt.applyTripUpdate(update));

    var service = new ApiTransitService(env.transitService());

    // The vehicle visits STOP_B at 12:30 on the service date
    var overlapping = List.of(
      TimePeriod.of(instant(LocalTime.of(12, 15)), instant(LocalTime.of(12, 45)))
    );
    assertThat(
      service.findCanceledStopCalls(STOP_B, SERVICE_DATE_RANGES, overlapping, ArrivalDeparture.BOTH)
    ).hasSize(1);

    // The trip runs from 12:00 until 13:00 but the vehicle does not visit STOP_B during this range
    var duringTripButNotAtStop = List.of(
      TimePeriod.of(instant(LocalTime.of(12, 45)), instant(LocalTime.of(13, 0)))
    );
    assertThat(
      service.findCanceledStopCalls(
        STOP_B,
        SERVICE_DATE_RANGES,
        duringTripButNotAtStop,
        ArrivalDeparture.BOTH
      )
    ).isEmpty();

    var notOverlapping = List.of(
      TimePeriod.of(instant(LocalTime.of(13, 30)), instant(LocalTime.of(14, 0)))
    );
    assertThat(
      service.findCanceledStopCalls(
        STOP_B,
        SERVICE_DATE_RANGES,
        notOverlapping,
        ArrivalDeparture.BOTH
      )
    ).isEmpty();
  }

  @Test
  void findTripOnServiceDateSynthesizesWhenTripRuns() {
    var env = envBuilder.addTrip(TRIP1_INPUT).build();
    var service = new ApiTransitService(env.transitService());
    var trip = env.tripData(TRIP_1_ID).trip();

    var result = service.findOrCreateTripOnServiceDate(id(TRIP_1_ID), SERVICE_DATE);

    assertThat(result).isPresent();
    assertEquals(trip, result.get().getTrip());
    assertEquals(SERVICE_DATE, result.get().getServiceDate());
    // No real TripOnServiceDate exists, so a synthetic one keyed by the trip id is returned.
    assertEquals(trip.getId(), result.get().getId());
  }

  @Test
  void findTripOnServiceDateReturnsEmptyWhenTripDoesNotRunOnDate() {
    var env = envBuilder.addTrip(TRIP1_INPUT).build();
    var service = new ApiTransitService(env.transitService());

    assertThat(
      service.findOrCreateTripOnServiceDate(id(TRIP_1_ID), SERVICE_DATE.plusDays(1))
    ).isEmpty();
  }

  @Test
  void findTripOnServiceDateReturnsEmptyWhenTripDoesNotExist() {
    var env = envBuilder.addTrip(TRIP1_INPUT).build();
    var service = new ApiTransitService(env.transitService());

    assertThat(service.findOrCreateTripOnServiceDate(id("unknown"), SERVICE_DATE)).isEmpty();
  }

  @Test
  void findTripOnServiceDateReturnsRealTripOnServiceDate() {
    var tripInput = TRIP1_INPUT.withWithTripOnServiceDate("DSJ1");
    var env = envBuilder.addTrip(tripInput).build();
    var service = new ApiTransitService(env.transitService());
    var trip = env.tripData(TRIP_1_ID).trip();

    var result = service.findOrCreateTripOnServiceDate(id(TRIP_1_ID), SERVICE_DATE);

    assertThat(result).isPresent();
    // The real TripOnServiceDate (keyed by its own id) is preferred over a synthetic one.
    assertEquals("DSJ1", result.get().getId().getId());
    assertEquals(trip, result.get().getTrip());
  }

  private static GtfsRealtime.TripUpdate skipSecondStop(TripUpdateBuilder builder) {
    return builder.addSkippedStop(1).build();
  }

  private static Instant instant(LocalTime time) {
    return SERVICE_DATE.atTime(time).atZone(TIME_ZONE).toInstant();
  }
}
