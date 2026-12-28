package org.opentripplanner.transit.transfer.regular.api.preferences;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class TimeSlopeSafetyTrianglePreferenceTest {

  private static final double EPSILON = 0.0001;

  @Test
  void theValuesAreRelativeAndSumToOne() {
    assertNormalized(1.0, 0.0, 0.0, 1.0, 0.0, 0.0);
    assertNormalized(0.0, 1.0, 0.0, 0.0, 1.0, 0.0);
    assertNormalized(0.0, 0.0, 1.0, 0.0, 0.0, 1.0);
    assertNormalized(0.1, 0.0, 0.0, 1.0, 0.0, 0.0);
    assertNormalized(5.0, 0.0, 0.0, 1.0, 0.0, 0.0);
    assertNormalized(1.0, 1.0, 0.0, 0.5, 0.5, 0.0);
    assertNormalized(0.2, 0.3, 0.5, 0.2, 0.3, 0.5);
    assertNormalized(1.0, 2.0, 3.0, 0.15, 0.35, 0.5);
    assertNormalized(1.0, 1.0, 1.0, 0.35, 0.35, 0.3);
  }

  private static void assertNormalized(
    double time,
    double slope,
    double safety,
    double expectedTime,
    double expectedSlope,
    double expectedSafety
  ) {
    var subject = TimeSlopeSafetyTrianglePreference.of(time, slope, safety);

    assertEquals(expectedTime, subject.time().asDouble(), EPSILON);
    assertEquals(expectedSlope, subject.slope().asDouble(), EPSILON);
    assertEquals(expectedSafety, subject.safety().asDouble(), EPSILON);
    assertEquals(
      1.0,
      subject.time().asDouble() + subject.slope().asDouble() + subject.safety().asDouble(),
      EPSILON
    );
  }

  @Test
  void aValueThatIsNotAMultipleOfTheStepIsRoundedAndTheSumIsKept() {
    var subject = TimeSlopeSafetyTrianglePreference.of(0.33, 0.33, 0.34);

    assertEquals(
      1.0,
      subject.time().asDouble() + subject.slope().asDouble() + subject.safety().asDouble(),
      EPSILON
    );
  }

  @Test
  void noCombinationOfValuesFailsOrBreaksTheSumOfOne() {
    for (int t = 0; t <= 40; ++t) {
      for (int sl = 0; sl <= 40; ++sl) {
        for (int sa = 0; sa <= 40; ++sa) {
          if (t + sl + sa == 0) {
            continue;
          }
          var subject = TimeSlopeSafetyTrianglePreference.of(t / 40.0, sl / 40.0, sa / 40.0);
          double sum =
            subject.time().asDouble() + subject.slope().asDouble() + subject.safety().asDouble();
          assertEquals(1.0, sum, EPSILON);
        }
      }
    }
  }

  @Test
  void allValuesZeroIsRejected() {
    assertThrows(IllegalArgumentException.class, () ->
      TimeSlopeSafetyTrianglePreference.of(0.0, 0.0, 0.0)
    );
  }

  @Test
  void aNegativeValueIsRejected() {
    assertThrows(IllegalArgumentException.class, () ->
      TimeSlopeSafetyTrianglePreference.of(-0.1, 0.5, 0.5)
    );
    assertThrows(IllegalArgumentException.class, () ->
      TimeSlopeSafetyTrianglePreference.of(0.5, -0.1, 0.5)
    );
    assertThrows(IllegalArgumentException.class, () ->
      TimeSlopeSafetyTrianglePreference.of(0.5, 0.5, -0.1)
    );
  }

  @Test
  void relativeValuesThatAreTheSameAreEqual() {
    var subject = TimeSlopeSafetyTrianglePreference.of(1.0, 0.0, 0.0);

    assertEquals(subject, TimeSlopeSafetyTrianglePreference.of(0.1, 0.0, 0.0));
    assertEquals(
      subject.hashCode(),
      TimeSlopeSafetyTrianglePreference.of(0.1, 0.0, 0.0).hashCode()
    );
    assertNotEquals(subject, TimeSlopeSafetyTrianglePreference.of(0.0, 1.0, 0.0));
  }

  @Test
  void theDistanceIsTheSumOfTheDistancesOfTheValues() {
    var time = TimeSlopeSafetyTrianglePreference.of(1.0, 0.0, 0.0);
    var slope = TimeSlopeSafetyTrianglePreference.of(0.0, 1.0, 0.0);

    assertEquals(0.0, time.normalizedDistance(time));
    assertEquals(2.0, time.normalizedDistance(slope), 0.0001f);
    assertEquals(slope.normalizedDistance(time), time.normalizedDistance(slope));
  }

  @Test
  void theSafetyCountsMoreAndTheDistanceDependsOnTheDirection() {
    var time = TimeSlopeSafetyTrianglePreference.of(1.0, 0.0, 0.0);
    var safe = TimeSlopeSafetyTrianglePreference.of(0.0, 0.0, 1.0);

    // The user is the first, the profile is the argument. The time counts 1 in both
    // A user that wants more safety than the profile has: safety weight 8
    assertEquals(1.0 + 8.0, safe.normalizedDistance(time), 1e-9);
    // A user that wants less safety than the profile has: safety weight 3
    assertEquals(1.0 + 3.0, time.normalizedDistance(safe), 1e-9);
  }

  @Test
  void aMixedUserIsCloserToASafeProfileThanToAFastOne() {
    // A triangle of one third each is stored as 0.35, 0.35 and 0.30
    var mixed = TimeSlopeSafetyTrianglePreference.of(1.0, 1.0, 1.0);
    var safe = TimeSlopeSafetyTrianglePreference.of(0.0, 0.0, 1.0);
    var fast = TimeSlopeSafetyTrianglePreference.of(1.0, 0.0, 0.0);

    assertTrue(mixed.normalizedDistance(safe) < mixed.normalizedDistance(fast));
  }

  @Test
  void aFlatUserIsCloserToAFastProfileThanToASafeOne() {
    var flat = TimeSlopeSafetyTrianglePreference.of(0.0, 1.0, 0.0);
    var safe = TimeSlopeSafetyTrianglePreference.of(0.0, 0.0, 1.0);
    var fast = TimeSlopeSafetyTrianglePreference.of(1.0, 0.0, 0.0);

    assertTrue(flat.normalizedDistance(fast) < flat.normalizedDistance(safe));
  }

  @Test
  void toStringHasTheValues() {
    assertThat(TimeSlopeSafetyTrianglePreference.of(1.0, 0.0, 0.0).toString()).contains("time");
  }
}
