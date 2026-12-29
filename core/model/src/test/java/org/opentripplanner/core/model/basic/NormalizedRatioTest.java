package org.opentripplanner.core.model.basic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class NormalizedRatioTest {

  private static final double EPSILON = 0.0001;

  private static NormalizedRatio normalized(double value) {
    return Ratio.of(value).normalize();
  }

  @ParameterizedTest(name = "normalize({0}) = {1}")
  @CsvSource({
    "0.0, 0.0",
    "0.02, 0.0",
    "0.03, 0.05",
    "0.12, 0.1",
    "0.13, 0.15",
    "0.5, 0.5",
    "0.97, 0.95",
    "0.98, 1.0",
    "1.0, 1.0",
  })
  void theValueIsRoundedToAStepOfFiveHundredths(double input, double expected) {
    assertEquals(expected, normalized(input).asDouble(), EPSILON);
  }

  @Test
  void normalizingANormalizedRatioReturnsItself() {
    var subject = normalized(0.35);

    assertSame(subject, subject.normalize());
  }

  @Test
  void ratiosThatRoundToTheSameStepAreEqual() {
    assertEquals(normalized(0.09), normalized(0.11));
    assertEquals(normalized(0.09).hashCode(), normalized(0.11).hashCode());
    assertNotEquals(normalized(0.2), normalized(0.11));
  }

  @Test
  void theDistanceToItselfIsZero() {
    assertEquals(0.0, normalized(0.4).normalizedDistance(normalized(0.4)));
  }

  @Test
  void theDistanceIsTheDifferenceBetweenTheRatios() {
    assertEquals(0.5, normalized(0.2).normalizedDistance(normalized(0.7)), EPSILON);
    assertEquals(0.5, normalized(0.7).normalizedDistance(normalized(0.2)), EPSILON);
  }

  @Test
  void theDistanceIsInTheRangeFromZeroToOne() {
    assertEquals(1.0, normalized(0.0).normalizedDistance(normalized(1.0)));
  }

  @Test
  void aSmallDifferenceThatRoundsToTheSameStepHasNoDistance() {
    assertEquals(0.0, normalized(0.11).normalizedDistance(normalized(0.09)));
  }

  @Test
  void theNormalizedRatioCanBeSerialized() throws IOException, ClassNotFoundException {
    var subject = normalized(0.35);
    var bytes = new ByteArrayOutputStream();
    try (var out = new ObjectOutputStream(bytes)) {
      out.writeObject(subject);
    }

    try (var in = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
      assertEquals(subject, in.readObject());
    }
  }
}
