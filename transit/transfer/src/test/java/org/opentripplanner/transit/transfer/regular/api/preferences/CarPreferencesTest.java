package org.opentripplanner.transit.transfer.regular.api.preferences;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.opentripplanner.core.model.basic.Reluctance;
import org.opentripplanner.transit.transfer.regular.api.parameters.TransferProfileType;

class CarPreferencesTest {

  /**
   * The preferences are used as a cache key, so preferences built separately from equal values
   * must be equal - one is created for each request.
   */
  @Test
  void preferencesWithEqualValuesAreEqual() {
    var subject = preferences(3.0);
    var same = preferences(3.0);

    assertNotSame(subject, same);
    assertEquals(subject, same);
    assertEquals(subject.hashCode(), same.hashCode());
  }

  @Test
  void preferencesWithDifferentValuesAreNotEqual() {
    assertNotEquals(preferences(2.0), preferences(3.0));
  }

  @Test
  void theTypeIsCar() {
    assertEquals(TransferProfileType.CAR, CarPreferences.DEFAULT.type());
  }

  @Test
  void distanceIncreasesWithTheDifferenceInReluctance() {
    var subject = preferences(2.0);

    assertEquals(0.0, subject.normalizedDistance(preferences(2.0)));
    assertTrue(subject.normalizedDistance(preferences(3.0)) > 0.0);
    assertTrue(
      subject.normalizedDistance(preferences(6.0)) > subject.normalizedDistance(preferences(3.0))
    );
  }

  @Test
  void preferencesOfAnotherTypeAreNotEqualAndFarAway() {
    var subject = preferences(2.0);
    var bicycle = BicyclePreferences.of().withReluctance(Reluctance.of(2.0)).build();

    assertNotEquals(bicycle, subject);
    assertTrue(subject.normalizedDistance(bicycle) > 100.0);
  }

  private static CarPreferences preferences(double reluctance) {
    return CarPreferences.of().withReluctance(Reluctance.of(reluctance)).build();
  }
}
