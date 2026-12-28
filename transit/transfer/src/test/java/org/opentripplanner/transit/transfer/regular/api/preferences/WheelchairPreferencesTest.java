package org.opentripplanner.transit.transfer.regular.api.preferences;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.opentripplanner.core.model.basic.Reluctance;
import org.opentripplanner.core.model.basic.Speed;
import org.opentripplanner.transit.transfer.regular.api.parameters.TransferProfileType;

class WheelchairPreferencesTest {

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
  void distanceIsTheSameThroughTheWheelchairPreferencesType() {
    var subject = preferences(1.3, 2.0);
    var other = preferences(1.5, 3.0);
    AbstractUserPreferences<?> abstractSubject = subject;

    assertEquals(abstractSubject.normalizedDistance(other), subject.normalizedDistance(other));
  }

  @Test
  void preferencesOfAnotherTypeAreNotEqualAndFarAway() {
    var subject = preferences(1.3, 2.0);
    var walk = WalkPreferences.of()
      .withSpeed(Speed.ofMetersPerSecond(1.3))
      .withReluctance(Reluctance.of(2.0))
      .build();

    assertNotEquals(walk, subject);
    assertEquals(TransferProfileType.WHEELCHAIR, subject.type());
    assertTrue(subject.normalizedDistance(walk) > 100.0);
  }

  private static WheelchairPreferences preferences(double speed, double reluctance) {
    return WheelchairPreferences.of()
      .withSpeed(Speed.ofMetersPerSecond(speed))
      .withReluctance(Reluctance.of(reluctance))
      .build();
  }

  @Test
  void aStepOfTheSpeedAndTheReluctanceCountTheSame() {
    var base = WheelchairPreferences.of()
      .withSpeed(Speed.ofMetersPerSecond(1.3))
      .withReluctance(Reluctance.of(2.0))
      .build();
    var faster = base.copyOf().withSpeed(Speed.ofMetersPerSecond(1.4)).build();
    var avoidWalking = base.copyOf().withReluctance(Reluctance.of(2.5)).build();

    assertEquals(0.1, base.normalizedDistance(faster), 1e-9);
    assertEquals(0.1, base.normalizedDistance(avoidWalking), 1e-9);
  }
}
