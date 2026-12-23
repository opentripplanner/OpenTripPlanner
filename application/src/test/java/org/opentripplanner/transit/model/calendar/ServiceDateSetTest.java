package org.opentripplanner.transit.model.calendar;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.opentripplanner.routing.graph.kryosupport.KryoTestHelper.writeAndRead;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class ServiceDateSetTest {

  private static final LocalDate D1 = LocalDate.of(2026, 12, 30);
  private static final LocalDate D2 = D1.plusDays(1);
  private static final LocalDate D3 = D1.plusDays(2);
  private static final LocalDate D4 = D1.plusDays(3);

  @Test
  void emptySet() {
    for (var subject : List.of(ServiceDateSet.of(), ServiceDateSet.of(List.of()))) {
      assertTrue(subject.isEmpty());
      assertFalse(subject.contains(D1));
      assertFalse(subject.contains(LocalDate.MIN));
      assertFalse(subject.contains(LocalDate.MAX));
    }
  }

  @Test
  void containsTheGivenDates() {
    var subject = ServiceDateSet.of(List.of(D2, D4));

    assertFalse(subject.isEmpty());
    assertFalse(subject.contains(D1));
    assertTrue(subject.contains(D2));
    assertFalse(subject.contains(D3));
    assertTrue(subject.contains(D4));
    assertFalse(subject.contains(D4.plusDays(1)));
    assertFalse(subject.contains(LocalDate.MIN));
    assertFalse(subject.contains(LocalDate.MAX));
  }

  @Test
  void containsDatesFarApart() {
    var nextYear = D1.plusYears(1);
    var subject = ServiceDateSet.of(List.of(D1, nextYear));

    assertTrue(subject.contains(D1));
    assertTrue(subject.contains(nextYear));
    assertFalse(subject.contains(nextYear.minusDays(1)));
    assertFalse(subject.contains(D1.plusDays(1)));
  }

  @Test
  void isIndependentOfTheGivenCollection() {
    var dates = new ArrayList<>(List.of(D1));
    var subject = ServiceDateSet.of(dates);

    dates.add(D2);

    assertFalse(subject.contains(D2));
  }

  @Test
  void equalsAndHashCode() {
    var subject = ServiceDateSet.of(List.of(D1, D3));
    var same = ServiceDateSet.of(List.of(D3, D1, D3));

    assertEquals(subject, same);
    assertEquals(subject.hashCode(), same.hashCode());
    assertEquals(ServiceDateSet.of(), ServiceDateSet.of(List.of()));
    assertEquals(ServiceDateSet.of().hashCode(), ServiceDateSet.of(List.of()).hashCode());

    assertNotEquals(subject, ServiceDateSet.of());
    assertNotEquals(subject, ServiceDateSet.of(List.of(D1)));
    assertNotEquals(subject, ServiceDateSet.of(List.of(D1, D2, D3)));
    assertNotEquals(subject, ServiceDateSet.of(List.of(D2, D4)));
  }

  @Test
  void survivesGraphSerialization() {
    var empty = writeAndRead(ServiceDateSet.of());
    var subject = writeAndRead(ServiceDateSet.of(List.of(D1, D3)));

    assertEquals(ServiceDateSet.of(), empty);
    assertFalse(empty.contains(D1));
    assertEquals(ServiceDateSet.of(List.of(D1, D3)), subject);
    assertTrue(subject.contains(D3));
    assertFalse(subject.contains(D2));
  }

  @Test
  void testToString() {
    assertEquals("[]", ServiceDateSet.of().toString());
    assertEquals("[2026-12-30, 2027-01-01]", ServiceDateSet.of(List.of(D3, D1)).toString());
  }
}
