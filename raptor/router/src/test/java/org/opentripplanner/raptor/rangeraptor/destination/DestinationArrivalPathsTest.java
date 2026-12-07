package org.opentripplanner.raptor.rangeraptor.destination;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.opentripplanner.raptor.rangeraptor.destination.DestinationArrivalParetoSetComparators.arrivalTimeIsCriterion;
import static org.opentripplanner.raptor.rangeraptor.destination.DestinationArrivalParetoSetComparators.paretoComparator;
import static org.opentripplanner.raptor.rangeraptor.internalapi.ParetoSetCost.NONE;
import static org.opentripplanner.raptor.rangeraptor.internalapi.ParetoSetCost.USE_C1;
import static org.opentripplanner.raptor.rangeraptor.internalapi.ParetoSetTime.USE_ARRIVAL_TIME;
import static org.opentripplanner.raptor.rangeraptor.internalapi.ParetoSetTime.USE_DEPARTURE_TIME;
import static org.opentripplanner.raptor.rangeraptor.internalapi.ParetoSetTime.USE_TIMETABLE;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.opentripplanner.raptor._data.RaptorTestConstants;
import org.opentripplanner.raptor._data.api.TestRaptorPath;
import org.opentripplanner.raptor._data.transit.TestAccessEgress;
import org.opentripplanner.raptor._data.transit.TestTripSchedule;
import org.opentripplanner.raptor.api.debug.DebugLogger;
import org.opentripplanner.raptor.api.model.DominanceFunction;
import org.opentripplanner.raptor.api.model.GeneralizedCostRelaxFunction;
import org.opentripplanner.raptor.api.model.RaptorAccessEgress;
import org.opentripplanner.raptor.api.model.RelaxFunction;
import org.opentripplanner.raptor.api.path.RaptorPath;
import org.opentripplanner.raptor.api.request.DebugRequest;
import org.opentripplanner.raptor.api.view.ArrivalView;
import org.opentripplanner.raptor.rangeraptor.debug.DebugHandlerFactory;
import org.opentripplanner.raptor.rangeraptor.internalapi.ParetoSetCost;
import org.opentripplanner.raptor.rangeraptor.internalapi.ParetoSetTime;
import org.opentripplanner.raptor.rangeraptor.internalapi.SlackProvider;
import org.opentripplanner.raptor.rangeraptor.lifecycle.LifeCycleEventPublisher;
import org.opentripplanner.raptor.rangeraptor.lifecycle.LifeCycleSubscriptions;
import org.opentripplanner.raptor.rangeraptor.multicriteria.arrivals.stop.McStopArrival;
import org.opentripplanner.raptor.rangeraptor.multicriteria.arrivals.stop.StopArrivalFactoryC1;
import org.opentripplanner.raptor.rangeraptor.multicriteria.arrivals.stop.StopArrivalFactoryC2;
import org.opentripplanner.raptor.rangeraptor.multicriteria.ride.PatternRideC1;
import org.opentripplanner.raptor.rangeraptor.multicriteria.ride.PatternRideC2;
import org.opentripplanner.raptor.rangeraptor.transit.AccessWithPenalty;
import org.opentripplanner.raptor.rangeraptor.transit.EgressWithPenalty;
import org.opentripplanner.raptor.rangeraptor.transit.ForwardRaptorTransitCalculator;
import org.opentripplanner.raptor.rangeraptor.transit.RaptorTransitCalculator;
import org.opentripplanner.raptor.spi.RaptorConstants;
import org.opentripplanner.raptor.spi.RaptorSlackProvider;
import org.opentripplanner.raptor.spi.RaptorTripSchedule;
import org.opentripplanner.raptor.spi.SearchDirection;

class DestinationArrivalPathsTest {

  private static final int ANY = 9_999;
  private static final int STOP = 101;
  private static final int ITERATION_DEPARTURE_TIME = 8 * 60 * 60;
  private static final int ALIGHT_TIME = ITERATION_DEPARTURE_TIME + 600;
  private static final int EGRESS_DURATION = 60;
  private static final int TIME_PENALTY = 300;
  private static final int ACCESS_DURATION = 300;
  private static final int NO_TIME_LIMIT = RaptorConstants.TIME_NOT_SET;

  private static final StopArrivalFactoryC2<RaptorTripSchedule> FACTORY_C2 =
    new StopArrivalFactoryC2<>();
  private static final RelaxFunction RELAX_C1 = GeneralizedCostRelaxFunction.of(1.25, 100);
  private static final DominanceFunction C2_DOMINANCE = (left, right) -> left < right;

  private static final StopArrivalFactoryC1<RaptorTripSchedule> FACTORY =
    new StopArrivalFactoryC1<>();

  private record TestSlack(int boardSlack) implements RaptorSlackProvider {
    @Override
    public int transferSlack() {
      return 0;
    }

    @Override
    public int alightSlack(int slackIndex) {
      return 0;
    }

    @Override
    public int boardSlack(int slackIndex) {
      return boardSlack;
    }
  }

  private static final SlackProvider NO_SLACK = new SlackProvider() {
    @Override
    public int boardSlack(int slackIndex) {
      return 0;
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
  private final List<DestinationArrival<RaptorTripSchedule>> mappedArrivals = new ArrayList<>();
  private LifeCycleEventPublisher lifeCycle;

  @BeforeEach
  void setUp() {
    mappedArrivals.clear();
  }

  @Test
  void pathsAreBuiltLazilyForTheArrivalsInTheResult() {
    var subject = create(USE_ARRIVAL_TIME, NO_TIME_LIMIT);

    subject.add(stopArrival(ALIGHT_TIME), egress());
    subject.add(stopArrival(ALIGHT_TIME + 100), egress());
    subject.add(stopArrival(ALIGHT_TIME - 100), egress());
    assertTrue(mappedArrivals.isEmpty(), "No paths should be built during the search");

    var paths = subject.listPaths();
    assertEquals(1, paths.size());
    assertEquals(1, mappedArrivals.size());
    assertEquals(
      ALIGHT_TIME - 100 + EGRESS_DURATION,
      paths.iterator().next().endTimeInclusivePenalty()
    );
  }

  @Test
  void arrivalsExceedingTheTimeLimitAreRejected() {
    var subject = create(USE_ARRIVAL_TIME, ALIGHT_TIME + EGRESS_DURATION);

    subject.add(stopArrival(ALIGHT_TIME + 1), egress());
    assertTrue(subject.isEmpty());
    assertTrue(mappedArrivals.isEmpty());

    subject.add(stopArrival(ALIGHT_TIME), egress());
    assertFalse(subject.isEmpty());
  }

  @Test
  void reachedCurrentRoundIsSetOnAcceptedArrivalAndClearedInTheNextRound() {
    var subject = create(USE_ARRIVAL_TIME, NO_TIME_LIMIT);
    assertFalse(subject.isReachedCurrentRound());

    subject.add(stopArrival(ALIGHT_TIME), egress());
    assertTrue(subject.isReachedCurrentRound());

    lifeCycle.prepareForNextRound(1);
    assertFalse(subject.isReachedCurrentRound());

    // A rejected arrival does not mark the round as reached
    subject.add(stopArrival(ALIGHT_TIME + 100), egress());
    assertFalse(subject.isReachedCurrentRound());
  }

  @Test
  void numberOfArrivalsAddedCountsTheArrivalsThatAreAccepted() {
    var subject = create(USE_ARRIVAL_TIME, NO_TIME_LIMIT);
    assertEquals(0, subject.numberOfArrivalsAdded());

    subject.add(stopArrival(ALIGHT_TIME), egress());
    assertEquals(1, subject.numberOfArrivalsAdded());

    // A rejected arrival does not count
    subject.add(stopArrival(ALIGHT_TIME + 100), egress());
    assertEquals(1, subject.numberOfArrivalsAdded());

    // An arrival that takes the place of another does
    subject.add(stopArrival(ALIGHT_TIME - 100), egress());
    assertEquals(2, subject.numberOfArrivalsAdded());

    // To ask if an arrival qualifies adds nothing
    subject.qualify(ANY, 0, ANY, ANY);
    assertEquals(2, subject.numberOfArrivalsAdded());
  }

  @Test
  void qualifyOnEmptySetIsTrueAndDoesNotAddToTheSet() {
    var subject = create(USE_ARRIVAL_TIME, NO_TIME_LIMIT);

    assertTrue(subject.qualify(ANY, 0, ANY, ANY));
    assertTrue(subject.isEmpty());
  }

  @Test
  void consecutiveQualifyCallsDoNotInterfere() {
    var subject = create(USE_ARRIVAL_TIME, NO_TIME_LIMIT);
    int arrivalTime = ALIGHT_TIME + EGRESS_DURATION;
    subject.add(stopArrival(ALIGHT_TIME), egress());

    assertFalse(subject.qualify(arrivalTime + 1, 0, 0, 0));
    assertTrue(subject.qualify(arrivalTime - 1, 0, 0, 0));
    assertFalse(subject.qualify(arrivalTime + 1, 0, 0, 0));
    // More transfers and later: dominated
    assertFalse(subject.qualify(arrivalTime, 1, 0, 0));
    // Fewer transfers is not possible here (0 already), same values: not better
    assertFalse(subject.qualify(arrivalTime, 0, 0, 0));

    // The set is not modified by qualify
    assertEquals(1, subject.listPaths().size());
  }

  /**
   * An arrival with fewer transfers than every arrival accepted so far is dominated by none of
   * them: the number of transfers is a criterion of every comparator.
   */
  @Test
  void anArrivalWithFewerTransfersThanEveryArrivalQualifies() {
    var subject = create(USE_ARRIVAL_TIME, NO_TIME_LIMIT);
    int arrivalTime = ALIGHT_TIME + EGRESS_DURATION;

    // An arrival with one transfer
    subject.add(stopArrival(ALIGHT_TIME, 2, 1000, 0), egress());

    // Later with as many transfers is dominated, later with fewer transfers is not
    assertFalse(subject.qualify(arrivalTime + 600, 1, 0, 0));
    assertTrue(subject.qualify(arrivalTime + 600, 0, 0, 0));

    // An arrival without transfers that is later: both are in the set
    subject.add(stopArrival(ALIGHT_TIME + 300, 1, 1000, 0), egress());
    assertEquals(2, subject.listPaths().size());

    // Without transfers, later than that arrival and earlier than it
    assertFalse(subject.qualify(arrivalTime + 600, 0, 0, 0));
    assertTrue(subject.qualify(arrivalTime + 200, 0, 0, 0));
  }

  /**
   * An arrival with a lower cost than every arrival accepted so far is dominated by none of them,
   * if the comparator compares the cost.
   */
  @Test
  void anArrivalWithALowerCostThanEveryArrivalQualifiesIfTheCostIsCompared() {
    int arrivalTime = ALIGHT_TIME + EGRESS_DURATION;
    var arrival = stopArrival(ALIGHT_TIME);
    int c1 = arrival.c1();

    var subject = create(USE_ARRIVAL_TIME, USE_C1, calculator(NO_TIME_LIMIT));
    subject.add(arrival, egress());

    // Later at the same cost is dominated, later at a lower cost is not
    assertFalse(subject.qualify(arrivalTime + 600, 0, c1, 0));
    assertTrue(subject.qualify(arrivalTime + 600, 0, c1 - 1, 0));
  }

  @Test
  void aLowerCostDoesNotCountIfTheCostIsNotCompared() {
    int arrivalTime = ALIGHT_TIME + EGRESS_DURATION;
    var arrival = stopArrival(ALIGHT_TIME);

    var subject = create(USE_ARRIVAL_TIME, NONE, calculator(NO_TIME_LIMIT));
    subject.add(arrival, egress());

    assertFalse(subject.qualify(arrivalTime + 600, 0, arrival.c1() - 1, 0));
  }

  static List<Arguments> timeAndCostConfigs() {
    var list = new ArrayList<Arguments>();
    for (var time : ParetoSetTime.values()) {
      for (var cost : ParetoSetCost.values()) {
        list.add(Arguments.of(time, cost));
      }
    }
    return list;
  }

  /**
   * {@code qualify} answers without the set for an arrival that is better than every arrival
   * accepted so far in one criterion. Its answer must be the one the comparator gives: an arrival
   * qualifies if it is better than each arrival in the set in at least one criterion. Random
   * arrivals with few distinct values are added in random iterations, and a random arrival is
   * tested after each. The values of the arrivals tested go below those of the arrivals added.
   */
  @ParameterizedTest(name = "{0}, {1}")
  @MethodSource("timeAndCostConfigs")
  void qualifyAnswersAsTheComparatorDoesForEachArrivalInTheSet(
    ParetoSetTime time,
    ParetoSetCost cost
  ) {
    var comparator = DestinationArrivalParetoSetComparators.<RaptorTripSchedule>paretoComparator(
      time,
      SearchDirection.FORWARD,
      cost,
      RELAX_C1,
      C2_DOMINANCE
    );
    var subject = init(
      new DestinationArrivalPaths<>(
        comparator,
        arrivalTimeIsCriterion(time, SearchDirection.FORWARD),
        cost.useC1(),
        calculator(NO_TIME_LIMIT),
        null,
        null,
        NO_SLACK,
        this::mapToPath,
        debugHandlerFactory(),
        RaptorTestConstants::stopIndexToName,
        subscriptions
      )
    );
    var random = new Random(time.ordinal() * 31 + cost.ordinal());
    var probe = DestinationArrival.<RaptorTripSchedule>createProbe();
    int nTrue = 0;
    int nFalse = 0;

    for (int i = 0; i < 2000; ++i) {
      int departureTime = ITERATION_DEPARTURE_TIME - 60 * random.nextInt(4);
      lifeCycle.setupIteration(departureTime);

      subject.add(
        stopArrival(
          ALIGHT_TIME + 60 * (2 + random.nextInt(5)),
          2 + random.nextInt(2),
          1200 + 100 * random.nextInt(5),
          random.nextInt(3)
        ),
        egress()
      );
      mappedArrivals.clear();
      subject.listPaths();

      int arrivalTime = ALIGHT_TIME + EGRESS_DURATION + 60 * random.nextInt(7) - 30;
      int transfers = random.nextInt(3);
      int c1 = 950 + 100 * random.nextInt(7);
      int c2 = random.nextInt(3);

      probe.setProbeValues(departureTime, arrivalTime, transfers, c1, c2);
      boolean expected = mappedArrivals
        .stream()
        .allMatch(it -> comparator.leftDominanceExist(probe, it));

      assertEquals(
        expected,
        subject.qualify(arrivalTime, transfers, c1, c2),
        "step " + i + ", arrival " + probe + ", set " + mappedArrivals
      );
      if (expected) {
        ++nTrue;
      } else {
        ++nFalse;
      }
    }
    // Both answers are given
    assertTrue(nTrue > 100, "true: " + nTrue);
    assertTrue(nFalse > 100, "false: " + nFalse);
  }

  @Test
  void qualifyUsesTheCurrentIterationDepartureTime() {
    var subject = create(USE_TIMETABLE, NO_TIME_LIMIT);
    int arrivalTime = ALIGHT_TIME + EGRESS_DURATION;

    lifeCycle.setupIteration(ITERATION_DEPARTURE_TIME);
    subject.add(stopArrival(ALIGHT_TIME), egress());

    // Same iteration and same values: not better
    assertFalse(subject.qualify(arrivalTime, 0, 0, 0));

    // An earlier iteration is worse when the criteria are equal, a later is better
    lifeCycle.setupIteration(ITERATION_DEPARTURE_TIME - 60);
    assertFalse(subject.qualify(arrivalTime, 0, 0, 0));
    lifeCycle.setupIteration(ITERATION_DEPARTURE_TIME + 60);
    assertTrue(subject.qualify(arrivalTime, 0, 0, 0));
  }

  @Test
  void pathsAreBuiltFromTheArrivalAndNotFromTheCurrentIteration() {
    var subject = create(USE_TIMETABLE, NO_TIME_LIMIT);

    lifeCycle.setupIteration(ITERATION_DEPARTURE_TIME);
    subject.add(stopArrival(ALIGHT_TIME), egress());
    lifeCycle.setupIteration(ITERATION_DEPARTURE_TIME - 60);

    assertEquals(1, subject.listPaths().size());
    assertEquals(
      ITERATION_DEPARTURE_TIME,
      mappedArrivals.getFirst().iterationDepartureTime(),
      "The iteration departure time must be taken from the arrival, not the worker state"
    );
  }

  /**
   * Raptor decorates egress paths with the time-penalty, so the penalty is part of the egress
   * duration, and thereby part of the destination arrival time. It must be counted only once.
   */
  @Test
  void forwardEgressTimePenaltyIsCountedOnce() {
    var subject = create(USE_ARRIVAL_TIME, NO_TIME_LIMIT);

    subject.add(stopArrival(ALIGHT_TIME), penalisedEgress(EGRESS_DURATION, TIME_PENALTY));
    subject.listPaths();

    assertEquals(
      ALIGHT_TIME + EGRESS_DURATION + TIME_PENALTY,
      mappedArrivals.getFirst().arrivalTime()
    );
  }

  @Test
  void forwardPenalisedEgressWinsWhenFasterThanPlainEgressIncludingThePenalty() {
    var subject = create(USE_ARRIVAL_TIME, NO_TIME_LIMIT);
    int arrivalWithPenalty = EGRESS_DURATION + TIME_PENALTY;

    // The plain egress is slower than the penalised egress including the penalty
    subject.add(stopArrival(ALIGHT_TIME), TestAccessEgress.walk(STOP, arrivalWithPenalty + 40));
    subject.add(stopArrival(ALIGHT_TIME), penalisedEgress(EGRESS_DURATION, TIME_PENALTY));
    var paths = subject.listPaths();

    assertEquals(1, paths.size());
    assertEquals(ALIGHT_TIME + arrivalWithPenalty, mappedArrivals.getFirst().arrivalTime());
    assertTrue(mappedArrivals.getFirst().egressPath().egress().hasTimePenalty());
  }

  @Test
  void reversePenalisedEgressLosesWhenSlowerThanPlainEgressIncludingThePenalty() {
    var subject = create(USE_DEPARTURE_TIME, RaptorTransitCalculator.testDummyCalculator(false));
    int durationWithPenalty = EGRESS_DURATION + TIME_PENALTY;

    // In a reverse search the egress is the forward access. A shorter total duration is better.
    subject.add(stopArrival(ALIGHT_TIME), penalisedEgress(EGRESS_DURATION, TIME_PENALTY));
    subject.add(stopArrival(ALIGHT_TIME), TestAccessEgress.walk(STOP, durationWithPenalty - 20));
    var paths = subject.listPaths();

    assertEquals(1, paths.size());
    assertEquals(ALIGHT_TIME - durationWithPenalty + 20, mappedArrivals.getFirst().arrivalTime());
    assertFalse(mappedArrivals.getFirst().egressPath().egress().hasTimePenalty());
  }

  /**
   * Two journeys with the same arrival time and duration, found in different iterations. The
   * departure time of the journey is the time-shifted departure, not the iteration departure time.
   */
  @Test
  void departureTimeIsTimeShiftedWhenTheCalculatorIsSet() {
    int boardSlack = 60;
    int accessDuration = 72;
    int boardTime = ITERATION_DEPARTURE_TIME + 900;
    var trip = TestTripSchedule.schedule()
      .pattern("L1", STOP, STOP + 1)
      .times(boardTime, boardTime + 600)
      .build();
    var slack = new TestSlack(boardSlack);
    var subject = create(
      USE_ARRIVAL_TIME,
      USE_C1,
      calculator(NO_TIME_LIMIT),
      new TimeShiftedDepartureTime<>(slack)
    );
    var access = FACTORY.createAccessStopArrival(
      ITERATION_DEPARTURE_TIME,
      TestAccessEgress.walk(STOP, accessDuration)
    );
    var transit = FACTORY.createTransitStopArrival(
      new PatternRideC1<>(access, 0, boardTime, ANY, ANY, ANY, trip),
      STOP,
      trip.arrival(1),
      access.c1() + 1000
    );

    subject.add(transit, egress());
    subject.listPaths();

    var arrival = mappedArrivals.getFirst();
    assertEquals(boardTime - boardSlack - accessDuration, arrival.departureTime());
    assertEquals(ITERATION_DEPARTURE_TIME, arrival.iterationDepartureTime());
  }

  @Test
  void forwardDepartureTimeModePrefersTheLaterIterationEvenIfItArrivesLater() {
    var subject = create(USE_DEPARTURE_TIME, NO_TIME_LIMIT);

    lifeCycle.setupIteration(ITERATION_DEPARTURE_TIME);
    subject.add(stopArrival(ALIGHT_TIME + 600), egress());
    // The earlier iteration arrives earlier, but departs earlier: not better in this mode
    lifeCycle.setupIteration(ITERATION_DEPARTURE_TIME - 60);
    subject.add(stopArrival(ALIGHT_TIME), egress());

    var paths = subject.listPaths();
    assertEquals(1, paths.size());
    assertEquals(ITERATION_DEPARTURE_TIME, mappedArrivals.getFirst().iterationDepartureTime());
  }

  @Test
  void forwardArrivalTimeModeWithCostDropsALaterJourneyWithTheSameDuration() {
    // Without a time-shifted departure calculator the iteration departure time is used as
    // departure time. The second journey departs and arrives one minute later: same duration
    var subject = create(USE_ARRIVAL_TIME, USE_C1, calculator(NO_TIME_LIMIT));

    lifeCycle.setupIteration(ITERATION_DEPARTURE_TIME);
    subject.add(stopArrival(ALIGHT_TIME + 60), egress());
    lifeCycle.setupIteration(ITERATION_DEPARTURE_TIME - 60);
    subject.add(stopArrival(ALIGHT_TIME), egress());

    // The earlier iteration arrives earlier, but the duration is the same
    assertEquals(1, subject.listPaths().size());
    assertEquals(ALIGHT_TIME + EGRESS_DURATION, mappedArrivals.getFirst().arrivalTime());
  }

  @Test
  void timetableKeepsALaterJourneyWithTheSameDuration() {
    var subject = create(USE_TIMETABLE, USE_C1, calculator(NO_TIME_LIMIT));

    lifeCycle.setupIteration(ITERATION_DEPARTURE_TIME);
    subject.add(stopArrival(ALIGHT_TIME + 60), egress());
    lifeCycle.setupIteration(ITERATION_DEPARTURE_TIME - 60);
    subject.add(stopArrival(ALIGHT_TIME), egress());

    assertEquals(2, subject.listPaths().size());
  }

  @Test
  void forwardArrivalTimeModeWithoutCostIgnoresTheDepartureTime() {
    var subject = create(USE_ARRIVAL_TIME, NO_TIME_LIMIT);

    lifeCycle.setupIteration(ITERATION_DEPARTURE_TIME);
    subject.add(stopArrival(ALIGHT_TIME + 600), egress());
    lifeCycle.setupIteration(ITERATION_DEPARTURE_TIME - 60);
    subject.add(stopArrival(ALIGHT_TIME), egress());

    var paths = subject.listPaths();
    assertEquals(1, paths.size());
    assertEquals(ITERATION_DEPARTURE_TIME - 60, mappedArrivals.getFirst().iterationDepartureTime());
  }

  @Test
  void accessTimePenaltyIsIncludedWhenComparingJourneysWithoutTransit() {
    var subject = create(USE_ARRIVAL_TIME, NO_TIME_LIMIT);

    // The real arrival time of the flex is earlier, but with the penalty the bus is better
    subject.add(stopArrival(ALIGHT_TIME), egress());
    subject.add(accessOnlyArrival(ACCESS_DURATION, TIME_PENALTY), egress());

    assertEquals(1, subject.listPaths().size());
    assertEquals(ALIGHT_TIME + EGRESS_DURATION, mappedArrivals.getFirst().arrivalTime());
  }

  /* private helpers */

  private static McStopArrival<RaptorTripSchedule> accessOnlyArrival(
    int duration,
    int timePenalty
  ) {
    return FACTORY.createAccessStopArrival(
      ITERATION_DEPARTURE_TIME,
      new AccessWithPenalty(TestAccessEgress.walk(STOP, duration).withTimePenalty(timePenalty))
    );
  }

  private static RaptorAccessEgress penalisedEgress(int duration, int timePenalty) {
    return new EgressWithPenalty(
      TestAccessEgress.walk(STOP, duration).withTimePenalty(timePenalty)
    );
  }

  private DestinationArrivalPaths<RaptorTripSchedule> create(
    ParetoSetTime time,
    int latestArrivalTime
  ) {
    return create(time, calculator(latestArrivalTime));
  }

  private DestinationArrivalPaths<RaptorTripSchedule> create(
    ParetoSetTime time,
    RaptorTransitCalculator<RaptorTripSchedule> calculator
  ) {
    return create(time, NONE, calculator);
  }

  private DestinationArrivalPaths<RaptorTripSchedule> create(
    ParetoSetTime time,
    ParetoSetCost cost,
    RaptorTransitCalculator<RaptorTripSchedule> calculator
  ) {
    return create(time, cost, calculator, null);
  }

  private DestinationArrivalPaths<RaptorTripSchedule> create(
    ParetoSetTime time,
    ParetoSetCost cost,
    RaptorTransitCalculator<RaptorTripSchedule> calculator,
    TimeShiftedDepartureTime<RaptorTripSchedule> departureTimeCalculator
  ) {
    var direction = calculator.searchForward() ? SearchDirection.FORWARD : SearchDirection.REVERSE;
    return init(
      new DestinationArrivalPaths<>(
        paretoComparator(time, direction, cost, RelaxFunction.NORMAL, null),
        arrivalTimeIsCriterion(time, direction),
        cost.useC1(),
        calculator,
        null,
        departureTimeCalculator,
        NO_SLACK,
        this::mapToPath,
        debugHandlerFactory(),
        RaptorTestConstants::stopIndexToName,
        subscriptions
      )
    );
  }

  /** The life-cycle publisher must be created after all subscribers are registered. */
  private DestinationArrivalPaths<RaptorTripSchedule> init(
    DestinationArrivalPaths<RaptorTripSchedule> subject
  ) {
    lifeCycle = new LifeCycleEventPublisher(subscriptions);
    lifeCycle.setupIteration(ITERATION_DEPARTURE_TIME);
    return subject;
  }

  private DebugHandlerFactory<RaptorTripSchedule> debugHandlerFactory() {
    var noDebug = new DebugRequest(List.of(), List.of(), 0, null, null, null, DebugLogger.noop());
    return new DebugHandlerFactory<>(noDebug, subscriptions);
  }

  private static ForwardRaptorTransitCalculator<RaptorTripSchedule> calculator(
    int latestArrivalTime
  ) {
    return new ForwardRaptorTransitCalculator<>(
      ITERATION_DEPARTURE_TIME,
      3600,
      latestArrivalTime,
      60
    );
  }

  private RaptorPath<RaptorTripSchedule> mapToPath(DestinationArrival<RaptorTripSchedule> a) {
    mappedArrivals.add(a);
    return new TestRaptorPath(
      a.iterationDepartureTime(),
      a.iterationDepartureTime(),
      a.arrivalTime(),
      a.numberOfTransfers(),
      a.c1(),
      a.c2()
    );
  }

  private static TestAccessEgress egress() {
    return TestAccessEgress.walk(STOP, EGRESS_DURATION);
  }

  /**
   * Create a transit stop arrival in the given round, with the given c1 and c2. It has one
   * transfer less than its round, when combined with an egress.
   */
  private static McStopArrival<RaptorTripSchedule> stopArrival(
    int alightTime,
    int round,
    int c1,
    int c2
  ) {
    McStopArrival<RaptorTripSchedule> arrival = FACTORY_C2.createAccessStopArrival(
      ITERATION_DEPARTURE_TIME,
      TestAccessEgress.walk(STOP, 72)
    );
    for (int r = 1; r <= round; ++r) {
      arrival = FACTORY_C2.createTransitStopArrival(
        new PatternRideC2<>(arrival, ANY, ANY, ANY, ANY, c2, ANY, null),
        STOP,
        alightTime,
        c1
      );
    }
    return arrival;
  }

  /** Create a transit stop arrival (round 1) - no transfers, when combined with an egress. */
  private static ArrivalView<RaptorTripSchedule> stopArrival(int alightTime) {
    var access = FACTORY.createAccessStopArrival(
      ITERATION_DEPARTURE_TIME,
      TestAccessEgress.walk(STOP, 72)
    );
    return FACTORY.createTransitStopArrival(
      new PatternRideC1<>(access, ANY, ANY, ANY, ANY, ANY, null),
      STOP,
      alightTime,
      access.c1() + 1000
    );
  }
}
