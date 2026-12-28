package org.opentripplanner.transit.transfer.regular.api.maxduration;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.opentripplanner.transit.transfer.regular.api.parameters.TransferProfileType;

class MaxDurationsPreferenceTest {

  private static final Set<AllowedMode> NONE = Set.of();
  private static final Set<AllowedMode> CAR = Set.of(AllowedMode.CAR);
  private static final Set<AllowedMode> BICYCLE = Set.of(AllowedMode.BICYCLE);
  private static final Set<AllowedMode> BICYCLE_AND_CAR = Set.of(
    AllowedMode.BICYCLE,
    AllowedMode.CAR
  );

  private static final int MIN_30 = 30 * 60;
  private static final int MIN_40 = 40 * 60;
  private static final int MIN_45 = 45 * 60;
  private static final int MIN_60 = 60 * 60;

  private static final Duration D30 = Duration.ofMinutes(30);
  private static final Duration D45 = Duration.ofMinutes(45);
  private static final Duration D60 = Duration.ofMinutes(60);

  private static final Duration D20 = Duration.ofMinutes(20);

  /** All stops 20 min, bicycle stops 45 min, car stops 60 min. */
  private static final BicycleMaxDurations BICYCLE_ALL = new BicycleMaxDurations(D20, D45, D60);

  @Test
  void keepsTheMaxDuration() {
    assertEquals(D45, MaxDurationsPreference.of(Duration.ofMinutes(45)).longestDuration());
  }

  @Test
  void equalDurationsAreEqual() {
    assertEquals(MaxDurationsPreference.DEFAULT, MaxDurationsPreference.of(D30));
  }

  @Test
  void theMaxDurationMustBePositive() {
    assertThrows(IllegalArgumentException.class, () -> MaxDurationsPreference.of(Duration.ZERO));
    assertThrows(IllegalArgumentException.class, () ->
      MaxDurationsPreference.of(Duration.ofMinutes(-1))
    );
    assertThrows(IllegalArgumentException.class, () -> new CarMaxDuration(Duration.ZERO));
    assertThrows(IllegalArgumentException.class, () ->
      new BicycleMaxDurations(Duration.ZERO, null, null)
    );
  }

  @Test
  void theDefaultIsThirtyMinutesInTheWayOfTheType() {
    assertEquals(
      new PlainMaxDuration(D30),
      MaxDurationsPreference.defaultFor(TransferProfileType.WALK)
    );
    assertEquals(
      new PlainMaxDuration(D30),
      MaxDurationsPreference.defaultFor(TransferProfileType.WHEELCHAIR)
    );
    assertEquals(
      new BicycleMaxDurations(null, D30, null),
      MaxDurationsPreference.defaultFor(TransferProfileType.BICYCLE)
    );
    assertEquals(
      new CarMaxDuration(D30),
      MaxDurationsPreference.defaultFor(TransferProfileType.CAR)
    );
  }

  @Test
  void plainIsTheSameBetweenAllStops() {
    var subject = new PlainMaxDuration(D30);
    assertThat(subject.searchLimit(NONE)).hasValue(D30);
    assertThat(subject.searchLimit(CAR)).hasValue(D30);
    assertTrue(subject.hasTransfersFrom(NONE));
    assertTrue(subject.accepts(MIN_30, NONE, NONE));
    assertFalse(subject.accepts(MIN_30 + 1, CAR, CAR));
  }

  @Test
  void carHasTransfersBetweenStopsThatAllowCarsOnly() {
    var subject = new CarMaxDuration(Duration.ofHours(3));
    assertEquals(Duration.ofHours(3), subject.maxDuration());
    assertThat(subject.searchLimit(CAR)).hasValue(Duration.ofHours(3));
    assertThat(subject.searchLimit(BICYCLE_AND_CAR)).hasValue(Duration.ofHours(3));
    assertTrue(subject.hasTransfersFrom(CAR));

    assertThat(subject.searchLimit(NONE)).isEmpty();
    assertThat(subject.searchLimit(BICYCLE)).isEmpty();
    assertFalse(subject.hasTransfersFrom(NONE));

    assertTrue(subject.accepts(60, CAR, CAR));
    assertTrue(subject.accepts(3 * 3600, CAR, CAR));
    assertFalse(subject.accepts(3 * 3600 + 1, CAR, CAR));
    assertFalse(subject.accepts(60, CAR, NONE));
    assertFalse(subject.accepts(60, NONE, CAR));
    assertFalse(subject.accepts(60, BICYCLE, BICYCLE));
  }

  @Test
  void bicycleLongestDurationIsTheLongestOfTheLimits() {
    assertEquals(D60, BICYCLE_ALL.longestDuration());
    assertEquals(D45, new BicycleMaxDurations(D20, D45, null).longestDuration());
    assertEquals(D20, new BicycleMaxDurations(D20, null, null).longestDuration());
  }

  @Test
  void bicycleSearchLimitIsTheLongestLimitThatAppliesToTheModesOfTheStop() {
    assertThat(BICYCLE_ALL.searchLimit(NONE)).hasValue(D20);
    assertThat(BICYCLE_ALL.searchLimit(BICYCLE)).hasValue(D45);
    assertThat(BICYCLE_ALL.searchLimit(CAR)).hasValue(D60);
    assertThat(BICYCLE_ALL.searchLimit(BICYCLE_AND_CAR)).hasValue(D60);
    assertTrue(BICYCLE_ALL.hasTransfersFrom(NONE));
  }

  @Test
  void bicycleAcceptsTheAllStopsLimitBetweenAnyStops() {
    assertTrue(BICYCLE_ALL.accepts(20 * 60, NONE, NONE));
    assertFalse(BICYCLE_ALL.accepts(20 * 60 + 1, NONE, NONE));
    assertFalse(BICYCLE_ALL.accepts(20 * 60 + 1, BICYCLE, NONE));
  }

  @Test
  void bicycleAcceptsALongerTransferBetweenStopsThatAllowBicycles() {
    assertTrue(BICYCLE_ALL.accepts(MIN_40, BICYCLE, BICYCLE));
    assertTrue(BICYCLE_ALL.accepts(MIN_45, BICYCLE, BICYCLE));
    assertFalse(BICYCLE_ALL.accepts(MIN_45 + 1, BICYCLE, BICYCLE));
    assertFalse(BICYCLE_ALL.accepts(MIN_40, BICYCLE, NONE));
    assertFalse(BICYCLE_ALL.accepts(MIN_40, NONE, BICYCLE));
    assertFalse(BICYCLE_ALL.accepts(MIN_40, BICYCLE, CAR));
    assertTrue(BICYCLE_ALL.accepts(MIN_40, BICYCLE, BICYCLE_AND_CAR));
  }

  @Test
  void bicycleAcceptsALongerTransferBetweenStopsThatAllowCars() {
    assertTrue(BICYCLE_ALL.accepts(MIN_60, CAR, CAR));
    assertFalse(BICYCLE_ALL.accepts(MIN_60 + 1, CAR, CAR));
    assertFalse(BICYCLE_ALL.accepts(MIN_60, CAR, NONE));
    assertFalse(BICYCLE_ALL.accepts(MIN_60, NONE, CAR));
    assertFalse(BICYCLE_ALL.accepts(MIN_60, CAR, BICYCLE));
    assertTrue(BICYCLE_ALL.accepts(MIN_60, BICYCLE_AND_CAR, BICYCLE_AND_CAR));
  }

  @Test
  void theBicycleAndCarLimitsAreIndependent() {
    var carOnly = new BicycleMaxDurations(D20, null, D60);
    assertFalse(carOnly.accepts(MIN_40, BICYCLE, BICYCLE));
    assertTrue(carOnly.accepts(MIN_40, CAR, CAR));
    var bicycleOnly = new BicycleMaxDurations(D20, D45, null);
    assertFalse(bicycleOnly.accepts(MIN_40, CAR, CAR));
    assertTrue(bicycleOnly.accepts(MIN_40, BICYCLE, BICYCLE));
  }

  @Test
  void bicycleWithoutTheAllStopsLimitHasTransfersBetweenAllowedStopsOnly() {
    var subject = new BicycleMaxDurations(null, D45, D60);

    assertThat(subject.searchLimit(NONE)).isEmpty();
    assertFalse(subject.hasTransfersFrom(NONE));
    assertThat(subject.searchLimit(BICYCLE)).hasValue(D45);
    assertThat(subject.searchLimit(CAR)).hasValue(D60);
    assertFalse(subject.accepts(60, NONE, NONE));
    assertTrue(subject.accepts(60, BICYCLE, BICYCLE));
    assertFalse(subject.accepts(60, BICYCLE, NONE));
  }

  @Test
  void bicycleNeedsAtLeastOneLimit() {
    assertThrows(IllegalArgumentException.class, () -> new BicycleMaxDurations(null, null, null));
  }

  @Test
  void theLimitsOfTheAllowedStopsMustBeLongerThanTheAllStopsLimit() {
    assertThrows(IllegalArgumentException.class, () -> new BicycleMaxDurations(D30, D30, null));
    assertThrows(IllegalArgumentException.class, () -> new BicycleMaxDurations(D45, D30, null));
    assertThrows(IllegalArgumentException.class, () -> new BicycleMaxDurations(D30, null, D30));
    assertThrows(IllegalArgumentException.class, () -> new BicycleMaxDurations(D45, null, D30));
    // The limits of the allowed stops have no relation to each other
    assertEquals(D45, new BicycleMaxDurations(D20, D60, D45).maxDurationAllowsCar());
    assertEquals(D45, new BicycleMaxDurations(D20, D45, D60).maxDuration());
  }

  @Test
  void bicycleLimitsMustBePositive() {
    assertThrows(IllegalArgumentException.class, () ->
      new BicycleMaxDurations(null, Duration.ZERO, null)
    );
    assertThrows(IllegalArgumentException.class, () ->
      new BicycleMaxDurations(null, null, Duration.ofMinutes(-1))
    );
  }
}
