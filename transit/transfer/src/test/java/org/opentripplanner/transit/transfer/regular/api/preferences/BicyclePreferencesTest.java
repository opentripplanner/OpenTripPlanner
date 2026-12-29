package org.opentripplanner.transit.transfer.regular.api.preferences;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.opentripplanner.core.model.basic.Reluctance;
import org.opentripplanner.core.model.basic.Speed;
import org.opentripplanner.transit.transfer.regular.api.parameters.TransferProfileType;

class BicyclePreferencesTest {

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
  void distanceIsTheSameThroughTheBicyclePreferencesType() {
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
    assertEquals(TransferProfileType.BICYCLE, subject.type());
    assertTrue(subject.normalizedDistance(walk) > 100.0);
  }

  @Test
  void thePreferencesForWalkingWithTheBicycleAreAPartOfTheEquality() {
    var subject = preferences(1.3, 2.0);
    var slowWalk = subject
      .copyOf()
      .withWalk(BicycleWalk.of(Speed.ofMetersPerSecond(0.9), Reluctance.of(5.0)))
      .build();
    var sameWalk = subject.copyOf().withWalk(subject.walk()).build();

    assertNotEquals(subject, slowWalk);
    assertEquals(subject, sameWalk);
    assertTrue(subject.normalizedDistance(slowWalk) > 0.0);
  }

  @Test
  void theDefaultWalkingWithTheBicycleIsTheDefaultOfTheRequest() {
    assertEquals(
      BicycleWalk.of(Speed.ofMetersPerSecond(1.35), Reluctance.of(5.0)),
      BicyclePreferences.DEFAULT.walk()
    );
  }

  @Test
  void theOptimizationIsAPartOfTheEqualityAndTheDistance() {
    var subject = preferences(1.3, 2.0);
    var fastest = subject
      .copyOf()
      .withOptimize(TimeSlopeSafetyTrianglePreference.of(1, 0, 0))
      .build();
    var same = subject.copyOf().withOptimize(subject.optimize()).build();

    assertNotEquals(subject, fastest);
    assertEquals(subject, same);
    assertTrue(subject.normalizedDistance(fastest) > 0.0);
  }

  @Test
  void theDefaultOptimizationIsTheSafestStreets() {
    assertEquals(
      TimeSlopeSafetyTrianglePreference.of(0.0, 0.0, 1.0),
      BicyclePreferences.DEFAULT.optimize()
    );
  }

  private static BicyclePreferences preferences(double speed, double reluctance) {
    return BicyclePreferences.of()
      .withSpeed(Speed.ofMetersPerSecond(speed))
      .withReluctance(Reluctance.of(reluctance))
      .build();
  }

  @Test
  void aStepOfTheReluctanceTheSpeedAndTheTriangleCountTheSame() {
    var base = BicyclePreferences.of()
      .withReluctance(Reluctance.of(2.0))
      .withSpeed(Speed.ofMetersPerSecond(5.0))
      .withOptimize(TimeSlopeSafetyTrianglePreference.of(0.4, 0.3, 0.3))
      .build();
    var avoidCycling = base.copyOf().withReluctance(Reluctance.of(2.5)).build();
    var faster = base.copyOf().withSpeed(Speed.ofMetersPerSecond(5.4)).build();
    // The sum of the changes of the time and the slope is 0.3, the distance is the sum divided by
    // three. The safety does not change, it counts more, see the triangle test.
    var otherTriangle = base
      .copyOf()
      .withOptimize(TimeSlopeSafetyTrianglePreference.of(0.25, 0.45, 0.3))
      .build();

    assertEquals(0.1, base.normalizedDistance(avoidCycling), 1e-9);
    assertEquals(0.1, base.normalizedDistance(faster), 1e-9);
    assertEquals(0.1, base.normalizedDistance(otherTriangle), 1e-9);
  }

  @Test
  void theSafetyOfTheTriangleCountsMoreInTheDistanceAndDependsOnTheDirection() {
    var safe = preferences(5.0, 2.0)
      .copyOf()
      .withOptimize(TimeSlopeSafetyTrianglePreference.of(0, 0, 1))
      .build();
    var fast = safe
      .copyOf()
      .withOptimize(TimeSlopeSafetyTrianglePreference.of(1, 0, 0))
      .build();

    // time 1 + safety 1 * weight, divided by three: the user wants more safety than the profile has
    assertEquals((1.0 + 8.0) / 3.0, safe.normalizedDistance(fast), 1e-9);
    assertEquals((1.0 + 3.0) / 3.0, fast.normalizedDistance(safe), 1e-9);
  }

  @Test
  void aStepOfTheWalkingWithTheBicycleCountsAThirdOfAStepOfTheBicycle() {
    var base = BicyclePreferences.of()
      .withWalk(BicycleWalk.of(Speed.ofMetersPerSecond(1.3), Reluctance.of(2.0)))
      .build();
    var fasterWalking = base
      .copyOf()
      .withWalk(BicycleWalk.of(Speed.ofMetersPerSecond(1.4), Reluctance.of(2.0)))
      .build();
    var avoidWalking = base
      .copyOf()
      .withWalk(BicycleWalk.of(Speed.ofMetersPerSecond(1.3), Reluctance.of(2.5)))
      .build();

    assertEquals(0.1 / 3, base.normalizedDistance(fasterWalking), 1e-9);
    assertEquals(0.1 / 3, base.normalizedDistance(avoidWalking), 1e-9);
  }
}
