package org.opentripplanner.raptor.rangeraptor.transit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.opentripplanner.raptor.rangeraptor.transit.RaptorTransitCalculator.testDummyCalculator;

import java.util.Random;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.opentripplanner.raptor._data.RaptorTestConstants;
import org.opentripplanner.raptor._data.transit.TestRoute;
import org.opentripplanner.raptor._data.transit.TestTripSchedule;
import org.opentripplanner.raptor.spi.RaptorConstants;
import org.opentripplanner.raptor.spi.RaptorTripScheduleSearch;

public class TripScheduleExactMatchSearchTest implements RaptorTestConstants {

  // The test dummy calculators have a fixed iteration step of 60 seconds
  private static final int ITERATION_STEP = 60;
  private static final int TRIP_TIME = 500;
  private static final int ITERATION_DEPARTURE_TIME = 300;
  private static final boolean FORWARD = true;
  private static final boolean REVERSE = false;
  private static final TestTripSchedule TRIP_SCHEDULE = TestTripSchedule.schedule()
    .times(TRIP_TIME)
    .build();
  private static final TestRoute TIME_TABLE = TestRoute.route("R1", STOP_A).withTimetable(
    TRIP_SCHEDULE
  );

  /** Trips at 500, 800 and 1500 */
  private static final TestRoute THREE_TRIPS = TestRoute.route("R2", STOP_A).withTimetable(
    TestTripSchedule.schedule().times(500),
    TestTripSchedule.schedule().times(800),
    TestTripSchedule.schedule().times(1500)
  );

  private RaptorTripScheduleSearch<TestTripSchedule> subject;

  public void setup(boolean forward) {
    RaptorTransitCalculator<TestTripSchedule> calculator = testDummyCalculator(forward);
    subject = calculator.createExactTripSearch(TIME_TABLE, ITERATION_DEPARTURE_TIME);
  }

  private static TripScheduleExactMatchSearch<TestTripSchedule> exactSearch(
    boolean forward,
    int iterationDepartureTime
  ) {
    return RaptorTransitCalculator.<TestTripSchedule>testDummyCalculator(
      forward
    ).createExactTripSearch(THREE_TRIPS, iterationDepartureTime);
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

  /**
   * A search with the time limit 1000 finds the trip at 1500, which is not within the slack. The
   * trip before it is at 800: in the iterations that follow, the same search matches no trip
   * until its time limit is 800.
   */
  @Test
  public void matchesNoTripUntilTheTripBeforeTheOneFoundCanBeBoarded() {
    var subject = exactSearch(FORWARD, 1000);

    assertTrue(subject.search(1000, STOP_POS_0).empty());

    // The iteration of the search itself, and one that is less than a step from it
    assertFalse(subject.matchesNoTripInIteration(1000));
    assertFalse(subject.matchesNoTripInIteration(1000 - ITERATION_STEP + 1));
    // The time limit is 940, 880 and 801
    assertTrue(subject.matchesNoTripInIteration(1000 - ITERATION_STEP));
    assertTrue(subject.matchesNoTripInIteration(1000 - 2 * ITERATION_STEP));
    assertTrue(subject.matchesNoTripInIteration(801));
    // The time limit is 800, and earlier
    assertFalse(subject.matchesNoTripInIteration(800));
    assertFalse(subject.matchesNoTripInIteration(740));
    // An iteration that departs later
    assertFalse(subject.matchesNoTripInIteration(1000 + ITERATION_STEP));
  }

  /**
   * In a reverse search the iterations go forward in time. A search with the time limit 1000
   * finds the trip at 800, and the trip after it is at 1500.
   */
  @Test
  public void matchesNoTripUntilTheTripAfterTheOneFoundCanBeAlightedInAReverseSearch() {
    var subject = exactSearch(REVERSE, 1000);

    assertTrue(subject.search(1000, STOP_POS_0).empty());

    assertFalse(subject.matchesNoTripInIteration(1000));
    assertFalse(subject.matchesNoTripInIteration(1000 + ITERATION_STEP - 1));
    // The time limit is 1060, 1120 and 1499
    assertTrue(subject.matchesNoTripInIteration(1000 + ITERATION_STEP));
    assertTrue(subject.matchesNoTripInIteration(1000 + 2 * ITERATION_STEP));
    assertTrue(subject.matchesNoTripInIteration(1499));
    // The time limit is 1500, and later
    assertFalse(subject.matchesNoTripInIteration(1500));
    assertFalse(subject.matchesNoTripInIteration(1560));
    // An iteration that departs earlier
    assertFalse(subject.matchesNoTripInIteration(1000 - ITERATION_STEP));
  }

  /** The search with the smallest margin is the first to match a trip. */
  @Test
  public void theSearchWithTheSmallestMarginDecides() {
    var subject = exactSearch(FORWARD, 1000);

    // The trip at 1500 is found, within the slack: the time limit is 650 after the trip at 800
    assertFalse(subject.search(1450, STOP_POS_0).empty());
    assertTrue(subject.matchesNoTripInIteration(1000 - 10 * ITERATION_STEP));
    assertFalse(subject.matchesNoTripInIteration(1000 - 11 * ITERATION_STEP));

    // The time limit is 200 after the trip at 800
    assertTrue(subject.search(1000, STOP_POS_0).empty());
    assertTrue(subject.matchesNoTripInIteration(1000 - 3 * ITERATION_STEP));
    assertFalse(subject.matchesNoTripInIteration(1000 - 4 * ITERATION_STEP));

    // The time limit is 50 after the trip at 800
    assertTrue(subject.search(850, STOP_POS_0).empty());
    assertFalse(subject.matchesNoTripInIteration(1000 - ITERATION_STEP));
  }

  /** The first trip is found, and no trip departs before it. */
  @Test
  public void matchesNoTripInAnyIterationWhenThereIsNoTripBeforeTheOneFound() {
    var subject = exactSearch(FORWARD, 1000);

    assertTrue(subject.search(400, STOP_POS_0).empty());

    assertTrue(subject.matchesNoTripInIteration(1000 - ITERATION_STEP));
    assertTrue(subject.matchesNoTripInIteration(-100_000));
    assertFalse(subject.matchesNoTripInIteration(1000));
  }

  /** Nothing is known before a search is done, or when a search gives a margin of zero. */
  @Test
  public void aSearchWithoutAMarginMayMatchATripInAnyIteration() {
    var subject = exactSearch(FORWARD, 1000);

    // No search is done: no search can match a trip
    assertTrue(subject.matchesNoTripInIteration(1000 - ITERATION_STEP));

    // No trip departs after 1500. The trip search of the tests gives no margin for that.
    var result = subject.search(1501, STOP_POS_0);
    assertTrue(result.empty());
    assertEquals(0, result.earliestBoardTimeMargin());

    assertFalse(subject.matchesNoTripInIteration(1000 - ITERATION_STEP));
    assertFalse(subject.matchesNoTripInIteration(1000 - 20 * ITERATION_STEP));
  }

  /**
   * For random searches: in an iteration that is said to match no trip, none of the searches
   * matches a trip when it is done again, with its time limit moved as the iteration is.
   */
  @ParameterizedTest
  @ValueSource(booleans = { FORWARD, REVERSE })
  public void noSearchMatchesATripInAnIterationThatIsSaidToMatchNone(boolean forward) {
    // The iterations of a forward search go back in time, those of a reverse search forward
    final int sign = forward ? 1 : -1;
    var random = new Random(7);
    int nWithoutMatch = 0;
    int nWithMatch = 0;

    for (int n = 0; n < 500; ++n) {
      int iteration = 1000 + sign * random.nextInt(300);
      var subject = exactSearch(forward, iteration);
      int[] timeLimits = new int[1 + random.nextInt(3)];

      for (int i = 0; i < timeLimits.length; ++i) {
        timeLimits[i] = iteration + sign * random.nextInt(200);
        subject.search(timeLimits[i], STOP_POS_0);
      }

      for (int k = 0; k <= 25; ++k) {
        int moved = sign * k * ITERATION_STEP;
        var again = exactSearch(forward, iteration - moved);
        boolean match = false;

        for (int timeLimit : timeLimits) {
          match |= !again.search(timeLimit - moved, STOP_POS_0).empty();
        }
        if (subject.matchesNoTripInIteration(iteration - moved)) {
          assertFalse(match, "iteration " + iteration + " moved by " + moved);
          ++nWithoutMatch;
        } else if (match) {
          ++nWithMatch;
        }
      }
    }
    // Both happen
    assertTrue(nWithoutMatch > 1000, "n: " + nWithoutMatch);
    assertTrue(nWithMatch > 100, "n: " + nWithMatch);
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
