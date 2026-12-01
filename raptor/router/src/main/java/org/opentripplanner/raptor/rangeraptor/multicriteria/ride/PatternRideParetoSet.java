package org.opentripplanner.raptor.rangeraptor.multicriteria.ride;

import java.util.Arrays;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.opentripplanner.raptor.util.paretoset.ParetoSet;
import org.opentripplanner.raptor.util.paretoset.ParetoSetEventListener;

/**
 * The pareto-optimal rides of a pattern. A ride is accepted, rejected or dropped exactly as by a
 * {@link ParetoSet}: the elements are kept in the order they are added, the first element that
 * dominates a new ride rejects it, and the listener gets the same events in the same order.
 * <p>
 * Every boarding offers a ride to the set, and most rides are rejected. So the set can be asked
 * with the criteria of a ride before the ride is created: {@link #positionOf} tells whether the
 * ride is pareto-optimal, and {@link #addAt} adds it. The set keeps a copy of the criteria of all
 * elements in one array, and compares a new ride with the copies.
 *
 * @param <R> The type of the rides.
 */
public final class PatternRideParetoSet<R extends AbstractPatternRide<?>> {

  /** Returned by {@link #positionOf} in place of a position when the ride is rejected. */
  public static final int REJECTED = -1;

  /** The criteria copied for each element: trip sort index, relative c1 and c2. */
  private static final int N_CRITERIA = 3;

  private static final int INITIAL_CAPACITY = 16;

  private final PatternRideCriteriaComparator comparator;

  @Nullable
  private final ParetoSetEventListener<? super R> eventListener;

  @SuppressWarnings("unchecked")
  private R[] elements = (R[]) new AbstractPatternRide[INITIAL_CAPACITY];

  /** The criteria of element {@code i} start at index {@code i * N_CRITERIA}. */
  private int[] criteria = new int[INITIAL_CAPACITY * N_CRITERIA];

  private int size = 0;

  /**
   * The last element that dominated a new ride, and a copy of its criteria. It is tested first,
   * since one element often dominates most new rides. It is kept when the element is dropped from
   * the set: the element that dropped it dominates the same rides.
   */
  private R goodElement = null;
  private int goodTripSortIndex;
  private int goodRelativeC1;
  private int goodC2;

  /** The element that rejected the last ride, kept for the listener only. */
  private R rejectedBy = null;

  /**
   * @param comparator    compares the trip sort index, relative c1 and c2 of two rides.
   * @param eventListener is notified when a ride is accepted, dropped or rejected.
   */
  public PatternRideParetoSet(
    PatternRideCriteriaComparator comparator,
    @Nullable ParetoSetEventListener<? super R> eventListener
  ) {
    this.comparator = comparator;
    this.eventListener = eventListener;
  }

  public int size() {
    return size;
  }

  public boolean isEmpty() {
    return size == 0;
  }

  public R get(int index) {
    return elements[index];
  }

  public Stream<R> stream() {
    return Arrays.stream(elements, 0, size);
  }

  public void clear() {
    size = 0;
    goodElement = null;
  }

  /**
   * A listener must be told of every ride that is rejected, so with a listener a rejected ride
   * must be created too, see {@link #notifyRejected}.
   */
  public boolean hasEventListener() {
    return eventListener != null;
  }

  /**
   * Add the ride if it is pareto-optimal, and drop the elements it dominates. The listener is
   * notified if the ride is rejected.
   *
   * @return {@code true} if the ride is added.
   */
  public boolean add(R ride) {
    final int position = positionOf(ride.tripSortIndex(), ride.relativeC1(), ride.c2());

    if (position == REJECTED) {
      notifyRejected(ride);
      return false;
    }
    addAt(position, ride);
    return true;
  }

  /**
   * The position where {@link #addAt} adds a ride with the given criteria, or {@link #REJECTED} if
   * the ride is not pareto-optimal. The elements of the set are not changed. The position is valid
   * until the set is changed.
   */
  public int positionOf(final int tripSortIndex, final int relativeC1, final int c2) {
    if (size == 0) {
      return 0;
    }

    // Quick shortcut, one element probably dominate most of the new elements
    if (
      goodElement != null &&
      comparator.leftDominanceExist(
        goodTripSortIndex,
        goodRelativeC1,
        goodC2,
        tripSortIndex,
        relativeC1,
        c2
      ) &&
      !comparator.leftDominanceExist(
        tripSortIndex,
        relativeC1,
        c2,
        goodTripSortIndex,
        goodRelativeC1,
        goodC2
      )
    ) {
      if (eventListener != null) {
        rejectedBy = goodElement;
      }
      return REJECTED;
    }

    final int[] v = criteria;

    for (int i = 0; i < size; ++i) {
      final int k = i * N_CRITERIA;
      final boolean newValueIsBetter = comparator.leftDominanceExist(
        tripSortIndex,
        relativeC1,
        c2,
        v[k],
        v[k + 1],
        v[k + 2]
      );
      final boolean elementIsBetter = comparator.leftDominanceExist(
        v[k],
        v[k + 1],
        v[k + 2],
        tripSortIndex,
        relativeC1,
        c2
      );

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
        goodElement = elements[i];
        goodTripSortIndex = v[k];
        goodRelativeC1 = v[k + 1];
        goodC2 = v[k + 2];
      }
      if (eventListener != null) {
        rejectedBy = elements[i];
      }
      return REJECTED;
    }
    return size;
  }

  /**
   * Add a ride at the position {@link #positionOf} returned for its criteria, and drop the
   * elements it dominates.
   */
  public void addAt(int position, R ride) {
    final int tripSortIndex = ride.tripSortIndex();
    final int relativeC1 = ride.relativeC1();
    final int c2 = ride.c2();

    if (position == size) {
      assertEnoughSpaceInSet();
      notifyElementAccepted(ride);
      setElement(size, ride, tripSortIndex, relativeC1, c2);
      ++size;
    } else {
      removeDominatedElementsFromRestOfSetAndAddNewElement(
        ride,
        tripSortIndex,
        relativeC1,
        c2,
        position
      );
    }
  }

  /**
   * Tell the listener that the given ride is rejected. The ride must be the one that
   * {@link #positionOf} was last asked for, and it must have answered {@link #REJECTED}.
   */
  public void notifyRejected(R ride) {
    if (eventListener != null) {
      eventListener.notifyElementRejected(ride, rejectedBy);
    }
  }

  @Override
  public String toString() {
    return stream()
      .map(Objects::toString)
      .collect(Collectors.joining(", ", "{", "}"));
  }

  /**
   * Remove all elements dominated by the {@code newValue} starting from {@code index + 1}. The
   * element at {@code index} is dropped.
   */
  private void removeDominatedElementsFromRestOfSetAndAddNewElement(
    final R newValue,
    final int tripSortIndex,
    final int relativeC1,
    final int c2,
    final int index
  ) {
    final int[] v = criteria;
    // Let 'i' be the current element index for removal
    int i = index;
    // Let 'j' be the next element to compare
    int j = index + 1;

    notifyElementDropped(elements[i], newValue);

    while (j < size) {
      final int k = j * N_CRITERIA;
      // Move next element(j) forward if it is not dominated by the new value
      if (
        !comparator.leftDominanceExist(tripSortIndex, relativeC1, c2, v[k], v[k + 1], v[k + 2]) ||
        comparator.leftDominanceExist(v[k], v[k + 1], v[k + 2], tripSortIndex, relativeC1, c2)
      ) {
        setElement(i, elements[j], v[k], v[k + 1], v[k + 2]);
        ++i;
      } else {
        notifyElementDropped(elements[j], newValue);
      }
      // Goto the next element
      ++j;
    }
    notifyElementAccepted(newValue);
    setElement(i, newValue, tripSortIndex, relativeC1, c2);
    size = i + 1;
  }

  private void setElement(int index, R value, int tripSortIndex, int relativeC1, int c2) {
    final int k = index * N_CRITERIA;
    elements[index] = value;
    criteria[k] = tripSortIndex;
    criteria[k + 1] = relativeC1;
    criteria[k + 2] = c2;
  }

  private void assertEnoughSpaceInSet() {
    if (size == elements.length) {
      elements = Arrays.copyOf(elements, elements.length * 2);
      criteria = Arrays.copyOf(criteria, criteria.length * 2);
    }
  }

  private void notifyElementAccepted(R newElement) {
    if (eventListener != null) {
      eventListener.notifyElementAccepted(newElement);
    }
  }

  private void notifyElementDropped(R element, R droppedByElement) {
    if (eventListener != null) {
      eventListener.notifyElementDropped(element, droppedByElement);
    }
  }
}
