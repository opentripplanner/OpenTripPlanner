package org.opentripplanner.raptor.rangeraptor.transit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.opentripplanner.raptor.rangeraptor.transit.RaptorTransitCalculator.testDummyCalculator;

import org.junit.jupiter.api.Test;
import org.opentripplanner.raptor._data.RaptorTestConstants;
import org.opentripplanner.raptor._data.transit.TestRoute;
import org.opentripplanner.raptor._data.transit.TestTripSchedule;
import org.opentripplanner.raptor.spi.RaptorConstants;
import org.opentripplanner.raptor.spi.RaptorTripScheduleSearch;

public class TripScheduleExactMatchSearchTest implements RaptorTestConstants {

  // The test dummy calculators have a fixed iteration step of 60 seconds
  private static final int ITERATION_STEP = 60;
  private static final int TRIP_TIME = 500;
  private static final boolean FORWARD = true;
  private static final boolean REVERSE = false;
  private static final TestTripSchedule TRIP_SCHEDULE = TestTripSchedule.schedule()
    .times(TRIP_TIME)
    .build();
  private static final TestRoute TIME_TABLE = TestRoute.route("R1", STOP_A).withTimetable(
    TRIP_SCHEDULE
  );

  private RaptorTripScheduleSearch<TestTripSchedule> subject;

  public void setup(boolean forward) {
    RaptorTransitCalculator<TestTripSchedule> calculator = testDummyCalculator(forward);
    subject = calculator.createExactTripSearch(TIME_TABLE);
  }

  @Test
  public void testForwardSearch() {
    // Given:
    //   A forward search and a fixed trip departure time (TRIP_TIME = 500)
    //   To test this, we change this earliest departure time .
    setup(FORWARD);
    int earliestDepartureTime;

    earliestDepartureTime = TRIP_TIME;
    assertNotNull(subject.search(earliestDepartureTime, STOP_POS_0));

    earliestDepartureTime = TRIP_TIME - ITERATION_STEP + 1;
    assertNotNull(subject.search(earliestDepartureTime, STOP_POS_0));

    earliestDepartureTime = TRIP_TIME + 1;
    assertTrue(subject.search(earliestDepartureTime, STOP_POS_0).empty());

    earliestDepartureTime = TRIP_TIME - ITERATION_STEP;
    assertTrue(subject.search(earliestDepartureTime, STOP_POS_0).empty());

    earliestDepartureTime = TRIP_TIME;
    assertTrue(subject.search(earliestDepartureTime, STOP_POS_0, 0).empty());
  }

  @Test
  public void testReverseSearch() {
    setup(REVERSE);
    int limit;

    limit = TRIP_TIME;
    assertNotNull(subject.search(limit, STOP_POS_0));

    limit = TRIP_TIME + ITERATION_STEP - 1;
    assertNotNull(subject.search(limit, STOP_POS_0));

    limit = TRIP_TIME - 1;
    assertTrue(subject.search(limit, STOP_POS_0).empty());

    limit = TRIP_TIME + ITERATION_STEP;
    assertTrue(subject.search(limit, STOP_POS_0).empty());
  }

  /**
   * A trip that is not within the slack gives an empty result, with the earliest board time of
   * the search. A search after it that finds the trip gives the trip.
   */
  @Test
  public void emptyResultOfATripThatIsNotWithinTheSlack() {
    setup(FORWARD);
    int earliestDepartureTime = TRIP_TIME - ITERATION_STEP;

    var r = subject.search(earliestDepartureTime, STOP_POS_0);

    assertTrue(r.empty());
    assertEquals(earliestDepartureTime, r.earliestBoardTime());
    assertEquals(RaptorConstants.NOT_FOUND, r.tripScheduleIndex());
    assertNull(r.trip());
    assertTrue(r.transferConstraint().isRegularTransfer());

    r = subject.search(TRIP_TIME, STOP_POS_0);

    assertFalse(r.empty());
    assertEquals(TRIP_SCHEDULE, r.trip());
  }

  @Test
  public void getCandidateTrip() {
    setup(FORWARD);
    var r = subject.search(TRIP_TIME, STOP_POS_0);
    assertEquals(TRIP_SCHEDULE, r.trip());
  }

  @Test
  public void getCandidateTripIndex() {
    setup(FORWARD);
    var r = subject.search(TRIP_TIME, STOP_POS_0);
    assertEquals(0, r.tripScheduleIndex());
  }

  @Test
  public void getCandidateTripTime() {
    setup(FORWARD);
    var r = subject.search(TRIP_TIME, STOP_POS_0);
    assertEquals(TRIP_TIME, r.time());
  }
}
