package org.opentripplanner.raptor.rangeraptor.multicriteria;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.carrotsearch.hppc.IntHashSet;
import com.carrotsearch.hppc.IntObjectHashMap;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.opentripplanner.raptor._data.transit.TestAccessEgress;
import org.opentripplanner.raptor._data.transit.TestTransfer;
import org.opentripplanner.raptor._data.transit.TestTripPattern;
import org.opentripplanner.raptor._data.transit.TestTripSchedule;
import org.opentripplanner.raptor.api.debug.DebugLogger;
import org.opentripplanner.raptor.api.model.RelaxFunction;
import org.opentripplanner.raptor.api.request.DebugRequest;
import org.opentripplanner.raptor.api.view.PathLegType;
import org.opentripplanner.raptor.rangeraptor.debug.DebugHandlerFactory;
import org.opentripplanner.raptor.rangeraptor.destination.DestinationArrivalParetoSetComparators;
import org.opentripplanner.raptor.rangeraptor.destination.DestinationArrivalPaths;
import org.opentripplanner.raptor.rangeraptor.internalapi.HeuristicAtStop;
import org.opentripplanner.raptor.rangeraptor.internalapi.Heuristics;
import org.opentripplanner.raptor.rangeraptor.internalapi.ParetoSetCost;
import org.opentripplanner.raptor.rangeraptor.internalapi.ParetoSetTime;
import org.opentripplanner.raptor.rangeraptor.internalapi.SlackProvider;
import org.opentripplanner.raptor.rangeraptor.lifecycle.LifeCycleEventPublisher;
import org.opentripplanner.raptor.rangeraptor.lifecycle.LifeCycleSubscriptions;
import org.opentripplanner.raptor.rangeraptor.multicriteria.arrivals.McStopArrivals;
import org.opentripplanner.raptor.rangeraptor.multicriteria.arrivals.stop.ArrivalParetoSetComparatorFactory;
import org.opentripplanner.raptor.rangeraptor.multicriteria.arrivals.stop.McStopArrival;
import org.opentripplanner.raptor.rangeraptor.multicriteria.arrivals.stop.McStopArrivalFactory;
import org.opentripplanner.raptor.rangeraptor.multicriteria.arrivals.stop.StopArrivalFactoryC1;
import org.opentripplanner.raptor.rangeraptor.multicriteria.arrivals.stop.StopArrivalFactoryC2;
import org.opentripplanner.raptor.rangeraptor.multicriteria.heuristic.HeuristicsProvider;
import org.opentripplanner.raptor.rangeraptor.multicriteria.ride.AbstractPatternRide;
import org.opentripplanner.raptor.rangeraptor.multicriteria.ride.PatternRideC1;
import org.opentripplanner.raptor.rangeraptor.multicriteria.ride.PatternRideC2;
import org.opentripplanner.raptor.rangeraptor.transit.ForwardRaptorTransitCalculator;
import org.opentripplanner.raptor.spi.RaptorConstants;
import org.opentripplanner.raptor.spi.SearchDirection;
import org.opentripplanner.utils.time.TimeUtils;

class StopArrivalCandidatesTest {

  private static final int STOP_A = 7;
  private static final int STOP_B = 4;
  private static final int STOP_C = 12;
  private static final int N_STOPS = 20;
  private static final int ANY = 17543;
  private static final int ORIGIN_DEPARTURE_TIME = TimeUtils.time("10:00");
  private static final int TRANSIT_ARRIVAL_TIME = TimeUtils.time("10:11");
  private static final int TRANSIT_C1 = 63000;
  private static final int RIDE_C2 = 5;
  private static final int TRANSFER_DURATION = 30;
  private static final TestAccessEgress ACCESS = TestAccessEgress.walk(STOP_A, 30);
  private static final TestTransfer TRANSFER = TestTransfer.transfer(STOP_C, TRANSFER_DURATION);

  private static final TestTripSchedule TRIP = TestTripSchedule.schedule("10:03 10:10")
    .pattern(TestTripPattern.pattern("Line A", STOP_A, STOP_B))
    .build();

  private static final HeuristicsProvider<TestTripSchedule> HEURISTICS = new HeuristicsProvider<>();

  static List<Arguments> factories() {
    return List.of(
      Arguments.of("c1", new StopArrivalFactoryC1<TestTripSchedule>()),
      Arguments.of("c1 and c2", new StopArrivalFactoryC2<TestTripSchedule>())
    );
  }

  /**
   * The values of a candidate are used to accept or reject the arrival before it is created, so
   * they must be the values of the arrival created.
   */
  @ParameterizedTest(name = "{0}")
  @MethodSource("factories")
  void theValuesOfACandidateAreThoseOfTheArrivalCreated(
    String name,
    McStopArrivalFactory<TestTripSchedule> factory
  ) {
    var access = factory.createAccessStopArrival(ORIGIN_DEPARTURE_TIME, ACCESS);
    var ride = ride(factory, access);
    var transit = factory.createTransitStopArrival(ride, STOP_B, TRANSIT_ARRIVAL_TIME, TRANSIT_C1);
    int transferArrivalTime = TRANSIT_ARRIVAL_TIME + TRANSFER_DURATION;

    // An arrival by transit, not created yet, after an arrival that exists
    var transitArrivals = StopArrivalCandidates.ofTransitArrivals(
      factory,
      HEURISTICS,
      stopArrivals()
    );
    transitArrivals.addArrival(access);
    transitArrivals.addTransitArrival(ride, STOP_B, TRANSIT_ARRIVAL_TIME, TRANSIT_C1);

    assertEquals(2, transitArrivals.size());
    assertSame(access, transitArrivals.arrival(0));
    assertNull(transitArrivals.arrival(1));
    var transitCreated = transitArrivals.createArrival(1);
    assertEquals(PathLegType.TRANSIT, transitCreated.arrivedBy());
    assertSame(access, transitCreated.previous());
    assertEquals(TRANSIT_ARRIVAL_TIME, transitCreated.arrivalTime());
    assertEquals(TRANSIT_C1, transitCreated.c1());
    assertEquals(transit.c2(), transitCreated.c2());
    assertValuesAreThoseOf(transitCreated, transitArrivals, 1);

    // An arrival by transfer, not created yet, before an arrival that exists
    var transferArrivals = StopArrivalCandidates.ofTransferArrivals(
      factory,
      HEURISTICS,
      stopArrivals()
    );
    transferArrivals.addTransferArrival(transit, TRANSFER, transferArrivalTime);
    transferArrivals.addArrival(access);

    assertEquals(2, transferArrivals.size());
    assertNull(transferArrivals.arrival(0));
    var transferCreated = transferArrivals.createArrival(0);
    assertEquals(PathLegType.TRANSFER, transferCreated.arrivedBy());
    assertSame(transit, transferCreated.previous());
    assertSame(TRANSFER, transferCreated.transfer());
    assertEquals(transferArrivalTime, transferCreated.arrivalTime());
    assertValuesAreThoseOf(transferCreated, transferArrivals, 0);
    assertSame(access, transferArrivals.arrival(1));
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("factories")
  void growsAndIsEmptyAfterClear(String name, McStopArrivalFactory<TestTripSchedule> factory) {
    var subject = StopArrivalCandidates.ofTransitArrivals(factory, HEURISTICS, stopArrivals());
    var access = factory.createAccessStopArrival(ORIGIN_DEPARTURE_TIME, ACCESS);
    var ride = ride(factory, access);
    int n = 1000;

    // Each candidate is earlier than the one before, at a higher cost: all are kept
    for (int i = 0; i < n; ++i) {
      subject.addTransitArrival(ride, STOP_B, TRANSIT_ARRIVAL_TIME - i, TRANSIT_C1 + i);
    }
    assertEquals(n, subject.size());
    for (int i = 0; i < n; ++i) {
      assertEquals(STOP_B, subject.stop(i));
      assertEquals(TRANSIT_ARRIVAL_TIME - i, subject.arrivalTime(i));
      assertEquals(TRANSIT_C1 + i, subject.c1(i));
      assertValuesAreThoseOf(subject.createArrival(i), subject, i);
    }

    subject.clear();
    assertEquals(0, subject.size());

    subject.addArrival(access);
    assertEquals(1, subject.size());
    assertSame(access, subject.arrival(0));
  }

  /**
   * A candidate that an arrival at its stop dominates is rejected when the list is committed, so
   * it is not kept in the list. A candidate that is not dominated is kept.
   */
  @ParameterizedTest(name = "{0}")
  @MethodSource("factories")
  void aCandidateItsStopRejectsIsNotKept(
    String name,
    McStopArrivalFactory<TestTripSchedule> factory
  ) {
    var stopArrivals = stopArrivals();
    var access = factory.createAccessStopArrival(ORIGIN_DEPARTURE_TIME, ACCESS);
    var ride = ride(factory, access);

    // The stop has an arrival, and has rejected an arrival that is later and costs more
    stopArrivals.addStopArrival(
      factory.createTransitStopArrival(ride, STOP_B, TRANSIT_ARRIVAL_TIME, TRANSIT_C1)
    );
    stopArrivals.addStopArrival(
      factory.createTransitStopArrival(ride, STOP_B, TRANSIT_ARRIVAL_TIME + 60, TRANSIT_C1 + 100)
    );

    var subject = StopArrivalCandidates.ofTransitArrivals(factory, HEURISTICS, stopArrivals);

    // Later than the arrival of the stop, at a higher cost
    subject.addTransitArrival(ride, STOP_B, TRANSIT_ARRIVAL_TIME + 120, TRANSIT_C1 + 200);
    assertEquals(0, subject.size());

    // Earlier than the arrival of the stop
    subject.addTransitArrival(ride, STOP_B, TRANSIT_ARRIVAL_TIME - 60, TRANSIT_C1 + 200);
    assertEquals(1, subject.size());

    // At a stop without arrivals
    subject.addTransitArrival(ride, STOP_A, TRANSIT_ARRIVAL_TIME + 120, TRANSIT_C1 + 200);
    assertEquals(2, subject.size());
  }

  /**
   * The stop of a candidate that is kept expects it as an arrival. A candidate for the same stop
   * that is not better in any criterion is rejected when it is committed after the expected one,
   * so it is not kept in the list. A candidate that is better in a criterion is kept.
   */
  @ParameterizedTest(name = "{0}")
  @MethodSource("factories")
  void aCandidateThatIsNotBetterThanAKeptOneIsNotKept(
    String name,
    McStopArrivalFactory<TestTripSchedule> factory
  ) {
    var stopArrivals = stopArrivals();
    var access = factory.createAccessStopArrival(ORIGIN_DEPARTURE_TIME, ACCESS);
    var ride = ride(factory, access);
    var subject = StopArrivalCandidates.ofTransitArrivals(factory, HEURISTICS, stopArrivals);

    subject.addTransitArrival(ride, STOP_C, TRANSIT_ARRIVAL_TIME, TRANSIT_C1);
    assertEquals(1, subject.size());

    // The same, later, and at a higher cost
    subject.addTransitArrival(ride, STOP_C, TRANSIT_ARRIVAL_TIME, TRANSIT_C1);
    subject.addTransitArrival(ride, STOP_C, TRANSIT_ARRIVAL_TIME + 60, TRANSIT_C1);
    subject.addTransitArrival(ride, STOP_C, TRANSIT_ARRIVAL_TIME, TRANSIT_C1 + 100);
    assertEquals(1, subject.size());

    // At another stop
    subject.addTransitArrival(ride, STOP_B, TRANSIT_ARRIVAL_TIME + 60, TRANSIT_C1 + 100);
    assertEquals(2, subject.size());

    // Earlier, at a higher cost: kept, and the arrival the stop expects from now on
    subject.addTransitArrival(ride, STOP_C, TRANSIT_ARRIVAL_TIME - 60, TRANSIT_C1 + 100);
    assertEquals(3, subject.size());
    subject.addTransitArrival(ride, STOP_C, TRANSIT_ARRIVAL_TIME - 60, TRANSIT_C1 + 200);
    assertEquals(3, subject.size());

    subject.commit();
    assertEquals(0, subject.size());
    assertTrue(stopArrivals.reached(STOP_C));

    // The stop still expects it after the commit: an arrival by transfer to the stop is not
    // kept if it is not better, and is kept if it is earlier
    var transit = factory.createTransitStopArrival(
      ride,
      STOP_B,
      TRANSIT_ARRIVAL_TIME,
      TRANSIT_C1 + 100
    );
    var transfers = StopArrivalCandidates.ofTransferArrivals(factory, HEURISTICS, stopArrivals);

    transfers.addTransferArrival(transit, TRANSFER, TRANSIT_ARRIVAL_TIME - 60);
    assertEquals(0, transfers.size());
    transfers.addTransferArrival(transit, TRANSFER, TRANSIT_ARRIVAL_TIME - 120);
    assertEquals(1, transfers.size());
  }

  /**
   * The first test of a candidate can be made before it is added: a candidate that is not better
   * than the arrival its stop expects is one that the list does not keep.
   */
  @ParameterizedTest(name = "{0}")
  @MethodSource("factories")
  void theFirstTestOfACandidateIsTheArrivalItsStopExpects(
    String name,
    McStopArrivalFactory<TestTripSchedule> factory
  ) {
    var stopArrivals = stopArrivals();
    var access = factory.createAccessStopArrival(ORIGIN_DEPARTURE_TIME, ACCESS);
    var ride = ride(factory, access);
    var transit = factory.createTransitStopArrival(ride, STOP_B, TRANSIT_ARRIVAL_TIME, TRANSIT_C1);
    var subject = StopArrivalCandidates.ofTransitArrivals(factory, HEURISTICS, stopArrivals);
    var transfers = StopArrivalCandidates.ofTransferArrivals(factory, HEURISTICS, stopArrivals);
    int time = TRANSIT_ARRIVAL_TIME;

    // No stop expects an arrival
    assertFalse(subject.isTransitArrivalNotBetterThanExpected(ride, STOP_C, time, TRANSIT_C1));
    assertFalse(transfers.isTransferArrivalNotBetterThanExpected(transit, TRANSFER, time));

    subject.addTransitArrival(ride, STOP_C, time, TRANSIT_C1);
    assertEquals(1, subject.size());

    // The same, later, and at a higher cost: not better, and not kept
    assertTrue(subject.isTransitArrivalNotBetterThanExpected(ride, STOP_C, time, TRANSIT_C1));
    assertTrue(subject.isTransitArrivalNotBetterThanExpected(ride, STOP_C, time + 60, TRANSIT_C1));
    assertTrue(subject.isTransitArrivalNotBetterThanExpected(ride, STOP_C, time, TRANSIT_C1 + 1));
    subject.addTransitArrival(ride, STOP_C, time + 60, TRANSIT_C1 + 1);
    assertEquals(1, subject.size());

    // Earlier, at a lower cost, at another stop: these may be kept
    assertFalse(subject.isTransitArrivalNotBetterThanExpected(ride, STOP_C, time - 1, TRANSIT_C1));
    assertFalse(subject.isTransitArrivalNotBetterThanExpected(ride, STOP_C, time, TRANSIT_C1 - 1));
    assertFalse(subject.isTransitArrivalNotBetterThanExpected(ride, STOP_B, time, TRANSIT_C1));

    // An arrival by transfer to the stop: the cost of the transfer is added to that of the
    // arrival it continues from
    assertTrue(transfers.isTransferArrivalNotBetterThanExpected(transit, TRANSFER, time));
    assertTrue(transfers.isTransferArrivalNotBetterThanExpected(transit, TRANSFER, time + 60));
    assertFalse(transfers.isTransferArrivalNotBetterThanExpected(transit, TRANSFER, time - 1));
    transfers.addTransferArrival(transit, TRANSFER, time);
    assertEquals(0, transfers.size());
    transfers.addTransferArrival(transit, TRANSFER, time - 1);
    assertEquals(1, transfers.size());
  }

  /**
   * The candidates of a list that is cleared are not added to the stop arrivals, so their stops
   * do not expect them any more.
   */
  @ParameterizedTest(name = "{0}")
  @MethodSource("factories")
  void aCandidateThatIsDroppedIsNotExpected(
    String name,
    McStopArrivalFactory<TestTripSchedule> factory
  ) {
    var access = factory.createAccessStopArrival(ORIGIN_DEPARTURE_TIME, ACCESS);
    var ride = ride(factory, access);
    var subject = StopArrivalCandidates.ofTransitArrivals(factory, HEURISTICS, stopArrivals());

    subject.addArrival(access);
    subject.addTransitArrival(ride, STOP_B, TRANSIT_ARRIVAL_TIME, TRANSIT_C1);
    subject.addTransitArrival(ride, STOP_B, TRANSIT_ARRIVAL_TIME + 60, TRANSIT_C1 + 100);
    assertEquals(2, subject.size());

    subject.clear();

    subject.addTransitArrival(ride, STOP_B, TRANSIT_ARRIVAL_TIME + 60, TRANSIT_C1 + 100);
    assertEquals(1, subject.size());
  }

  /**
   * A candidate that the heuristics reject when it is found is not kept. A candidate that passes
   * them is kept, and is tested again at the commit if a destination arrival was added in
   * between: then it may no longer pass, and its stop does not expect it any more.
   */
  @Test
  void aCandidateTheHeuristicsRejectIsNotKept() {
    var factory = new StopArrivalFactoryC1<TestTripSchedule>();
    var subscriptions = new LifeCycleSubscriptions();
    var debugHandlerFactory = new DebugHandlerFactory<TestTripSchedule>(NO_DEBUG, subscriptions);
    var paths = new DestinationArrivalPaths<TestTripSchedule>(
      DestinationArrivalParetoSetComparators.paretoComparator(
        ParetoSetTime.USE_ARRIVAL_TIME,
        SearchDirection.FORWARD,
        ParetoSetCost.NONE,
        RelaxFunction.NORMAL,
        null
      ),
      true,
      false,
      new ForwardRaptorTransitCalculator<>(
        ORIGIN_DEPARTURE_TIME,
        60,
        RaptorConstants.TIME_NOT_SET,
        60
      ),
      null,
      null,
      NO_SLACK,
      _ -> {
        throw new UnsupportedOperationException();
      },
      debugHandlerFactory,
      stop -> "Stop " + stop,
      subscriptions
    );
    var heuristics = new HeuristicsProvider<>(
      TEN_MINUTES_FROM_EVERY_STOP,
      paths,
      subscriptions,
      debugHandlerFactory
    );
    var lifeCycle = new LifeCycleEventPublisher(subscriptions);
    lifeCycle.setupIteration(ORIGIN_DEPARTURE_TIME);
    lifeCycle.prepareForNextRound(1);

    var stopArrivals = stopArrivals();
    var access = factory.createAccessStopArrival(ORIGIN_DEPARTURE_TIME, ACCESS);
    var ride = ride(factory, access);
    var subject = StopArrivalCandidates.ofTransitArrivals(factory, heuristics, stopArrivals);

    // The destination is not reached yet: the heuristics reject nothing
    subject.addTransitArrival(ride, STOP_B, TRANSIT_ARRIVAL_TIME, TRANSIT_C1);
    assertEquals(1, subject.size());

    // The destination is reached one minute after the arrival at stop B, which is ten minutes
    // from the destination
    paths.add(
      factory.createTransitStopArrival(ride, STOP_C, TRANSIT_ARRIVAL_TIME, TRANSIT_C1),
      TestAccessEgress.walk(STOP_C, 60)
    );
    assertFalse(paths.isEmpty());

    // An arrival that can not reach the destination before that is not kept
    subject.addTransitArrival(ride, STOP_A, TRANSIT_ARRIVAL_TIME + 10, TRANSIT_C1);
    assertEquals(1, subject.size());

    // Stop B expects the arrival that was kept: it rejects one that is later
    int round = subject.round(0);
    int c2 = subject.c2(0);
    assertTrue(
      stopArrivals.isRejected(STOP_B, TRANSIT_ARRIVAL_TIME + 10, round, TRANSIT_C1, c2, true)
    );

    // The arrival that was kept before the destination was reached is rejected at the commit,
    // and stop B expects it no more
    subject.commit();
    assertEquals(0, subject.size());
    assertFalse(stopArrivals.reached(STOP_B));
    assertFalse(
      stopArrivals.isRejected(STOP_B, TRANSIT_ARRIVAL_TIME + 10, round, TRANSIT_C1, c2, true)
    );

    // An arrival that can reach the destination earlier is kept, and accepted at the commit
    subject.addTransitArrival(ride, STOP_A, TRANSIT_ARRIVAL_TIME - 700, TRANSIT_C1);
    assertEquals(1, subject.size());
    subject.commit();
    assertTrue(stopArrivals.reached(STOP_A));
  }

  private static final DebugRequest NO_DEBUG = new DebugRequest(
    List.of(),
    List.of(),
    0,
    null,
    null,
    null,
    DebugLogger.noop()
  );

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

  /** Every stop is ten minutes and no transfer from the destination, at no cost. */
  private static final Heuristics TEN_MINUTES_FROM_EVERY_STOP = new Heuristics() {
    @Override
    public HeuristicAtStop createHeuristicAtStop(int stop) {
      return new HeuristicAtStop(600, 0, 0);
    }

    @Override
    public int size() {
      return N_STOPS;
    }

    @Override
    public int[] bestTravelDurationToIntArray(int unreached) {
      throw new UnsupportedOperationException();
    }

    @Override
    public int[] bestNumOfTransfersToIntArray(int unreached) {
      throw new UnsupportedOperationException();
    }

    @Override
    public int[] bestGeneralizedCostToIntArray(int unreached) {
      throw new UnsupportedOperationException();
    }

    @Override
    public int bestOverallJourneyTravelDuration() {
      throw new UnsupportedOperationException();
    }

    @Override
    public int bestOverallJourneyNumOfTransfers() {
      throw new UnsupportedOperationException();
    }

    @Override
    public int minWaitTimeForJourneysReachingDestination() {
      throw new UnsupportedOperationException();
    }
  };

  /** Stop arrivals without any arrival: they reject no candidate that is added to a list. */
  private static McStopArrivals<TestTripSchedule> stopArrivals() {
    return new McStopArrivals<>(
      N_STOPS,
      new IntHashSet(),
      new IntObjectHashMap<>(),
      ArrivalParetoSetComparatorFactory.ofCompareC1(),
      new DebugHandlerFactory<>(NO_DEBUG, new LifeCycleSubscriptions())
    );
  }

  private static void assertValuesAreThoseOf(
    McStopArrival<TestTripSchedule> arrival,
    StopArrivalCandidates<TestTripSchedule> subject,
    int index
  ) {
    assertEquals(arrival.stop(), subject.stop(index));
    assertEquals(arrival.arrivalTime(), subject.arrivalTime(index));
    assertEquals(arrival.round(), subject.round(index));
    assertEquals(arrival.c1(), subject.c1(index));
    assertEquals(arrival.c2(), subject.c2(index));
    assertEquals(arrival.arrivedOnBoard(), subject.arrivedOnBoard());
  }

  private static AbstractPatternRide<TestTripSchedule> ride(
    McStopArrivalFactory<TestTripSchedule> factory,
    McStopArrival<TestTripSchedule> prevArrival
  ) {
    if (factory instanceof StopArrivalFactoryC2) {
      return new PatternRideC2<>(
        prevArrival,
        0,
        TRIP.departure(0),
        ANY,
        ANY,
        RIDE_C2,
        TRIP.tripSortIndex(),
        TRIP
      );
    }
    return new PatternRideC1<>(
      prevArrival,
      0,
      TRIP.departure(0),
      ANY,
      ANY,
      TRIP.tripSortIndex(),
      TRIP
    );
  }
}
