package org.opentripplanner.transit.model.calendar;

import java.io.Serializable;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.BitSet;
import java.util.Collection;
import java.util.Collections;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * An immutable set of service dates. The set is compact when its dates lie within a short period.
 */
public final class ServiceDateSet implements Serializable {

  private static final ServiceDateSet EMPTY = new ServiceDateSet(
    LocalDate.MAX,
    LocalDate.MIN,
    new BitSet(0)
  );

  /**
   * The start of the period of the set, which is the first date in the set. The period of the
   * empty set ends before it starts, so it covers no date.
   */
  private final LocalDate start;

  /**
   * The end of the period of the set, which is the last date in the set.
   */
  private final LocalDate end;

  /**
   * One bit for each day in the period. Bit {@code i} is set if the date {@code i} days after
   * {@link #start} is in the set.
   */
  private final BitSet days;

  private ServiceDateSet(LocalDate start, LocalDate end, BitSet days) {
    this.start = start;
    this.end = end;
    this.days = days;
  }

  /**
   * The empty set.
   */
  public static ServiceDateSet of() {
    return EMPTY;
  }

  /**
   * The set of the given dates. A date given more than once is in the set once.
   */
  public static ServiceDateSet of(Collection<LocalDate> dates) {
    if (dates.isEmpty()) {
      return EMPTY;
    }
    var start = Collections.min(dates);
    var end = Collections.max(dates);
    var days = new BitSet(dayIndex(start, end) + 1);
    for (LocalDate date : dates) {
      days.set(dayIndex(start, date));
    }
    return new ServiceDateSet(start, end, days);
  }

  public boolean contains(LocalDate date) {
    if (date.isBefore(start) || date.isAfter(end)) {
      return false;
    }
    return days.get(dayIndex(start, date));
  }

  public boolean isEmpty() {
    return days.isEmpty();
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (o == null || getClass() != o.getClass()) {
      return false;
    }
    var that = (ServiceDateSet) o;
    return start.equals(that.start) && end.equals(that.end) && days.equals(that.days);
  }

  @Override
  public int hashCode() {
    return Objects.hash(start, end, days);
  }

  @Override
  public String toString() {
    return days
      .stream()
      .mapToObj(i -> start.plusDays(i).toString())
      .collect(Collectors.joining(", ", "[", "]"));
  }

  private static int dayIndex(LocalDate start, LocalDate date) {
    return Math.toIntExact(ChronoUnit.DAYS.between(start, date));
  }
}
