package org.opentripplanner.raptor.rangeraptor.support;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.opentripplanner.raptor._data.transit.TestTripSchedule.schedule;
import static org.opentripplanner.raptor.rangeraptor.transit.RaptorTransitCalculator.testDummyCalculator;
import static org.opentripplanner.utils.time.TimeUtils.hm2time;

import org.junit.jupiter.api.Test;
import org.opentripplanner.raptor._data.RaptorTestConstants;
import org.opentripplanner.raptor._data.transit.TestAccessEgress;
import org.opentripplanner.raptor._data.transit.TestRoute;
import org.opentripplanner.raptor._data.transit.TestTripSchedule;
import org.opentripplanner.raptor.api.model.RaptorAccessEgress;
import org.opentripplanner.raptor.rangeraptor.internalapi.SlackProvider;
import org.opentripplanner.raptor.rangeraptor.lifecycle.LifeCycleEventPublisher;
import org.opentripplanner.raptor.rangeraptor.lifecycle.LifeCycleSubscriptions;
import org.opentripplanner.raptor.spi.RaptorBoardOrAlightEvent;
import org.opentripplanner.raptor.spi.RaptorTripScheduleSearch;

/**
 * The routes without boarding in the first round of an iteration. The route of the test has a
 * trip from stop A at 08:10 and one at 08:30, and the access arrives at stop A two minutes after
 * the departure time of the iteration. The iterations are a minute apart.
 */
class TimeBasedBoardingSupportTest implements RaptorTestConstants {

  private static final int ROUTE = 7;
  private static final int OTHER_ROUTE = 8;
  private static final int T08_10 = hm2time(8, 10);
  private static final int T08_30 = hm2time(8, 30);
  private static final int ACCESS_DURATION = D2_m;
  private static final int BOARD_SLACK = 0;

  private static final TestRoute TIMETABLE = TestRoute.route("R1", STOP_A, STOP_B).withTimetable(
    schedule("08:10 08:20"),
    schedule("08:30 08:40")
  );
  private static final TestRoute OTHER_TIMETABLE = TestRoute.route(
    "R2",
    STOP_A,
    STOP_C
  ).withTimetable(schedule("09:00 09:10"));
  private static final RaptorAccessEgress ACCESS = TestAccessEgress.walk(STOP_A, ACCESS_DURATION);
  private static final RaptorAccessEgress OTHER_ACCESS = TestAccessEgress.walk(STOP_B, D1_m);

  private static final SlackProvider NO_SLACK = new SlackProvider() {
    @Override
    public int boardSlack(int slackIndex) {
      return BOARD_SLACK;
    }

    @Override
    public int alightSlack(int slackIndex) {
      return 0;
    }

    @Override
    public int transferSlack() {
      return 0;
    }
  };

  private final LifeCycleSubscriptions subscriptions = new LifeCycleSubscriptions();
  private final TimeBasedBoardingSupport<TestTripSchedule> subject = new TimeBasedBoardingSupport<>(
    false,
    NO_SLACK,
    testDummyCalculator(true),
    subscriptions
  );
  private final LifeCycleEventPublisher lifeCycle = new LifeCycleEventPublisher(subscriptions);

  @Test
  void aRouteIsWithoutBoardingUntilTheIterationOfTheTripBeforeTheOneFound() {
    // The first iteration has no exact trip search: the trip at 08:30 is boarded
    startIteration(hm2time(8, 20), ACCESS);
    assertFalse(subject.isRouteWithoutBoarding(ROUTE));
    assertEquals(T08_30, visit(hm2time(8, 20)).time());
    lifeCycle.iterationComplete();

    // The route is visited once with an exact trip search. The access arrives at 08:21, and the
    // trip at 08:30 does not depart within a minute of that
    startIteration(hm2time(8, 19), ACCESS);
    assertFalse(subject.isRouteWithoutBoarding(ROUTE));
    assertTrue(visit(hm2time(8, 19)).empty());
    lifeCycle.iterationComplete();

    // The access arrives after 08:10, down to 08:11
    for (int minute = 18; minute >= 9; --minute) {
      startIteration(hm2time(8, minute), ACCESS);
      assertTrue(subject.isRouteWithoutBoarding(ROUTE), "08:" + minute);
      lifeCycle.iterationComplete();
    }

    // The access arrives at 08:10: the trip at 08:10 is boarded
    startIteration(hm2time(8, 8), ACCESS);
    assertFalse(subject.isRouteWithoutBoarding(ROUTE));
    assertEquals(T08_10, visit(hm2time(8, 8)).time());
    lifeCycle.iterationComplete();

    // No trip departs before 08:10
    for (int minute = 7; minute >= 0; --minute) {
      startIteration(hm2time(8, minute), ACCESS);
      assertTrue(subject.isRouteWithoutBoarding(ROUTE), "08:" + minute);
      lifeCycle.iterationComplete();
    }
  }

  @Test
  void onlyTheRouteThatWasVisitedInTheFirstRoundIsWithoutBoarding() {
    aRouteIsWithoutBoardingAfterTheIterationAt(hm2time(8, 19));

    startIteration(hm2time(8, 18), ACCESS);
    assertTrue(subject.isRouteWithoutBoarding(ROUTE));
    assertFalse(subject.isRouteWithoutBoarding(OTHER_ROUTE));

    // The second round has no exact trip search
    lifeCycle.prepareForNextRound(2);
    assertFalse(subject.isRouteWithoutBoarding(ROUTE));
    lifeCycle.iterationComplete();

    startIteration(hm2time(8, 17), ACCESS);
    assertTrue(subject.isRouteWithoutBoarding(ROUTE));
  }

  @Test
  void theRoutesAreForgottenWhenAnotherAccessArrivalIsNoted() {
    aRouteIsWithoutBoardingAfterTheIterationAt(hm2time(8, 19));

    startIteration(hm2time(8, 18), OTHER_ACCESS);
    assertFalse(subject.isRouteWithoutBoarding(ROUTE));
  }

  @Test
  void theRoutesAreForgottenWhenOneMoreAccessArrivalIsNoted() {
    aRouteIsWithoutBoardingAfterTheIterationAt(hm2time(8, 19));

    startIteration(hm2time(8, 18), ACCESS, OTHER_ACCESS);
    assertFalse(subject.isRouteWithoutBoarding(ROUTE));
  }

  @Test
  void theRoutesAreForgottenWhenAnAccessArrivalIsNotNoted() {
    aRouteIsWithoutBoardingAfterTheIterationAt(hm2time(8, 19));

    startIteration(hm2time(8, 18));
    assertFalse(subject.isRouteWithoutBoarding(ROUTE));
  }

  @Test
  void theRoutesAreForgottenWhenAnAccessDepartsAtAnotherTimeInTheIteration() {
    aRouteIsWithoutBoardingAfterTheIterationAt(hm2time(8, 19));

    lifeCycle.prepareForNextRound(0);
    lifeCycle.setupIteration(hm2time(8, 18));
    subject.noteAccessArrival(ACCESS, hm2time(8, 18) + 30);
    lifeCycle.prepareForNextRound(1);

    assertFalse(subject.isRouteWithoutBoarding(ROUTE));
  }

  /** An access arrival of a later round is not boarded from in the first round. */
  @Test
  void anAccessArrivalOfAnotherRoundThanRoundZeroIsNotNoted() {
    aRouteIsWithoutBoardingAfterTheIterationAt(hm2time(8, 19));

    startIteration(hm2time(8, 18), ACCESS);
    subject.noteAccessArrival(OTHER_ACCESS, hm2time(8, 18));
    lifeCycle.iterationComplete();

    startIteration(hm2time(8, 17), ACCESS);
    assertTrue(subject.isRouteWithoutBoarding(ROUTE));
  }

  /** A route is remembered when it is asked about before the visit. */
  @Test
  void aRouteThatIsNotAskedAboutIsNotRemembered() {
    startIteration(hm2time(8, 20), ACCESS);
    lifeCycle.iterationComplete();

    startIteration(hm2time(8, 19), ACCESS);
    subject.prepareForTransitWith(TIMETABLE);
    search(hm2time(8, 19));
    lifeCycle.iterationComplete();

    startIteration(hm2time(8, 18), ACCESS);
    assertFalse(subject.isRouteWithoutBoarding(ROUTE));
  }

  /**
   * A route that is skipped is not prepared for transit. The next route prepared, here one that is
   * visited without being asked about first, like a route with a start-on-board access, must not
   * leave its trip search to the skipped route. Its only trip is never within reach, so with its
   * search the skipped route would stay without boarding at 08:08 too.
   */
  @Test
  void aSkippedRouteDoesNotGetTheTripSearchOfTheNextRouteVisited() {
    aRouteIsWithoutBoardingAfterTheIterationAt(hm2time(8, 19));

    startIteration(hm2time(8, 18), ACCESS);
    assertTrue(subject.isRouteWithoutBoarding(ROUTE));
    subject.prepareForTransitWith(OTHER_TIMETABLE);
    assertTrue(search(hm2time(8, 18)).empty());
    lifeCycle.iterationComplete();

    for (int minute = 17; minute >= 9; --minute) {
      startIteration(hm2time(8, minute), ACCESS);
      assertTrue(subject.isRouteWithoutBoarding(ROUTE), "08:" + minute);
      lifeCycle.iterationComplete();
    }

    // The access arrives at 08:10: the trip at 08:10 can be boarded
    startIteration(hm2time(8, 8), ACCESS);
    assertFalse(subject.isRouteWithoutBoarding(ROUTE));
  }

  @Test
  void noRouteIsWithoutBoardingWithTimeDependentAccess() {
    var subscriptions = new LifeCycleSubscriptions();
    var subject = new TimeBasedBoardingSupport<TestTripSchedule>(
      true,
      NO_SLACK,
      testDummyCalculator(true),
      subscriptions
    );
    var lifeCycle = new LifeCycleEventPublisher(subscriptions);

    for (int minute = 20; minute >= 15; --minute) {
      lifeCycle.prepareForNextRound(0);
      lifeCycle.setupIteration(hm2time(8, minute));
      subject.noteAccessArrival(ACCESS, hm2time(8, minute));
      lifeCycle.prepareForNextRound(1);

      assertFalse(subject.isRouteWithoutBoarding(ROUTE));
      subject.prepareForTransitWith(TIMETABLE);
      // The trip search is not exact: the trip at 08:30 is found in every iteration
      var result = subject
        .tripSearch()
        .search(
          hm2time(8, minute) + ACCESS_DURATION,
          STOP_POS_0,
          RaptorTripScheduleSearch.UNBOUNDED_TRIP_INDEX
        );
      assertEquals(T08_30, result.time());
      lifeCycle.iterationComplete();
    }
  }

  /**
   * The first iteration, and an iteration with an exact trip search in which the route is
   * visited; the first round of the next iteration is not started.
   */
  private void aRouteIsWithoutBoardingAfterTheIterationAt(int iterationDepartureTime) {
    startIteration(iterationDepartureTime + 60, ACCESS);
    lifeCycle.iterationComplete();

    startIteration(iterationDepartureTime, ACCESS);
    assertFalse(subject.isRouteWithoutBoarding(ROUTE));
    assertTrue(visit(iterationDepartureTime).empty());
    lifeCycle.iterationComplete();
  }

  /** Start an iteration, note the access arrivals and go on to the first round. */
  private void startIteration(int iterationDepartureTime, RaptorAccessEgress... accessPaths) {
    lifeCycle.prepareForNextRound(0);
    lifeCycle.setupIteration(iterationDepartureTime);
    for (RaptorAccessEgress it : accessPaths) {
      subject.noteAccessArrival(it, iterationDepartureTime);
    }
    lifeCycle.prepareForNextRound(1);
  }

  /** Visit the route that was asked about, and search for a trip from the access arrival. */
  private RaptorBoardOrAlightEvent<TestTripSchedule> visit(int iterationDepartureTime) {
    subject.prepareForTransitWith(TIMETABLE);
    return search(iterationDepartureTime);
  }

  private RaptorBoardOrAlightEvent<TestTripSchedule> search(int iterationDepartureTime) {
    return subject
      .tripSearch()
      .search(
        subject.earliestBoardTime(iterationDepartureTime + ACCESS_DURATION, BOARD_SLACK),
        STOP_POS_0,
        RaptorTripScheduleSearch.UNBOUNDED_TRIP_INDEX
      );
  }
}
