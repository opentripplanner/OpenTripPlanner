package org.opentripplanner.transit.transfer.regular.api.parameters;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.opentripplanner.core.model.basic.Cost;
import org.opentripplanner.core.model.basic.Reluctance;
import org.opentripplanner.core.model.basic.Speed;
import org.opentripplanner.transit.transfer.regular.api.maxduration.BicycleMaxDurations;
import org.opentripplanner.transit.transfer.regular.api.maxduration.CarMaxDuration;
import org.opentripplanner.transit.transfer.regular.api.maxduration.MaxDurationsPreference;
import org.opentripplanner.transit.transfer.regular.api.preferences.WalkPreferences;
import org.opentripplanner.transit.transfer.regular.api.preferences.WheelchairPreferences;

class TransferParametersTest {

  private static final WalkPreferences WALK = WalkPreferences.DEFAULT;
  private static final WalkPreferences OTHER_WALK = WalkPreferences.of()
    .withReluctance(Reluctance.of(5.0))
    .build();

  @Test
  void keepsTheProfilesInTheDeclaredOrder() {
    var first = new TransferProfile<>("first", TransferProfileType.WALK, OTHER_WALK, "first");
    var second = new TransferProfile<>("second", TransferProfileType.WALK, WALK, "second");

    var subject = new TransferParameters<>(List.of(first, second));

    assertThat(subject.profiles()).containsExactly(first, second).inOrder();
  }

  @Test
  void requiresAtLeastOneProfile() {
    assertThrows(IllegalArgumentException.class, () -> new TransferParameters<String>(List.of()));
  }

  @Test
  void rejectsProfilesWithTheSameId() {
    var profiles = List.of(
      new TransferProfile<>("walk", TransferProfileType.WALK, WALK, "first"),
      new TransferProfile<>("walk", TransferProfileType.WALK, OTHER_WALK, "second")
    );

    var ex = assertThrows(IllegalArgumentException.class, () -> new TransferParameters<>(profiles));
    assertThat(ex.getMessage()).contains("walk");
  }

  @Test
  void aProfileNeedsAnId() {
    assertThrows(IllegalArgumentException.class, () ->
      new TransferProfile<>(" ", TransferProfileType.WALK, WALK, "request")
    );
    assertThrows(NullPointerException.class, () ->
      new TransferProfile<>(null, TransferProfileType.WALK, WALK, "request")
    );
  }

  @Test
  void anyNonBlankIdIsAccepted() {
    var profile = new TransferProfile<>(
      "Walk: 1.3 m/s (åre) #1",
      TransferProfileType.WALK,
      WALK,
      "request"
    );

    assertEquals("Walk: 1.3 m/s (åre) #1", profile.id());
  }

  @Test
  void aProfileMayHaveNoUserPreferences() {
    var profile = new TransferProfile<>("walk", TransferProfileType.WALK, null, "request");

    assertNull(profile.userPreferences());
  }

  @Test
  void rejectsAProfileWithoutARoutingRequest() {
    assertThrows(NullPointerException.class, () ->
      new TransferProfile<String>("walk", TransferProfileType.WALK, WALK, null)
    );
  }

  @Test
  void theMaxDurationsOfATypeAreTheOnesConfigured() {
    var profiles = List.of(new TransferProfile<>("walk", TransferProfileType.WALK, WALK, "walk"));

    var subject = new TransferParameters<>(
      profiles,
      Map.of(TransferProfileType.WALK, MaxDurationsPreference.of(Duration.ofMinutes(45)))
    );

    assertEquals(
      Duration.ofMinutes(45),
      subject.maxDurations(TransferProfileType.WALK).longestDuration()
    );
  }

  @Test
  void aTypeWithProfilesNeedsMaxDurations() {
    var profiles = List.of(
      new TransferProfile<>("walk", TransferProfileType.WALK, WALK, "walk"),
      new TransferProfile<>(
        "wheelchair",
        TransferProfileType.WHEELCHAIR,
        WheelchairPreferences.DEFAULT,
        "wheelchair"
      )
    );

    var ex = assertThrows(IllegalArgumentException.class, () ->
      new TransferParameters<>(
        profiles,
        Map.of(TransferProfileType.WALK, MaxDurationsPreference.DEFAULT)
      )
    );

    assertThat(ex.getMessage()).contains("wheelchair");
  }

  @Test
  void theMaxDurationsOfATypeWithoutProfilesAreNotRequired() {
    var profiles = List.of(new TransferProfile<>("walk", TransferProfileType.WALK, WALK, "walk"));

    var subject = new TransferParameters<>(
      profiles,
      Map.of(
        TransferProfileType.WALK,
        MaxDurationsPreference.DEFAULT,
        TransferProfileType.CAR,
        new CarMaxDuration(Duration.ofHours(3))
      )
    );

    assertThrows(IllegalArgumentException.class, () ->
      subject.maxDurations(TransferProfileType.BICYCLE)
    );
  }

  @Test
  void theMaxDurationsOfATypeMustBeOfTheKindOfTheType() {
    var profiles = List.of(new TransferProfile<>("walk", TransferProfileType.WALK, WALK, "w"));
    MaxDurationsPreference plain = MaxDurationsPreference.of(Duration.ofMinutes(20));
    MaxDurationsPreference bicycle = new BicycleMaxDurations(null, Duration.ofMinutes(20), null);
    MaxDurationsPreference car = new CarMaxDuration(Duration.ofMinutes(20));
    var walk = Map.of(TransferProfileType.WALK, plain);

    assertThrows(IllegalArgumentException.class, () ->
      new TransferParameters<>(
        profiles,
        Map.of(TransferProfileType.WALK, plain, TransferProfileType.CAR, plain)
      )
    );
    assertThrows(IllegalArgumentException.class, () ->
      new TransferParameters<>(profiles, Map.of(TransferProfileType.WALK, bicycle))
    );
    assertThrows(IllegalArgumentException.class, () ->
      new TransferParameters<>(
        profiles,
        Map.of(TransferProfileType.WALK, plain, TransferProfileType.BICYCLE, car)
      )
    );
    var subject = new TransferParameters<>(
      profiles,
      Map.of(
        TransferProfileType.WALK,
        plain,
        TransferProfileType.BICYCLE,
        bicycle,
        TransferProfileType.CAR,
        car
      )
    );
    assertEquals(bicycle, subject.maxDurations(TransferProfileType.BICYCLE));
    assertEquals(car, subject.maxDurations(TransferProfileType.CAR));
    assertEquals(
      plain,
      new TransferParameters<>(profiles, walk).maxDurations(TransferProfileType.WALK)
    );
  }

  @Test
  void theImplicitConfigurationHasThirtyMinutesForEachTypeOfTheProfiles() {
    var subject = new TransferParameters<>(
      List.of(new TransferProfile<>("walk", TransferProfileType.WALK, WALK, "w"))
    );

    assertEquals(MaxDurationsPreference.DEFAULT, subject.maxDurations(TransferProfileType.WALK));
    assertEquals(Duration.ofMinutes(30), MaxDurationsPreference.DEFAULT.longestDuration());
  }

  private static TransferParameters<String> withWarmup(WarmupParameters... warmup) {
    return new TransferParameters<>(
      List.of(new TransferProfile<>("walk", TransferProfileType.WALK, WALK, "walk")),
      Map.of(TransferProfileType.WALK, MaxDurationsPreference.DEFAULT),
      List.of(warmup),
      false
    );
  }

  @Test
  void keepsTheWarmupEntries() {
    var entry = new WarmupParameters("avoid", OTHER_WALK);

    assertThat(withWarmup(entry).warmup()).containsExactly(entry);
  }

  @Test
  void aWarmupEntryNeedsAProfileOfItsType() {
    var ex = assertThrows(IllegalArgumentException.class, () ->
      withWarmup(new WarmupParameters("chair", WheelchairPreferences.DEFAULT))
    );
    assertThat(ex.getMessage()).contains("'chair'");
    assertThat(ex.getMessage()).contains("no profile");
  }

  @Test
  void aWarmupIdMustBeUniqueAmongTheProfilesAndTheWarmupEntries() {
    var ex = assertThrows(IllegalArgumentException.class, () ->
      withWarmup(new WarmupParameters("walk", OTHER_WALK))
    );
    assertThat(ex.getMessage()).contains("walk");
    assertThrows(IllegalArgumentException.class, () ->
      withWarmup(
        new WarmupParameters("a", OTHER_WALK),
        new WarmupParameters(
          "a",
          WalkPreferences.of().withSpeed(Speed.ofMetersPerSecond(1.0)).build()
        )
      )
    );
  }

  @Test
  void aWarmupEntryNeedsAnIdAndPreferences() {
    assertThrows(IllegalArgumentException.class, () -> new WarmupParameters(" ", WALK));
    assertThrows(NullPointerException.class, () -> new WarmupParameters("a", null));
  }

  @Test
  void theDefaultReuseLimitIsTenSecondsAndOnePercent() {
    var limit = TransferParameters.DEFAULT_REUSE_LIMIT;

    assertEquals(10, limit.calculate(Cost.ZERO).toSeconds());
    // 10 seconds + 1% of 1000 seconds
    assertEquals(20, limit.calculate(Cost.costOfSeconds(1000)).toSeconds());
  }
}
