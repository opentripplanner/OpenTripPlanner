package org.opentripplanner.transit.transfer.regular.api.preferences;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.opentripplanner.core.model.basic.Ratio;
import org.opentripplanner.core.model.basic.Reluctance;
import org.opentripplanner.core.model.basic.Speed;

class WalkPreferencesTest {

  /**
   * The preferences are used as a cache key, so preferences built separately from equal values
   * must be equal - one is created for each request.
   */
  @Test
  void preferencesWithEqualValuesAreEqual() {
    var subject = preferences(1.3, 2.0);
    var same = preferences(1.3, 2.0);

    assertNotSame(subject, same);
    assertEquals(subject, same);
    assertEquals(subject.hashCode(), same.hashCode());
  }

  @Test
  void preferencesWithDifferentValuesAreNotEqual() {
    var subject = preferences(1.3, 2.0);

    assertNotEquals(subject, preferences(1.3, 3.0));
    assertNotEquals(subject, preferences(1.5, 2.0));
  }

  @Test
  void distanceToSelfIsZero() {
    var subject = preferences(1.3, 2.0);

    assertEquals(0.0, subject.normalizedDistance(subject));
    assertEquals(0.0, subject.normalizedDistance(preferences(1.3, 2.0)));
  }

  @Test
  void distanceIncreasesWithTheDifferenceInPreferences() {
    AbstractUserPreferences<?> subject = preferences(1.3, 2.0);
    AbstractUserPreferences<?> sameSpeed = preferences(1.3, 3.0);
    AbstractUserPreferences<?> sameReluctance = preferences(1.5, 2.0);
    AbstractUserPreferences<?> bothDiffer = preferences(1.5, 3.0);

    assertTrue(subject.normalizedDistance(sameSpeed) > 0.0);
    assertTrue(subject.normalizedDistance(sameReluctance) > 0.0);
    assertTrue(subject.normalizedDistance(bothDiffer) > subject.normalizedDistance(sameSpeed));
  }

  @Test
  void distanceIsTheSameThroughTheWalkPreferencesType() {
    var subject = preferences(1.3, 2.0);
    var other = preferences(1.5, 3.0);
    AbstractUserPreferences<?> abstractSubject = subject;

    assertEquals(abstractSubject.normalizedDistance(other), subject.normalizedDistance(other));
  }

  @Test
  void theSafetyFactorIsAPartOfTheEqualityAndTheDistance() {
    var subject = preferences(1.3, 2.0);
    var lessSafe = subject.copyOf().withSafetyFactor(Ratio.of(0.5).normalize()).build();
    var same = subject.copyOf().withSafetyFactor(subject.safetyFactor()).build();

    assertNotEquals(subject, lessSafe);
    assertEquals(subject, same);
    assertTrue(subject.normalizedDistance(lessSafe) > 0.0);
  }

  @Test
  void theDefaultSafetyFactorIsOne() {
    assertEquals(1.0, WalkPreferences.DEFAULT.safetyFactor().asDouble());
  }

  private static WalkPreferences preferences(double speed, double reluctance) {
    return WalkPreferences.of()
      .withSpeed(Speed.ofMetersPerSecond(speed))
      .withReluctance(Reluctance.of(reluctance))
      .build();
  }

  /** The distance of a step of the safety factor. */
  private static final double STEP = 0.1;

  /** The distance of a step of the speed or the reluctance: a quarter of a safety step. */
  private static final double SPEED_AND_RELUCTANCE_STEP = STEP / 4;

  @Test
  void aStepOfTheSpeedOrTheReluctanceCountsAQuarterOfAStepOfTheSafetyFactor() {
    var base = WalkPreferences.of()
      .withSpeed(Speed.ofMetersPerSecond(1.3))
      .withReluctance(Reluctance.of(2.0))
      .withSafetyFactor(Ratio.of(0.5).normalize())
      .build();
    var faster = base.copyOf().withSpeed(Speed.ofMetersPerSecond(1.4)).build();
    var avoidWalking = base.copyOf().withReluctance(Reluctance.of(2.5)).build();
    var safer = base.copyOf().withSafetyFactor(Ratio.of(0.6).normalize()).build();

    assertEquals(SPEED_AND_RELUCTANCE_STEP, base.normalizedDistance(faster), 1e-9);
    assertEquals(SPEED_AND_RELUCTANCE_STEP, base.normalizedDistance(avoidWalking), 1e-9);
    // The user wants less safety than the profile has, a step of the safety factor counts as one
    assertEquals(STEP, base.normalizedDistance(safer), 1e-9);
  }

  @Test
  void aProfileWithTheSafetyFactorOfTheUserIsClosestEvenIfTheSpeedIsFarOff() {
    var user = preferences(0.8, 2.0).copyOf().withSafetyFactor(Ratio.of(0.0).normalize()).build();
    var rightSpeedWrongSafety = user.copyOf().withSafetyFactor(Ratio.of(1.0).normalize()).build();
    var wrongSpeedRightSafety = user.copyOf().withSpeed(Speed.ofMetersPerSecond(1.8)).build();

    assertTrue(
      user.normalizedDistance(wrongSpeedRightSafety) <
        user.normalizedDistance(rightSpeedWrongSafety)
    );
  }

  @Test
  void aProfileWithLessSafetyThanTheUserWantsIsTwiceAsFarAsOneWithMore() {
    var user = WalkPreferences.of().withSafetyFactor(Ratio.of(0.6).normalize()).build();
    var lessSafe = user.copyOf().withSafetyFactor(Ratio.of(0.5).normalize()).build();
    var moreSafe = user.copyOf().withSafetyFactor(Ratio.of(0.7).normalize()).build();

    assertEquals(2 * STEP, user.normalizedDistance(lessSafe), 1e-9);
    assertEquals(STEP, user.normalizedDistance(moreSafe), 1e-9);
  }
}
