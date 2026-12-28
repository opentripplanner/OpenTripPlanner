package org.opentripplanner.transit.model.basic;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class NarrowedTransitModeTest {

  private static final SubMode REGIONAL_RAIL = SubMode.getOrBuildAndCacheForever("regionalRail");

  @Test
  void defaults() {
    var subject = NarrowedTransitMode.of(TransitMode.RAIL).build();

    assertEquals(TransitMode.RAIL, subject.getMode());
    assertNull(subject.getSubMode());
    assertEquals(ReplacementRequirement.IGNORED, subject.getReplacement());
    assertThat(subject.getDistanceCategories()).isNull();
    assertTrue(subject.isMainModeOnly());
    assertTrue(subject.isConvertibleToMainAndSubMode());
  }

  @Test
  void ofMainAndSubMode() {
    var subject = NarrowedTransitMode.ofMainAndSubMode(
      new MainAndSubMode(TransitMode.RAIL, REGIONAL_RAIL)
    );

    assertEquals(
      NarrowedTransitMode.of(TransitMode.RAIL).withSubMode(REGIONAL_RAIL).build(),
      subject
    );
    assertFalse(subject.isMainModeOnly());
    assertEquals(new MainAndSubMode(TransitMode.RAIL, REGIONAL_RAIL), subject.toMainAndSubMode());
  }

  @Test
  void distanceCategoryIsNotConvertibleToMainAndSubMode() {
    var subject = NarrowedTransitMode.of(TransitMode.RAIL)
      .withDistanceCategories(List.of(DistanceCategory.REGIONAL))
      .build();

    assertFalse(subject.isMainModeOnly());
    assertFalse(subject.isConvertibleToMainAndSubMode());
    assertThrows(IllegalArgumentException.class, subject::toMainAndSubMode);
    assertEquals("RAIL::::IGNORED::[REGIONAL]", subject.toString());
  }

  @Test
  void equalsAndHashCode() {
    var regional = NarrowedTransitMode.of(TransitMode.RAIL)
      .withDistanceCategories(List.of(DistanceCategory.REGIONAL))
      .build();
    var sameRegional = NarrowedTransitMode.of(TransitMode.RAIL)
      .withDistanceCategories(List.of(DistanceCategory.REGIONAL))
      .build();

    assertEquals(sameRegional, regional);
    assertEquals(sameRegional.hashCode(), regional.hashCode());
    assertNotEquals(
      NarrowedTransitMode.of(TransitMode.RAIL)
        .withDistanceCategories(List.of(DistanceCategory.LOCAL))
        .build(),
      regional
    );
    assertNotEquals(
      NarrowedTransitMode.of(TransitMode.RAIL)
        .withReplacement(ReplacementRequirement.FORBIDDEN)
        .withDistanceCategories(List.of(DistanceCategory.REGIONAL))
        .build(),
      regional
    );
    assertNotEquals(NarrowedTransitMode.of(TransitMode.RAIL).build(), regional);
    // The order of the categories does not matter
    assertEquals(
      NarrowedTransitMode.of(TransitMode.RAIL)
        .withDistanceCategories(List.of(DistanceCategory.LOCAL, DistanceCategory.REGIONAL))
        .build(),
      NarrowedTransitMode.of(TransitMode.RAIL)
        .withDistanceCategories(List.of(DistanceCategory.REGIONAL, DistanceCategory.LOCAL))
        .build()
    );
  }

  @Test
  void emptyDistanceCategoriesAreRejected() {
    var builder = NarrowedTransitMode.of(TransitMode.RAIL);
    assertThrows(IllegalArgumentException.class, () -> builder.withDistanceCategories(List.of()));
  }
}
