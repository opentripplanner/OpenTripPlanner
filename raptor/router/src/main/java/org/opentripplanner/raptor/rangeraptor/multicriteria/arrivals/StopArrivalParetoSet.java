package org.opentripplanner.raptor.rangeraptor.multicriteria.arrivals;

import java.util.Arrays;
import java.util.Iterator;
import java.util.Objects;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.opentripplanner.raptor.rangeraptor.multicriteria.arrivals.stop.ArrivalCriteriaComparator;
import org.opentripplanner.raptor.rangeraptor.multicriteria.arrivals.stop.McStopArrival;
import org.opentripplanner.raptor.spi.RaptorTripSchedule;
import org.opentripplanner.raptor.util.paretoset.ParetoSet;
import org.opentripplanner.raptor.util.paretoset.ParetoSetEventListener;

/**
 * The pareto-optimal arrivals at a stop. An arrival is accepted, rejected or dropped exactly as by
 * a {@link ParetoSet}: the elements are kept in the order they are added, the first element that
 * dominates a new arrival rejects it, and the listener gets the same events in the same order.
 * <p>
 * The arrivals at a stop are created at different points in the search, so they are spread
 * across the heap, and reading the criteria from each of them is slow. This set keeps a copy of
 * the criteria of all elements in one array, and compares a new arrival with the copies. An
 * arrival can also be tested and added by its criteria alone, before it is created.
 *
 * @param <T> The TripSchedule type defined by the user of the raptor API.
 */
final class StopArrivalParetoSet<T extends RaptorTripSchedule> {

  /** The criteria copied for each element: arrival time, round, c1 and c2. */
  private static final int N_CRITERIA = 4;

  private static final int INITIAL_CAPACITY = 8;

  /** Returned by {@link #positionOf} in place of a position when the arrival is rejected. */
  static final int REJECTED = -1;

  /**
   * Stored as the round of the expected arrival when no arrival is expected. No arrival has a
   * round this high, so {@link #isRejectedByExpectedArrival} is always {@code false}.
   */
  private static final int NOT_EXPECTED = Integer.MAX_VALUE;

  private final ArrivalCriteriaComparator comparator;
  private final boolean compareArrivedOnBoard;

  @Nullable
  private final ParetoSetEventListener<? super McStopArrival<T>> eventListener;

  @SuppressWarnings("unchecked")
  private McStopArrival<T>[] elements = (McStopArrival<T>[]) new McStopArrival[INITIAL_CAPACITY];

  /** The criteria of element {@code i} start at index {@code i * N_CRITERIA}. */
  private int[] criteria = new int[INITIAL_CAPACITY * N_CRITERIA];

  private int size = 0;
  private int marker = 0;

  /**
   * The last element that dominated a new arrival, and a copy of its criteria. It is tested first,
   * since one element often dominates most new arrivals. It is kept when the element is dropped
   * from the set: the element that dropped it dominates the same arrivals.
   */
  private McStopArrival<T> goodElement = null;
  private int goodArrivalTime;
  private int goodRound;
  private int goodC1;
  private int goodC2;

  /** The element that rejected the last arrival, kept for the listener only. */
  private McStopArrival<T> rejectedBy = null;

  /** The criteria of the arrival that is expected, see {@link #expectArrival}. */
  private int expectedArrivalTime;
  private int expectedRound = NOT_EXPECTED;
  private int expectedC1;
  private int expectedC2;

  /**
   * @param comparator            compares the arrival time, round, c1 and c2 of two arrivals.
   * @param compareArrivedOnBoard if {@code true}, an arrival that arrived on-board is also better
   *                              than one that did not.
   * @param eventListener         is notified when an arrival is accepted, dropped or rejected.
   */
  StopArrivalParetoSet(
    ArrivalCriteriaComparator comparator,
    boolean compareArrivedOnBoard,
    @Nullable ParetoSetEventListener<? super McStopArrival<T>> eventListener
  ) {
    this.comparator = comparator;
    this.compareArrivedOnBoard = compareArrivedOnBoard;
    this.eventListener = eventListener;
  }

  int size() {
    return size;
  }

  boolean isEmpty() {
    return size == 0;
  }

  /** A set with a listener must be told of every arrival that is rejected, see {@link #add}. */
  boolean hasEventListener() {
    return eventListener != null;
  }

  Stream<McStopArrival<T>> stream() {
    return Arrays.stream(elements, 0, size);
  }

  /**
   * This is used for logging and tuning purposes: the statistics show what a good value for the
   * initial size is.
   */
  int internalArrayLength() {
    return elements.length;
  }

  boolean hasElementsAfterMarker() {
    return marker != size;
  }

  /**
   * List all elements added after the marker. The iterators are NOT thread-safe, and the set must
   * not be modified while one is used.
   */
  Iterable<McStopArrival<T>> elementsAfterMarker() {
    final int startInclusive = marker;
    return () -> tailIterator(startInclusive);
  }

  /**
   * Move the marker after the last element in the set.
   */
  void markAtEndOfSet() {
    marker = size;
  }

  /**
   * Add the arrival if it is pareto-optimal, and drop the elements it dominates.
   *
   * @return {@code true} if the arrival is added.
   */
  boolean add(McStopArrival<T> newValue) {
    return add(
      newValue.arrivalTime(),
      newValue.round(),
      newValue.c1(),
      newValue.c2(),
      compareArrivedOnBoard && newValue.arrivedOnBoard(),
      newValue,
      null
    );
  }

  /**
   * Add an arrival that is not created yet, if it is pareto-optimal, and drop the elements it
   * dominates. The criteria given must be those of the arrival the supplier creates. The arrival
   * is created at most once: when it is added, or when it is rejected and the listener is
   * notified.
   *
   * @return {@code true} if the arrival is added.
   */
  boolean add(
    int arrivalTime,
    int round,
    int c1,
    int c2,
    boolean arrivedOnBoard,
    Supplier<McStopArrival<T>> newValueSupplier
  ) {
    return add(arrivalTime, round, c1, c2, arrivedOnBoard, null, newValueSupplier);
  }

  /**
   * @param newValue         the arrival to add, or {@code null} if it is not created yet.
   * @param newValueSupplier creates the arrival to add if {@code newValue} is {@code null}.
   */
  private boolean add(
    final int arrivalTime,
    final int round,
    final int c1,
    final int c2,
    final boolean arrivedOnBoard,
    @Nullable McStopArrival<T> newValue,
    @Nullable Supplier<McStopArrival<T>> newValueSupplier
  ) {
    final int position = positionOf(arrivalTime, round, c1, c2, arrivedOnBoard);

    if (position == REJECTED) {
      if (eventListener != null) {
        newValue = newValue != null ? newValue : newValueSupplier.get();
        eventListener.notifyElementRejected(newValue, rejectedBy);
      }
      return false;
    }
    newValue = newValue != null ? newValue : newValueSupplier.get();
    addAt(position, newValue, arrivalTime, round, c1, c2, arrivedOnBoard);
    return true;
  }

  /**
   * The position where {@link #addAt} adds an arrival with the given criteria, or
   * {@link #REJECTED} if the arrival is not pareto-optimal. The elements of the set are not
   * changed. The position is valid until the set is changed.
   */
  int positionOf(int arrivalTime, int round, int c1, int c2, boolean arrivedOnBoard) {
    if (size == 0) {
      return 0;
    }

    // With the arrived-on-board criterion, the new arrival is either better than the elements that
    // arrived on-street, or worse than the elements that arrived on-board
    final boolean onBoard = compareArrivedOnBoard && arrivedOnBoard;
    final boolean onStreet = compareArrivedOnBoard && !onBoard;

    // Quick shortcut, one element probably dominate most of the new elements
    if (
      goodElement != null &&
      goodElementIsBetter(arrivalTime, round, c1, c2, onStreet) &&
      !newValueIsBetterThanGoodElement(arrivalTime, round, c1, c2, onBoard)
    ) {
      if (eventListener != null) {
        rejectedBy = goodElement;
      }
      return REJECTED;
    }

    for (int i = 0; i < size; ++i) {
      final boolean newValueIsBetter = newValueIsBetter(arrivalTime, round, c1, c2, onBoard, i);
      final boolean elementIsBetter = elementIsBetter(i, arrivalTime, round, c1, c2, onStreet);

      if (newValueIsBetter) {
        if (elementIsBetter) {
          // Mutual dominance
          continue;
        }
        // The new value dominates the element, and takes its place
        return i;
      }
      // The element dominates the new value, or the two are equal
      if (elementIsBetter) {
        setGoodElement(i);
      }
      if (eventListener != null) {
        rejectedBy = elements[i];
      }
      return REJECTED;
    }
    return size;
  }

  /**
   * Return {@code true} if the element that last dominated an arrival also dominates an arrival
   * with the given criteria. The arrival is then rejected by this set, now and whenever it is
   * added later: an element is only dropped for one that dominates it. {@code false} does not
   * mean that the arrival is accepted. The set is not changed.
   * <p>
   * A set with a listener answers {@code false}: the listener must be told of every arrival that
   * is rejected, see {@link #add}.
   */
  boolean isDominatedByGoodElement(
    int arrivalTime,
    int round,
    int c1,
    int c2,
    boolean arrivedOnBoard
  ) {
    if (goodElement == null || eventListener != null) {
      return false;
    }
    final boolean onBoard = compareArrivedOnBoard && arrivedOnBoard;
    final boolean onStreet = compareArrivedOnBoard && !onBoard;

    return (
      goodElementIsBetter(arrivalTime, round, c1, c2, onStreet) &&
      !newValueIsBetterThanGoodElement(arrivalTime, round, c1, c2, onBoard)
    );
  }

  /**
   * Expect an arrival with the given criteria: the caller guarantees that it is added to this set
   * before any arrival that {@link #isRejectedByExpectedArrival} is asked about from now on. Only
   * the arrival expected last is remembered.
   * <p>
   * When the expected arrival is added, the set either accepts it or has an element that rejects
   * it. Either way the set then rejects every arrival the expected one would reject. If the
   * expected arrival is not added after all, call {@link #forgetExpectedArrival()}.
   * <p>
   * A set with a listener expects nothing, since the listener must be told of every arrival that
   * is rejected, see {@link #add}. Neither does a set that compares arrived-on-board: an arrival
   * that arrived on-board is better than an expected one that did not.
   */
  void expectArrival(int arrivalTime, int round, int c1, int c2) {
    if (eventListener != null || compareArrivedOnBoard) {
      return;
    }
    expectedArrivalTime = arrivalTime;
    expectedRound = round;
    expectedC1 = c1;
    expectedC2 = c2;
  }

  /** The arrival that is expected is not going to be added, see {@link #expectArrival}. */
  void forgetExpectedArrival() {
    expectedRound = NOT_EXPECTED;
  }

  /**
   * Return {@code true} if an arrival is expected, see {@link #expectArrival}, and an arrival with
   * the given criteria is not better than it in arrival time, round or c1, and has the same c2.
   * The expected arrival rejects such an arrival: equal c2 values do not dominate each other, so
   * c1 is compared without relaxation. {@code false} does not mean that the arrival is accepted.
   */
  boolean isRejectedByExpectedArrival(int arrivalTime, int round, int c1, int c2) {
    return (
      round >= expectedRound &&
      arrivalTime >= expectedArrivalTime &&
      c1 >= expectedC1 &&
      c2 == expectedC2
    );
  }

  /**
   * Add an arrival at the position {@link #positionOf} returned for its criteria, and drop the
   * elements it dominates.
   */
  void addAt(
    int position,
    McStopArrival<T> newValue,
    int arrivalTime,
    int round,
    int c1,
    int c2,
    boolean arrivedOnBoard
  ) {
    if (position == size) {
      assertEnoughSpaceInSet();
      acceptAndAppendValue(newValue, arrivalTime, round, c1, c2);
    } else {
      final boolean onBoard = compareArrivedOnBoard && arrivedOnBoard;
      final boolean onStreet = compareArrivedOnBoard && !onBoard;
      removeDominatedElementsFromRestOfSetAndAddNewElement(
        newValue,
        arrivalTime,
        round,
        c1,
        c2,
        onBoard,
        onStreet,
        position
      );
    }
  }

  @Override
  public String toString() {
    return stream()
      .map(Objects::toString)
      .collect(Collectors.joining(", ", "{", "}"));
  }

  /**
   * The elements from the given index. The iterator reflects the set as it is when the iterator is
   * used, not when it is created.
   */
  private Iterator<McStopArrival<T>> tailIterator(final int startInclusive) {
    return new Iterator<>() {
      int i = startInclusive;

      @Override
      public boolean hasNext() {
        return i < size;
      }

      @Override
      public McStopArrival<T> next() {
        return elements[i++];
      }
    };
  }

  /**
   * Remove all elements dominated by the {@code newValue} starting from {@code index + 1}. The
   * element at {@code index} is dropped.
   */
  private void removeDominatedElementsFromRestOfSetAndAddNewElement(
    final McStopArrival<T> newValue,
    final int arrivalTime,
    final int round,
    final int c1,
    final int c2,
    final boolean onBoard,
    final boolean onStreet,
    final int index
  ) {
    // Let 'i' be the current element index for removal
    int i = index;
    // Let 'j' be the next element to compare
    int j = index + 1;

    notifyElementDropped(elements[i], newValue);

    while (j < size) {
      notifyElementMoved(j, i);
      // Move next element(j) forward if it is not dominated by the new value
      if (
        !newValueIsBetter(arrivalTime, round, c1, c2, onBoard, j) ||
        elementIsBetter(j, arrivalTime, round, c1, c2, onStreet)
      ) {
        moveElement(j, i);
        ++i;
      } else {
        notifyElementDropped(elements[j], newValue);
      }
      // Goto the next element
      ++j;
    }
    notifyElementMoved(j, i);
    notifyElementAccepted(newValue);
    setElement(i, newValue, arrivalTime, round, c1, c2);
    size = i + 1;
  }

  /**
   * Is at least one criterion of the new arrival better than the same criterion of the element at
   * the given index?
   */
  private boolean newValueIsBetter(
    int arrivalTime,
    int round,
    int c1,
    int c2,
    boolean onBoard,
    int index
  ) {
    final int k = index * N_CRITERIA;
    return (
      comparator.leftDominanceExist(
        arrivalTime,
        round,
        c1,
        c2,
        criteria[k],
        criteria[k + 1],
        criteria[k + 2],
        criteria[k + 3]
      ) ||
      (onBoard && !elements[index].arrivedOnBoard())
    );
  }

  /**
   * Is at least one criterion of the element at the given index better than the same criterion of
   * the new arrival?
   */
  private boolean elementIsBetter(
    int index,
    int arrivalTime,
    int round,
    int c1,
    int c2,
    boolean onStreet
  ) {
    final int k = index * N_CRITERIA;
    return (
      comparator.leftDominanceExist(
        criteria[k],
        criteria[k + 1],
        criteria[k + 2],
        criteria[k + 3],
        arrivalTime,
        round,
        c1,
        c2
      ) ||
      (onStreet && elements[index].arrivedOnBoard())
    );
  }

  private boolean goodElementIsBetter(
    int arrivalTime,
    int round,
    int c1,
    int c2,
    boolean onStreet
  ) {
    return (
      comparator.leftDominanceExist(
        goodArrivalTime,
        goodRound,
        goodC1,
        goodC2,
        arrivalTime,
        round,
        c1,
        c2
      ) ||
      (onStreet && goodElement.arrivedOnBoard())
    );
  }

  private boolean newValueIsBetterThanGoodElement(
    int arrivalTime,
    int round,
    int c1,
    int c2,
    boolean onBoard
  ) {
    return (
      comparator.leftDominanceExist(
        arrivalTime,
        round,
        c1,
        c2,
        goodArrivalTime,
        goodRound,
        goodC1,
        goodC2
      ) ||
      (onBoard && !goodElement.arrivedOnBoard())
    );
  }

  private void setGoodElement(int index) {
    final int k = index * N_CRITERIA;
    goodElement = elements[index];
    goodArrivalTime = criteria[k];
    goodRound = criteria[k + 1];
    goodC1 = criteria[k + 2];
    goodC2 = criteria[k + 3];
  }

  private void acceptAndAppendValue(
    McStopArrival<T> newValue,
    int arrivalTime,
    int round,
    int c1,
    int c2
  ) {
    notifyElementAccepted(newValue);
    setElement(size, newValue, arrivalTime, round, c1, c2);
    ++size;
  }

  private void setElement(
    int index,
    McStopArrival<T> value,
    int arrivalTime,
    int round,
    int c1,
    int c2
  ) {
    final int k = index * N_CRITERIA;
    elements[index] = value;
    criteria[k] = arrivalTime;
    criteria[k + 1] = round;
    criteria[k + 2] = c1;
    criteria[k + 3] = c2;
  }

  private void moveElement(int fromIndex, int toIndex) {
    final int from = fromIndex * N_CRITERIA;
    final int to = toIndex * N_CRITERIA;
    elements[toIndex] = elements[fromIndex];
    criteria[to] = criteria[from];
    criteria[to + 1] = criteria[from + 1];
    criteria[to + 2] = criteria[from + 2];
    criteria[to + 3] = criteria[from + 3];
  }

  private void assertEnoughSpaceInSet() {
    if (size == elements.length) {
      elements = Arrays.copyOf(elements, elements.length * 2);
      criteria = Arrays.copyOf(criteria, criteria.length * 2);
    }
  }

  private void notifyElementMoved(int fromIndex, int toIndex) {
    if (fromIndex == marker) {
      marker = toIndex;
    }
  }

  private void notifyElementAccepted(McStopArrival<T> newElement) {
    if (eventListener != null) {
      eventListener.notifyElementAccepted(newElement);
    }
  }

  private void notifyElementDropped(McStopArrival<T> element, McStopArrival<T> droppedByElement) {
    if (eventListener != null) {
      eventListener.notifyElementDropped(element, droppedByElement);
    }
  }
}
