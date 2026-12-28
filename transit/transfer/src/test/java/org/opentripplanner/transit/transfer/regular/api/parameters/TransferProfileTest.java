package org.opentripplanner.transit.transfer.regular.api.parameters;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.opentripplanner.transit.transfer.regular.api.preferences.WalkPreferences;

class TransferProfileTest {

  @Test
  void aProfileWithoutPreferencesHasNoTypeConflict() {
    var subject = new TransferProfile<>("walk", TransferProfileType.WALK, null, "r");

    assertNull(subject.userPreferences());
    assertEquals(TransferProfileType.WALK, subject.type());
  }

  @Test
  void thePreferencesAreThePreferencesOfTheType() {
    var subject = new TransferProfile<>(
      "walk",
      TransferProfileType.WALK,
      WalkPreferences.DEFAULT,
      "r"
    );

    assertEquals(subject.type(), subject.userPreferences().type());
  }

  @Test
  void thePreferencesMustBeThePreferencesOfTheType() {
    var ex = assertThrows(IllegalArgumentException.class, () ->
      new TransferProfile<>(
        "wheelchair",
        TransferProfileType.WHEELCHAIR,
        WalkPreferences.DEFAULT,
        "r"
      )
    );
    assertThat(ex.getMessage()).contains("WHEELCHAIR");
  }

  @Test
  void anIdIsRequired() {
    assertThrows(IllegalArgumentException.class, () ->
      new TransferProfile<>(" ", TransferProfileType.WALK, null, "r")
    );
  }
}
