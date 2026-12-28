package org.opentripplanner.core.model.basic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class LogaritmicScaleTest {

  private static final double EPSILON = 0.00001;

  @Test
  void constructorRejectsMinNotLessThanMax() {
    assertThrows(IllegalArgumentException.class, () -> new LogaritmicScale(5.0, 5.0));
    assertThrows(IllegalArgumentException.class, () -> new LogaritmicScale(5.0, 4.0));
  }

  @Test
  void normalizedDistance() {
    // The approximate value representing the normalized half distance between 0.0 and 25.0 is using a logaritmic
    // scale.
    double half = 4.099021;
    var subject = new LogaritmicScale(0.0, 25.0);

    assertEquals(0.0, subject.normalizedDistance(0.0, 0.0));
    assertEquals(0.0, subject.normalizedDistance(10.0, 10.0));
    assertEquals(0.0, subject.normalizedDistance(25.0, 25.0));

    assertEquals(1.0, subject.normalizedDistance(0.0, 25.0), EPSILON);
    assertEquals(1.0, subject.normalizedDistance(25.0, 0.0), EPSILON);

    assertEquals(0.5, subject.normalizedDistance(0.0, half), EPSILON);
    assertEquals(0.5, subject.normalizedDistance(half, 0.0), EPSILON);
    assertEquals(0.5, subject.normalizedDistance(half, 25.0), EPSILON);
    assertEquals(0.5, subject.normalizedDistance(25.0, half), EPSILON);
  }
}
