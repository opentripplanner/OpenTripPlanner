package org.opentripplanner.raptor.rangeraptor.multicriteria.arrivals;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.Supplier;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.opentripplanner.raptor._data.transit.TestTripSchedule;
import org.opentripplanner.raptor.api.model.DominanceFunction;
import org.opentripplanner.raptor.api.model.RelaxFunction;
import org.opentripplanner.raptor.rangeraptor.multicriteria.arrivals.stop.ArrivalParetoSetComparatorFactory;
import org.opentripplanner.raptor.rangeraptor.multicriteria.arrivals.stop.McStopArrival;
import org.opentripplanner.raptor.rangeraptor.multicriteria.arrivals.stop.TestStopArivalFactory;
import org.opentripplanner.raptor.util.paretoset.ParetoSet;
import org.opentripplanner.raptor.util.paretoset.ParetoSetEventListener;
import org.opentripplanner.utils.time.TimeUtils;

/**
 * The {@link StopArrivalParetoSet} must do exactly what a {@link ParetoSet} with a comparator of
 * the {@link ArrivalParetoSetComparatorFactory} does. This test adds the same random arrivals to
 * both, and compares the elements, the marker and the events after each arrival. The criteria have
 * few distinct values, so the arrivals often dominate each other or are equal.
 */
class StopArrivalParetoSetTest {

  private static final int DEPARTURE_TIME = TimeUtils.time("10:00");
  private static final int FIRST_ARRIVAL_TIME = TimeUtils.time("10:10");
  private static final DominanceFunction C2_DOMINANCE = (left, right) -> left < right;
  private static final RelaxFunction RELAX_C1 = v -> v + 2;
  private static final int N_SEQUENCES = 100;
  private static final int N_ARRIVALS = 60;

  static Stream<Arguments> testCases() {
    return Stream.of(false, true).flatMap(compareArrivedOnBoard ->
      Stream.of(
        Arguments.of("c1", ArrivalParetoSetComparatorFactory.ofCompareC1(), compareArrivedOnBoard),
        Arguments.of(
          "c1 and c2",
          ArrivalParetoSetComparatorFactory.ofCompareC1AndC2(C2_DOMINANCE),
          compareArrivedOnBoard
        ),
        Arguments.of(
          "c1 relaxed on c2 dominance",
          ArrivalParetoSetComparatorFactory.ofCompareC1RelaxedOnC2Dominance(RELAX_C1, C2_DOMINANCE),
          compareArrivedOnBoard
        )
      )
    );
  }

  @ParameterizedTest(name = "{0}, compare arrived on-board: {2}")
  @MethodSource("testCases")
  void doesTheSameAsParetoSet(
    String name,
    ArrivalParetoSetComparatorFactory<McStopArrival<TestTripSchedule>> comparatorFactory,
    boolean compareArrivedOnBoard
  ) {
    for (int seed = 0; seed < N_SEQUENCES; ++seed) {
      var random = new Random(seed);
      var ids = new IdentityHashMap<McStopArrival<TestTripSchedule>, Integer>();
      var expectedEvents = new EventLog(ids);
      var events = new EventLog(ids);

      var expected = ParetoSet.of(
        compareArrivedOnBoard
          ? comparatorFactory.compareArrivalTimeRoundCostAndOnBoardArrival()
          : comparatorFactory.compareArrivalTimeRoundAndCost(),
        expectedEvents
      );
      var subject = new StopArrivalParetoSet<TestTripSchedule>(
        comparatorFactory.compareCriteria(),
        compareArrivedOnBoard,
        events
      );

      for (int i = 0; i < N_ARRIVALS; ++i) {
        var arrival = randomArrival(random);
        ids.put(arrival, i);
        String step = "sequence " + seed + ", arrival " + i + " " + arrival;

        assertEquals(expected.add(arrival), subject.add(arrival), step);
        assertEquals(expectedEvents.events, events.events, step);
        assertEquals(ids(ids, expected.stream()), ids(ids, subject.stream()), step);
        assertEquals(expected.size(), subject.size(), step);
        assertEquals(expected.isEmpty(), subject.isEmpty(), step);
        assertEquals(expected.hasElementsAfterMarker(), subject.hasElementsAfterMarker(), step);
        assertEquals(
          ids(ids, StreamSupport.stream(expected.elementsAfterMarker().spliterator(), false)),
          ids(ids, StreamSupport.stream(subject.elementsAfterMarker().spliterator(), false)),
          step
        );

        if (random.nextInt(8) == 0) {
          expected.markAtEndOfSet();
          subject.markAtEndOfSet();
        }
      }
    }
  }

  /**
   * An arrival can be added as its criteria and a supplier of the arrival. The set must do the
   * same as with the arrival, and create the arrival only when it is added, or when it is rejected
   * and the listener is notified.
   */
  @ParameterizedTest(name = "{0}, compare arrived on-board: {2}")
  @MethodSource("testCases")
  void createsAnArrivalOnlyWhenItIsNeeded(
    String name,
    ArrivalParetoSetComparatorFactory<McStopArrival<TestTripSchedule>> comparatorFactory,
    boolean compareArrivedOnBoard
  ) {
    for (int seed = 0; seed < N_SEQUENCES; ++seed) {
      var random = new Random(seed);
      var ids = new IdentityHashMap<McStopArrival<TestTripSchedule>, Integer>();
      var expectedEvents = new EventLog(ids);
      var events = new EventLog(ids);
      var comparator = comparatorFactory.compareCriteria();

      var expected = new StopArrivalParetoSet<TestTripSchedule>(
        comparator,
        compareArrivedOnBoard,
        expectedEvents
      );
      var subject = new StopArrivalParetoSet<TestTripSchedule>(
        comparator,
        compareArrivedOnBoard,
        events
      );
      var subjectWithoutListener = new StopArrivalParetoSet<TestTripSchedule>(
        comparator,
        compareArrivedOnBoard,
        null
      );

      for (int i = 0; i < N_ARRIVALS; ++i) {
        var arrival = randomArrival(random);
        ids.put(arrival, i);
        String step = "sequence " + seed + ", arrival " + i + " " + arrival;
        int[] created = { 0 };
        Supplier<McStopArrival<TestTripSchedule>> supplier = () -> {
          ++created[0];
          return arrival;
        };

        boolean added = expected.add(arrival);

        // Added, or rejected with an event for the listener: created once
        assertEquals(added, add(subject, arrival, supplier), step);
        assertEquals(1, created[0], step);
        assertEquals(expectedEvents.events, events.events, step);
        assertEquals(ids(ids, expected.stream()), ids(ids, subject.stream()), step);

        // Without a listener a rejected arrival is not created
        created[0] = 0;
        assertEquals(added, add(subjectWithoutListener, arrival, supplier), step);
        assertEquals(added ? 1 : 0, created[0], step);
        assertEquals(ids(ids, expected.stream()), ids(ids, subjectWithoutListener.stream()), step);
        assertEquals(
          ids(ids, StreamSupport.stream(expected.elementsAfterMarker().spliterator(), false)),
          ids(
            ids,
            StreamSupport.stream(subjectWithoutListener.elementsAfterMarker().spliterator(), false)
          ),
          step
        );

        if (random.nextInt(8) == 0) {
          expected.markAtEndOfSet();
          subject.markAtEndOfSet();
          subjectWithoutListener.markAtEndOfSet();
        }
      }
    }
  }

  /**
   * An arrival can be added in two steps: ask for its position, then add it there. In between,
   * the caller may decide not to add it. The set must then be as if the arrival was never
   * offered: asking for a position may only change which element the set tries first.
   */
  @ParameterizedTest(name = "{0}, compare arrived on-board: {2}")
  @MethodSource("testCases")
  void addsAnArrivalAtItsPositionOrNotAtAll(
    String name,
    ArrivalParetoSetComparatorFactory<McStopArrival<TestTripSchedule>> comparatorFactory,
    boolean compareArrivedOnBoard
  ) {
    for (int seed = 0; seed < N_SEQUENCES; ++seed) {
      var random = new Random(seed);
      var ids = new IdentityHashMap<McStopArrival<TestTripSchedule>, Integer>();
      var comparator = comparatorFactory.compareCriteria();

      var expected = new StopArrivalParetoSet<TestTripSchedule>(
        comparator,
        compareArrivedOnBoard,
        null
      );
      var subject = new StopArrivalParetoSet<TestTripSchedule>(
        comparator,
        compareArrivedOnBoard,
        null
      );

      for (int i = 0; i < N_ARRIVALS; ++i) {
        var arrival = randomArrival(random);
        ids.put(arrival, i);
        String step = "sequence " + seed + ", arrival " + i + " " + arrival;
        boolean addIt = random.nextInt(4) != 0;

        int position = subject.positionOf(
          arrival.arrivalTime(),
          arrival.round(),
          arrival.c1(),
          arrival.c2(),
          arrival.arrivedOnBoard()
        );

        if (addIt) {
          boolean added = expected.add(arrival);
          assertEquals(added, position != StopArrivalParetoSet.REJECTED, step);
          if (added) {
            subject.addAt(
              position,
              arrival,
              arrival.arrivalTime(),
              arrival.round(),
              arrival.c1(),
              arrival.c2(),
              arrival.arrivedOnBoard()
            );
          }
        }
        assertEquals(ids(ids, expected.stream()), ids(ids, subject.stream()), step);
        assertEquals(
          ids(ids, StreamSupport.stream(expected.elementsAfterMarker().spliterator(), false)),
          ids(ids, StreamSupport.stream(subject.elementsAfterMarker().spliterator(), false)),
          step
        );

        if (random.nextInt(8) == 0) {
          expected.markAtEndOfSet();
          subject.markAtEndOfSet();
        }
      }
    }
  }

  /**
   * An arrival that the set says is dominated is rejected, at once and after any arrivals that
   * are added later: a set only gets better.
   */
  @ParameterizedTest(name = "{0}, compare arrived on-board: {2}")
  @MethodSource("testCases")
  void anArrivalThatIsDominatedStaysRejected(
    String name,
    ArrivalParetoSetComparatorFactory<McStopArrival<TestTripSchedule>> comparatorFactory,
    boolean compareArrivedOnBoard
  ) {
    for (int seed = 0; seed < N_SEQUENCES; ++seed) {
      var random = new Random(seed);
      var dominated = new ArrayList<McStopArrival<TestTripSchedule>>();
      var subject = new StopArrivalParetoSet<TestTripSchedule>(
        comparatorFactory.compareCriteria(),
        compareArrivedOnBoard,
        null
      );

      for (int i = 0; i < N_ARRIVALS; ++i) {
        var arrival = randomArrival(random);
        String step = "sequence " + seed + ", arrival " + i + " " + arrival;

        if (
          subject.isDominatedByGoodElement(
            arrival.arrivalTime(),
            arrival.round(),
            arrival.c1(),
            arrival.c2(),
            arrival.arrivedOnBoard()
          )
        ) {
          dominated.add(arrival);
        } else if (random.nextBoolean()) {
          subject.add(arrival);
        }

        for (var it : dominated) {
          assertEquals(
            StopArrivalParetoSet.REJECTED,
            subject.positionOf(it.arrivalTime(), it.round(), it.c1(), it.c2(), it.arrivedOnBoard()),
            step + ", dominated before: " + it
          );
        }
      }
    }
  }

  /**
   * An arrival that is not better than an expected arrival is rejected when the expected arrival
   * is added, and after any arrivals that are added later. The expected arrivals are added in
   * the order they were expected, some at a time.
   */
  @ParameterizedTest(name = "{0}, compare arrived on-board: {2}")
  @MethodSource("testCases")
  void anArrivalThatIsNotBetterThanAnExpectedOneIsRejected(
    String name,
    ArrivalParetoSetComparatorFactory<McStopArrival<TestTripSchedule>> comparatorFactory,
    boolean compareArrivedOnBoard
  ) {
    int nNotBetter = 0;

    for (int seed = 0; seed < N_SEQUENCES; ++seed) {
      var random = new Random(seed);
      var expected = new ArrayList<McStopArrival<TestTripSchedule>>();
      var notBetterThanExpected = new ArrayList<McStopArrival<TestTripSchedule>>();
      var rejected = new ArrayList<McStopArrival<TestTripSchedule>>();
      var subject = new StopArrivalParetoSet<TestTripSchedule>(
        comparatorFactory.compareCriteria(),
        compareArrivedOnBoard,
        null
      );

      for (int i = 0; i < N_ARRIVALS; ++i) {
        var arrival = randomArrival(random);
        String step = "sequence " + seed + ", arrival " + i + " " + arrival;

        if (
          subject.isNotBetterThanExpectedArrival(
            arrival.arrivalTime(),
            arrival.round(),
            arrival.c1(),
            arrival.c2()
          )
        ) {
          notBetterThanExpected.add(arrival);
          ++nNotBetter;
        } else {
          subject.expectArrival(arrival.arrivalTime(), arrival.round(), arrival.c1(), arrival.c2());
          expected.add(arrival);
        }

        if (random.nextInt(4) == 0) {
          expected.forEach(subject::add);
          expected.clear();
          rejected.addAll(notBetterThanExpected);
          notBetterThanExpected.clear();
        }

        for (var it : rejected) {
          assertEquals(
            StopArrivalParetoSet.REJECTED,
            subject.positionOf(it.arrivalTime(), it.round(), it.c1(), it.c2(), it.arrivedOnBoard()),
            step + ", not better than an expected arrival: " + it
          );
        }
      }
    }
    // A set that compares arrived-on-board expects no arrival
    assertEquals(compareArrivedOnBoard, nNotBetter == 0);
  }

  @Test
  void expectsAnArrivalUntilItIsForgotten() {
    var subject = new StopArrivalParetoSet<TestTripSchedule>(
      ArrivalParetoSetComparatorFactory.<McStopArrival<TestTripSchedule>>ofCompareC1AndC2(
        C2_DOMINANCE
      ).compareCriteria(),
      false,
      null
    );
    int time = FIRST_ARRIVAL_TIME;
    int round = 2;
    int c1 = 100;
    int c2 = 7;

    // Nothing is expected
    assertFalse(subject.isNotBetterThanExpectedArrival(time, round, c1, c2));

    subject.expectArrival(time, round, c1, c2);

    // The same, later, after more rounds, at a higher cost
    assertTrue(subject.isNotBetterThanExpectedArrival(time, round, c1, c2));
    assertTrue(subject.isNotBetterThanExpectedArrival(time + 1, round, c1, c2));
    assertTrue(subject.isNotBetterThanExpectedArrival(time, round + 1, c1, c2));
    assertTrue(subject.isNotBetterThanExpectedArrival(time, round, c1 + 1, c2));
    assertTrue(subject.isNotBetterThanExpectedArrival(time + 1, round + 1, c1 + 1, c2));

    // Better in one criterion, or with another c2
    assertFalse(subject.isNotBetterThanExpectedArrival(time - 1, round + 1, c1 + 1, c2));
    assertFalse(subject.isNotBetterThanExpectedArrival(time + 1, round - 1, c1 + 1, c2));
    assertFalse(subject.isNotBetterThanExpectedArrival(time + 1, round + 1, c1 - 1, c2));
    assertFalse(subject.isNotBetterThanExpectedArrival(time + 1, round + 1, c1 + 1, c2 - 1));
    assertFalse(subject.isNotBetterThanExpectedArrival(time + 1, round + 1, c1 + 1, c2 + 1));

    // The arrival that was expected last is the one that is kept
    subject.expectArrival(time - 60, round, c1 + 50, c2);
    assertFalse(subject.isNotBetterThanExpectedArrival(time, round, c1, c2));
    assertTrue(subject.isNotBetterThanExpectedArrival(time, round, c1 + 50, c2));

    subject.forgetExpectedArrival();
    assertFalse(subject.isNotBetterThanExpectedArrival(time, round, c1 + 50, c2));
  }

  /**
   * A listener must be told of every arrival that is rejected, and an arrival that arrived
   * on-board is better than an expected one that did not.
   */
  @Test
  void aSetWithAListenerOrTheArrivedOnBoardCriterionExpectsNoArrival() {
    var comparator = ArrivalParetoSetComparatorFactory.<
      McStopArrival<TestTripSchedule>
    >ofCompareC1().compareCriteria();
    var withListener = new StopArrivalParetoSet<TestTripSchedule>(
      comparator,
      false,
      new EventLog(new IdentityHashMap<>())
    );
    var withArrivedOnBoard = new StopArrivalParetoSet<TestTripSchedule>(comparator, true, null);

    withListener.expectArrival(FIRST_ARRIVAL_TIME, 1, 100, 0);
    withArrivedOnBoard.expectArrival(FIRST_ARRIVAL_TIME, 1, 100, 0);

    assertFalse(withListener.isNotBetterThanExpectedArrival(FIRST_ARRIVAL_TIME + 60, 1, 200, 0));
    assertFalse(
      withArrivedOnBoard.isNotBetterThanExpectedArrival(FIRST_ARRIVAL_TIME + 60, 1, 200, 0)
    );
  }

  private static boolean add(
    StopArrivalParetoSet<TestTripSchedule> set,
    McStopArrival<TestTripSchedule> arrival,
    Supplier<McStopArrival<TestTripSchedule>> supplier
  ) {
    return set.add(
      arrival.arrivalTime(),
      arrival.round(),
      arrival.c1(),
      arrival.c2(),
      arrival.arrivedOnBoard(),
      supplier
    );
  }

  private static McStopArrival<TestTripSchedule> randomArrival(Random random) {
    return TestStopArivalFactory.arrivalPath(
      DEPARTURE_TIME,
      FIRST_ARRIVAL_TIME + 60 * random.nextInt(4),
      1 + random.nextInt(3),
      100 + random.nextInt(5),
      1 + random.nextInt(3),
      random.nextBoolean()
    );
  }

  private static List<Integer> ids(
    Map<McStopArrival<TestTripSchedule>, Integer> ids,
    Stream<McStopArrival<TestTripSchedule>> arrivals
  ) {
    return arrivals.map(ids::get).toList();
  }

  /** The events of a set, with each arrival as the number it was added as. */
  private static class EventLog implements ParetoSetEventListener<McStopArrival<TestTripSchedule>> {

    private final Map<McStopArrival<TestTripSchedule>, Integer> ids;
    private final List<String> events = new ArrayList<>();

    EventLog(Map<McStopArrival<TestTripSchedule>, Integer> ids) {
      this.ids = ids;
    }

    @Override
    public void notifyElementAccepted(McStopArrival<TestTripSchedule> newElement) {
      events.add("accepted " + ids.get(newElement));
    }

    @Override
    public void notifyElementDropped(
      McStopArrival<TestTripSchedule> element,
      McStopArrival<TestTripSchedule> droppedByElement
    ) {
      events.add("dropped " + ids.get(element) + " by " + ids.get(droppedByElement));
    }

    @Override
    public void notifyElementRejected(
      McStopArrival<TestTripSchedule> element,
      McStopArrival<TestTripSchedule> rejectedByElement
    ) {
      events.add("rejected " + ids.get(element) + " by " + ids.get(rejectedByElement));
    }
  }
}
