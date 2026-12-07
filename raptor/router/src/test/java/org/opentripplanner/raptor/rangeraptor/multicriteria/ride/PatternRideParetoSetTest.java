package org.opentripplanner.raptor.rangeraptor.multicriteria.ride;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.opentripplanner.raptor._data.transit.TestTripSchedule;
import org.opentripplanner.raptor.api.model.DominanceFunction;
import org.opentripplanner.raptor.api.model.RelaxFunction;
import org.opentripplanner.raptor.util.paretoset.ParetoComparator;
import org.opentripplanner.raptor.util.paretoset.ParetoSet;
import org.opentripplanner.raptor.util.paretoset.ParetoSetEventListener;

/**
 * The {@link PatternRideParetoSet} must do exactly what a {@link ParetoSet} with the comparator of
 * the rides does. This test adds the same random rides to both, and compares the elements and the
 * events after each ride. The criteria have few distinct values, so the rides often dominate each
 * other or are equal.
 */
class PatternRideParetoSetTest {

  private static final DominanceFunction C2_DOMINANCE = (left, right) -> left < right;
  private static final RelaxFunction RELAX_C1 = v -> v + 2;
  private static final int N_SEQUENCES = 100;
  private static final int N_RIDES = 60;

  static Stream<Arguments> testCases() {
    return Stream.of(
      Arguments.of(
        "c1",
        PatternRideC1.<TestTripSchedule>paretoComparatorRelativeCost(),
        PatternRideC1.compareRelativeCost(),
        false
      ),
      Arguments.of(
        "c1 relaxed if c2 is optimal",
        PatternRideC2.<TestTripSchedule>comparatorRelaxedC1IfC2IsOptimal(RELAX_C1, C2_DOMINANCE),
        PatternRideC2.compareRelaxedC1IfC2IsOptimal(RELAX_C1, C2_DOMINANCE),
        true
      )
    );
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("testCases")
  <R extends AbstractPatternRide<TestTripSchedule>> void doesTheSameAsParetoSet(
    String name,
    ParetoComparator<R> rideComparator,
    PatternRideCriteriaComparator criteriaComparator,
    boolean withC2
  ) {
    for (int seed = 0; seed < N_SEQUENCES; ++seed) {
      var random = new Random(seed);
      var ids = new IdentityHashMap<AbstractPatternRide<?>, Integer>();
      var expectedEvents = new EventLog(ids);
      var events = new EventLog(ids);

      var expected = ParetoSet.of(rideComparator, expectedEvents);
      var subject = new PatternRideParetoSet<R>(criteriaComparator, events);

      for (int i = 0; i < N_RIDES; ++i) {
        R ride = randomRide(random, withC2);
        ids.put(ride, i);
        String step = "sequence " + seed + ", ride " + i;

        assertEquals(expected.add(ride), subject.add(ride), step);
        assertEquals(expectedEvents.events, events.events, step);
        assertEquals(ids(ids, expected.stream()), ids(ids, subject.stream()), step);
        assertEquals(expected.size(), subject.size(), step);
        assertEquals(expected.isEmpty(), subject.isEmpty(), step);

        if (random.nextInt(16) == 0) {
          expected.clear();
          subject.clear();
        }
      }
    }
  }

  /**
   * A ride can be added in two steps: ask for its position with its criteria, then create it and
   * add it there. The set must do the same as with the ride, and the ride is only needed when it
   * is added, or when it is rejected and the set has a listener.
   */
  @ParameterizedTest(name = "{0}")
  @MethodSource("testCases")
  <R extends AbstractPatternRide<TestTripSchedule>> void addsARideAtItsPosition(
    String name,
    ParetoComparator<R> rideComparator,
    PatternRideCriteriaComparator criteriaComparator,
    boolean withC2
  ) {
    for (int seed = 0; seed < N_SEQUENCES; ++seed) {
      var random = new Random(seed);
      var ids = new IdentityHashMap<AbstractPatternRide<?>, Integer>();
      var expectedEvents = new EventLog(ids);
      var events = new EventLog(ids);

      var expected = ParetoSet.of(rideComparator, expectedEvents);
      var subject = new PatternRideParetoSet<R>(criteriaComparator, events);
      var subjectWithoutListener = new PatternRideParetoSet<R>(criteriaComparator, null);

      for (int i = 0; i < N_RIDES; ++i) {
        R ride = randomRide(random, withC2);
        ids.put(ride, i);
        String step = "sequence " + seed + ", ride " + i;

        boolean added = expected.add(ride);

        assertEquals(added, addInTwoSteps(subject, ride), step);
        assertEquals(expectedEvents.events, events.events, step);
        assertEquals(ids(ids, expected.stream()), ids(ids, subject.stream()), step);

        assertEquals(added, addInTwoSteps(subjectWithoutListener, ride), step);
        assertEquals(ids(ids, expected.stream()), ids(ids, subjectWithoutListener.stream()), step);

        if (random.nextInt(16) == 0) {
          expected.clear();
          subject.clear();
          subjectWithoutListener.clear();
        }
      }
    }
  }

  private static <R extends AbstractPatternRide<TestTripSchedule>> boolean addInTwoSteps(
    PatternRideParetoSet<R> set,
    R ride
  ) {
    int position = set.positionOf(ride.tripSortIndex(), ride.relativeC1(), ride.c2());

    if (position == PatternRideParetoSet.REJECTED) {
      if (set.hasEventListener()) {
        set.notifyRejected(ride);
      }
      return false;
    }
    set.addAt(position, ride);
    return true;
  }

  @SuppressWarnings("unchecked")
  private static <R extends AbstractPatternRide<TestTripSchedule>> R randomRide(
    Random random,
    boolean withC2
  ) {
    int relativeC1 = 100 + random.nextInt(5);
    int tripSortIndex = 1 + random.nextInt(4);

    if (withC2) {
      int c2 = 1 + random.nextInt(3);
      return (R) new PatternRideC2<TestTripSchedule>(
        null,
        0,
        0,
        relativeC1,
        relativeC1,
        c2,
        tripSortIndex,
        null
      );
    }
    return (R) new PatternRideC1<TestTripSchedule>(
      null,
      0,
      0,
      relativeC1,
      relativeC1,
      tripSortIndex,
      null
    );
  }

  private static <R extends AbstractPatternRide<TestTripSchedule>> List<Integer> ids(
    Map<AbstractPatternRide<?>, Integer> ids,
    Stream<R> rides
  ) {
    return rides.map(ids::get).toList();
  }

  /** The events of a set, with each ride as the number it was added as. */
  private static class EventLog implements ParetoSetEventListener<AbstractPatternRide<?>> {

    private final Map<AbstractPatternRide<?>, Integer> ids;
    private final List<String> events = new ArrayList<>();

    EventLog(Map<AbstractPatternRide<?>, Integer> ids) {
      this.ids = ids;
    }

    @Override
    public void notifyElementAccepted(AbstractPatternRide<?> newElement) {
      events.add("accepted " + ids.get(newElement));
    }

    @Override
    public void notifyElementDropped(
      AbstractPatternRide<?> element,
      AbstractPatternRide<?> droppedByElement
    ) {
      events.add("dropped " + ids.get(element) + " by " + ids.get(droppedByElement));
    }

    @Override
    public void notifyElementRejected(
      AbstractPatternRide<?> element,
      AbstractPatternRide<?> rejectedByElement
    ) {
      events.add("rejected " + ids.get(element) + " by " + ids.get(rejectedByElement));
    }
  }
}
