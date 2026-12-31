package org.opentripplanner.updater.trip.gtfs.moduletests.cancellation;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.opentripplanner.core.model.id.FeedScopedIdForTestFactory.id;
import static org.opentripplanner.updater.spi.UpdateErrorType.NO_SERVICE_ON_DATE;
import static org.opentripplanner.updater.spi.UpdateResultAssertions.assertFailure;
import static org.opentripplanner.updater.spi.UpdateResultAssertions.assertSuccess;
import static org.opentripplanner.updater.trip.UpdateIncrementality.DIFFERENTIAL;

import com.google.transit.realtime.GtfsRealtime.TripDescriptor.ScheduleRelationship;
import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.opentripplanner.transit.model.TransitTestEnvironment;
import org.opentripplanner.transit.model.TransitTestEnvironmentBuilder;
import org.opentripplanner.transit.model.TripInput;
import org.opentripplanner.transit.model.network.TripPattern;
import org.opentripplanner.transit.model.site.RegularStop;
import org.opentripplanner.updater.trip.RealtimeTestConstants;
import org.opentripplanner.updater.trip.gtfs.GtfsRtTestHelper;

/**
 * Cancellations and deletions should end up in the internal data model and make trips unavailable
 * for routing.
 */
class CancellationDeletionTest implements RealtimeTestConstants {

  private final TransitTestEnvironmentBuilder envBuilder = TransitTestEnvironment.of();
  private final RegularStop STOP_A = envBuilder.stop(STOP_A_ID);
  private final RegularStop STOP_B = envBuilder.stop(STOP_B_ID);

  static List<Arguments> cases() {
    return List.of(
      Arguments.of(ScheduleRelationship.CANCELED, true, false),
      Arguments.of(ScheduleRelationship.DELETED, false, true)
    );
  }

  @ParameterizedTest
  @MethodSource("cases")
  void cancelledTrip(ScheduleRelationship relationship, boolean cancelled, boolean deleted) {
    var env = envBuilder
      .addTrip(
        TripInput.of(TRIP_1_ID)
          .addStop(STOP_A, "0:00:10", "0:00:11")
          .addStop(STOP_B, "0:00:20", "0:00:21")
      )
      .build();
    var rt = GtfsRtTestHelper.of(env);

    var update = rt.tripUpdate(TRIP_1_ID, relationship).build();
    assertSuccess(rt.applyTripUpdate(update));

    var forToday = env.tripData(TRIP_1_ID).tripTimes();
    var schedule = env.tripData(TRIP_1_ID).scheduledTripTimes();
    assertNotSame(forToday, schedule);

    assertEquals(cancelled, forToday.isCanceled());
    assertEquals(deleted, forToday.isDeleted());
    assertTrue(forToday.isCanceledOrDeleted());
  }

  /**
   * A trip departing after midnight belongs to the previous service date. Using the calendar date
   * instead must be rejected when the trip has no service on that date, even when other trips run on
   * it.
   */
  @ParameterizedTest
  @MethodSource("cases")
  void scheduledTripWithoutServiceOnDate(
    ScheduleRelationship relationship,
    boolean cancelled,
    boolean deleted
  ) {
    var serviceDate = envBuilder.defaultServiceDate();
    var nextDate = serviceDate.plusDays(1);
    var env = envBuilder
      .addTrip(
        TripInput.of(TRIP_1_ID)
          .withServiceDates(serviceDate)
          .addStop(STOP_A, "24:14")
          .addStop(STOP_B, "24:44")
      )
      .addTrip(
        TripInput.of(TRIP_2_ID)
          .withServiceDates(nextDate)
          .addStop(STOP_A, "24:14")
          .addStop(STOP_B, "24:44")
      )
      .build();
    var rt = GtfsRtTestHelper.of(env);

    var wrongDate = rt.tripUpdate(TRIP_1_ID, nextDate, relationship).build();
    assertFailure(NO_SERVICE_ON_DATE, rt.applyTripUpdate(wrongDate));

    assertThat(env.transitService().listCanceledTrips()).isEmpty();
    var pattern = env.tripData(TRIP_1_ID).scheduledTripPattern();
    assertSame(
      pattern.getScheduledTimetable(),
      env.timetableSnapshot().resolve(pattern, nextDate),
      "A rejected update should not change the timetable"
    );

    var correctDate = rt.tripUpdate(TRIP_1_ID, serviceDate, relationship).build();
    assertSuccess(rt.applyTripUpdate(correctDate));

    var tripTimes = env.tripData(TRIP_1_ID).tripTimes();
    assertEquals(cancelled, tripTimes.isCanceled());
    assertEquals(deleted, tripTimes.isDeleted());
  }

  /**
   * Test behavior of the realtime system in a case related to #5725 that is discussed at:
   * https://github.com/opentripplanner/OpenTripPlanner/pull/5726#discussion_r1521653840 When a trip
   * is added by a realtime message, in the realtime data indexes a corresponding trip pattern
   * should be associated with the stops that trip visits. When a subsequent realtime message
   * cancels or deletes that trip, the pattern should continue to be present in the realtime data
   * indexes, and it should still contain the previously added trip, but that trip should be marked
   * as having canceled or deleted status. At no point should the trip added by realtime data be
   * present in the trip pattern for scheduled service.
   */
  @ParameterizedTest
  @MethodSource("cases")
  void cancelingAddedTrip(ScheduleRelationship relationship, boolean cancelled, boolean deleted) {
    // just to set the scheduling period
    var env = envBuilder
      .addTrip(
        TripInput.of(TRIP_1_ID)
          // just to set the scheduling period
          .withServiceDates(envBuilder.defaultServiceDate())
          .addStop(STOP_A, "0:00:10", "0:00:11")
          .addStop(STOP_B, "0:00:20", "0:00:21")
      )
      // the added trip below also visits stop C
      .addStops(STOP_C_ID)
      .build();
    var rt = GtfsRtTestHelper.of(env);
    var addedTripId = "added-trip";
    // First add ADDED trip
    var update = rt
      .tripUpdate(addedTripId, ScheduleRelationship.ADDED)
      .addStopTime(STOP_A_ID, "00:30")
      .addStopTime(STOP_B_ID, "00:40")
      .addStopTime(STOP_C_ID, "00:55")
      .build();

    assertSuccess(rt.applyTripUpdate(update, DIFFERENTIAL));

    // Cancel or delete the added trip
    update = rt.tripUpdate(addedTripId, relationship).build();
    assertSuccess(rt.applyTripUpdate(update, DIFFERENTIAL));

    var snapshot = env.timetableSnapshot();
    // Get the trip pattern of the added trip which goes through stopA
    var patternsAtA = snapshot.findPatterns(STOP_A, true);

    assertNotNull(patternsAtA, "Added trip pattern should be found");
    var tripPattern = patternsAtA
      .stream()
      .filter(TripPattern::isRealTimeTripPattern)
      .findFirst()
      .get();

    var forToday = snapshot.resolve(tripPattern, env.defaultServiceDate());
    var schedule = snapshot.resolve(tripPattern, null);

    assertNotSame(forToday, schedule);

    var realtimeTripTimes = forToday.getTripTimes(id(addedTripId));
    assertNotNull(
      realtimeTripTimes,
      "Added trip should be found in time table for the service date"
    );
    assertEquals(cancelled, realtimeTripTimes.isCanceled());
    assertEquals(deleted, realtimeTripTimes.isDeleted());

    var scheduledTripTimes = schedule.getTripTimes(id(addedTripId));
    assertNull(scheduledTripTimes, "Added trip should not be found in scheduled time table");
  }
}
