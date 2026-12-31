package org.opentripplanner.updater.trip.siri.moduletests.rejection;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.opentripplanner.core.model.id.FeedScopedIdForTestFactory.id;
import static org.opentripplanner.updater.spi.UpdateErrorType.NO_SERVICE_ON_DATE;
import static org.opentripplanner.updater.spi.UpdateResultAssertions.assertFailure;
import static org.opentripplanner.updater.spi.UpdateResultAssertions.assertSuccess;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.opentripplanner.transit.model.TransitTestEnvironment;
import org.opentripplanner.transit.model.TransitTestEnvironmentBuilder;
import org.opentripplanner.transit.model.TripInput;
import org.opentripplanner.transit.model.site.RegularStop;
import org.opentripplanner.transit.model.timetable.TripOnServiceDate;
import org.opentripplanner.updater.trip.RealtimeTestConstants;
import org.opentripplanner.updater.trip.siri.SiriEtBuilder;
import org.opentripplanner.updater.trip.siri.SiriTestHelper;

/**
 * Updates that refer to a trip on a date when it does not run should be rejected. The trip departs
 * after midnight, so the calendar date of the departure is not its service date.
 */
class NoServiceOnDateTest implements RealtimeTestConstants {

  private final TransitTestEnvironmentBuilder envBuilder = TransitTestEnvironment.of();
  private final RegularStop STOP_A = envBuilder.stop(STOP_A_ID);
  private final RegularStop STOP_B = envBuilder.stop(STOP_B_ID);
  private final RegularStop STOP_C = envBuilder.stop(STOP_C_ID);
  private final LocalDate serviceDate = envBuilder.defaultServiceDate();
  private final LocalDate nextDate = serviceDate.plusDays(1);

  private final TripInput trip1Input = TripInput.of(TRIP_1_ID)
    .withServiceDates(serviceDate)
    .addStop(STOP_A, "24:14")
    .addStop(STOP_B, "24:44");

  // makes the next date part of the service period
  private final TripInput trip2Input = TripInput.of(TRIP_2_ID)
    .withServiceDates(nextDate)
    .addStop(STOP_A, "24:14")
    .addStop(STOP_B, "24:44");

  @Test
  void cancellation() {
    var env = envBuilder.addTrip(trip1Input).addTrip(trip2Input).build();
    var siri = SiriTestHelper.of(env);

    assertRejected(env, siri, cancellation(siri, nextDate));

    var result = siri.applyEstimatedTimetable(
      cancellation(siri, serviceDate).buildEstimatedTimetableDeliveries()
    );
    assertSuccess(result);
    assertTrue(env.tripData(TRIP_1_ID).tripTimes().isCanceled());
  }

  @Test
  void updatedTimes() {
    var env = envBuilder.addTrip(trip1Input).addTrip(trip2Input).build();
    var siri = SiriTestHelper.of(env);

    var update = siri
      .etBuilder(nextDate)
      .withFramedVehicleJourneyRef(TRIP_1_ID, nextDate)
      .withEstimatedCalls(builder ->
        builder
          .call(STOP_A)
          .departAimedExpected("00:14", "00:15")
          .call(STOP_B)
          .arriveAimedExpected("00:44", "00:45")
      );

    assertRejected(env, siri, update);
  }

  @Test
  void cancellationWithExtraCall() {
    var env = envBuilder.addTrip(trip1Input).addTrip(trip2Input).build();
    var siri = SiriTestHelper.of(env);

    var update = cancellation(siri, nextDate).withEstimatedCalls(builder ->
      builder
        .call(STOP_A)
        .departAimedExpected("00:14", "00:14")
        .call(STOP_C)
        .withIsExtraCall(true)
        .arriveAimedExpected("00:20", "00:20")
        .departAimedExpected("00:21", "00:21")
        .call(STOP_B)
        .arriveAimedExpected("00:44", "00:44")
    );

    assertRejected(env, siri, update);
  }

  /**
   * A dated service journey that is cancelled or replaced in the planned data is left out of the
   * calendar, but it exists and can be cancelled.
   */
  @Test
  void cancellationOfDatedServiceJourneyOutsideCalendar() {
    var env = envBuilder
      .addTrip(trip1Input)
      .addTrip(trip2Input)
      .withTimetableDataImport(timetable -> {
        var trip = timetable
          .getAllTripPatterns()
          .stream()
          .flatMap(pattern -> pattern.scheduledTripsAsStream())
          .filter(t -> t.getId().equals(id(TRIP_1_ID)))
          .findFirst()
          .orElseThrow();
        timetable.addTripOnServiceDate(
          TripOnServiceDate.of(id("dated-journey")).withTrip(trip).withServiceDate(nextDate).build()
        );
      })
      .build();
    var siri = SiriTestHelper.of(env);

    var result = siri.applyEstimatedTimetable(
      cancellation(siri, nextDate).buildEstimatedTimetableDeliveries()
    );

    assertSuccess(result);
    assertTrue(env.tripData(TRIP_1_ID, nextDate).tripTimes().isCanceled());
  }

  private static SiriEtBuilder cancellation(SiriTestHelper siri, LocalDate date) {
    return siri.etBuilder(date).withFramedVehicleJourneyRef(TRIP_1_ID, date).withCancellation(true);
  }

  private void assertRejected(
    TransitTestEnvironment env,
    SiriTestHelper siri,
    SiriEtBuilder update
  ) {
    var result = siri.applyEstimatedTimetable(update.buildEstimatedTimetableDeliveries());

    assertFailure(NO_SERVICE_ON_DATE, result);
    assertThat(env.transitService().listCanceledTrips()).isEmpty();
    var pattern = env.tripData(TRIP_1_ID).scheduledTripPattern();
    assertSame(
      pattern.getScheduledTimetable(),
      env.timetableSnapshot().resolve(pattern, nextDate),
      "A rejected update should not change the timetable"
    );
  }
}
