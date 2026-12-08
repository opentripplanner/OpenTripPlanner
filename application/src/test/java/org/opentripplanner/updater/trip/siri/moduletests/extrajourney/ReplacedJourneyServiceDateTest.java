package org.opentripplanner.updater.trip.siri.moduletests.extrajourney;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.opentripplanner.core.model.id.FeedScopedIdForTestFactory.id;
import static org.opentripplanner.updater.spi.UpdateResultAssertions.assertSuccess;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.opentripplanner.transit.model.TransitTestEnvironment;
import org.opentripplanner.transit.model.TripInput;
import org.opentripplanner.transit.model.site.RegularStop;
import org.opentripplanner.updater.trip.RealtimeTestConstants;
import org.opentripplanner.updater.trip.siri.SiriEtBuilder;
import org.opentripplanner.updater.trip.siri.SiriTestHelper;

/// An extra journey that replaces a journey running around midnight gets the service date of the
/// journey it replaces, even if its first departure is on another date.
class ReplacedJourneyServiceDateTest implements RealtimeTestConstants {

  private static final String ADDED_TRIP_ID = "replacementBus";
  private static final String OPERATOR_ID = "operatorId";
  private static final String ROUTE_ID = "routeId";
  private static final LocalDate SERVICE_DATE = LocalDate.of(2026, 11, 17);
  private static final LocalDate NEXT_DAY = SERVICE_DATE.plusDays(1);

  private RegularStop stopA;
  private RegularStop stopB;

  @Test
  void replacementDepartingAfterMidnightGetsServiceDateOfReplacedJourney() {
    var env = envWithReplacedTrip(SERVICE_DATE, "23:50", "24:20");
    var siri = SiriTestHelper.of(env);

    var updates = replacement(siri.etBuilder(NEXT_DAY), "00:12", "00:40")
      .withAdditionalVehicleJourneyRef(TRIP_1_ID, SERVICE_DATE)
      .buildEstimatedTimetableDeliveries();

    assertSuccess(siri.applyEstimatedTimetable(updates));

    assertEquals(
      SERVICE_DATE,
      env.transitService().getTripOnServiceDate(id(ADDED_TRIP_ID)).getServiceDate()
    );
    assertEquals(
      "A U | A 0:12+1d 0:12+1d | B 0:40+1d 0:40+1d",
      env.tripData(ADDED_TRIP_ID, SERVICE_DATE).showTimetable()
    );
  }

  @Test
  void replacementDepartingBeforeMidnightGetsServiceDateOfReplacedJourney() {
    var env = envWithReplacedTrip(NEXT_DAY, "00:10", "00:40");
    var siri = SiriTestHelper.of(env);

    var updates = replacement(siri.etBuilder(SERVICE_DATE), "23:55", "23:59")
      .withAdditionalVehicleJourneyRef(TRIP_1_ID, NEXT_DAY)
      .buildEstimatedTimetableDeliveries();

    assertSuccess(siri.applyEstimatedTimetable(updates));

    assertEquals(
      NEXT_DAY,
      env.transitService().getTripOnServiceDate(id(ADDED_TRIP_ID)).getServiceDate()
    );
    assertEquals(
      "A U | A 23:55-1d 23:55-1d | B 23:59-1d 23:59-1d",
      env.tripData(ADDED_TRIP_ID, NEXT_DAY).showTimetable()
    );
  }

  /** The replaced trip runs on {@code serviceDate}, which is also the default date of the result. */
  private TransitTestEnvironment envWithReplacedTrip(
    LocalDate serviceDate,
    String departure,
    String arrival
  ) {
    var envBuilder = TransitTestEnvironment.of(serviceDate);
    stopA = envBuilder.stop(STOP_A_ID);
    stopB = envBuilder.stop(STOP_B_ID);
    var route = envBuilder.route(ROUTE_ID, envBuilder.operator(OPERATOR_ID));
    return envBuilder
      .addTrip(
        TripInput.of(TRIP_1_ID)
          .withRoute(route)
          .withWithTripOnServiceDate(TRIP_1_ID)
          .addStop(stopA, departure)
          .addStop(stopB, arrival)
      )
      .build();
  }

  private SiriEtBuilder replacement(SiriEtBuilder builder, String departure, String arrival) {
    return builder
      .withEstimatedVehicleJourneyCode(ADDED_TRIP_ID)
      .withIsExtraJourney(true)
      .withOperatorRef(OPERATOR_ID)
      .withLineRef(ROUTE_ID)
      .withEstimatedCalls(calls ->
        calls
          .call(stopA)
          .departAimedExpected(departure, departure)
          .call(stopB)
          .arriveAimedExpected(arrival, arrival)
      );
  }
}
