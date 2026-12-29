package org.opentripplanner.transit.transfer.regular.api.preferences;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import org.junit.jupiter.api.Test;
import org.opentripplanner.core.model.basic.Reluctance;
import org.opentripplanner.core.model.basic.Speed;

class BicycleWalkTest {

  private static final BicycleWalk SUBJECT = BicycleWalk.of(
    Speed.ofMetersPerSecond(1.2),
    Reluctance.of(5.0)
  );

  @Test
  void keepsTheValues() {
    assertEquals(Speed.ofMetersPerSecond(1.2), SUBJECT.speed());
    assertEquals(Reluctance.of(5.0), SUBJECT.reluctance());
  }

  @Test
  void equalValuesAreEqual() {
    var same = BicycleWalk.of(Speed.ofMetersPerSecond(1.2), Reluctance.of(5.0));

    assertEquals(SUBJECT, same);
    assertEquals(SUBJECT.hashCode(), same.hashCode());
    assertNotEquals(SUBJECT, BicycleWalk.of(Speed.ofMetersPerSecond(1.5), Reluctance.of(5.0)));
    assertNotEquals(SUBJECT, BicycleWalk.of(Speed.ofMetersPerSecond(1.2), Reluctance.of(6.0)));
  }

  @Test
  void theDistanceIsTheWeightedSumOfTheDistancesOfTheSpeedAndTheReluctance() {
    var other = BicycleWalk.of(Speed.ofMetersPerSecond(1.5), Reluctance.of(6.0));
    // The weights are a third of the weights of the speed and reluctance of the walking
    double speedWeight =
      0.1 / Speed.ofMetersPerSecond(1.3).normalizedDistance(Speed.ofMetersPerSecond(1.4)) / 3.0;
    double reluctanceWeight = 0.1 / Reluctance.of(2.0).normalizedDistance(Reluctance.of(2.5)) / 3.0;

    assertEquals(0.0, SUBJECT.normalizedDistance(SUBJECT));
    assertEquals(
      speedWeight * SUBJECT.speed().normalizedDistance(other.speed()) +
        reluctanceWeight * SUBJECT.reluctance().normalizedDistance(other.reluctance()),
      SUBJECT.normalizedDistance(other),
      1e-9
    );
  }
}
