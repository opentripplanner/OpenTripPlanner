package org.opentripplanner.core.model.basic;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class RatioTest {

  @ParameterizedTest
  @ValueSource(doubles = { 0.0, 0.25, 0.5, 1.0 })
  void aRatioInTheRangeIsKept(double value) {
    assertEquals(value, Ratio.of(value).asDouble());
  }

  @ParameterizedTest
  @ValueSource(doubles = { -0.001, 1.001, 2.0, -1.0 })
  void aRatioOutsideTheRangeIsRejected(double value) {
    assertThrows(IllegalArgumentException.class, () -> Ratio.of(value));
  }

  @Test
  void aRatioOutsideTheRangeIsReportedToTheErrorHandler() {
    var errors = new ArrayList<String>();

    var result = Ratio.of(1.5, errors::add);

    assertThat(result).isEmpty();
    assertThat(errors).hasSize(1);
    assertThat(errors.getFirst()).contains("1.5");
  }

  @Test
  void aRatioInTheRangeIsNotReportedToTheErrorHandler() {
    var errors = new ArrayList<String>();

    var result = Ratio.of(0.5, errors::add);

    assertThat(result).isPresent();
    assertThat(errors).isEmpty();
  }

  @Test
  void aBoxedRatioThatIsNullIsEmpty() {
    var errors = new ArrayList<String>();

    assertThat(Ratio.ofBoxed(null, errors::add)).isEmpty();
    assertThat(errors).isEmpty();
    assertEquals(0.4, Ratio.ofBoxed(0.4, errors::add).orElseThrow().asDouble());
  }

  @Test
  void theRatioIsRoundedToThreeDecimals() {
    assertEquals(0.123, Ratio.of(0.12345).asDouble());
    assertEquals(0.124, Ratio.of(0.12351).asDouble());
  }

  @Test
  void equalRatiosAreEqual() {
    assertEquals(Ratio.of(0.5), Ratio.of(0.5));
    assertEquals(Ratio.of(0.5).hashCode(), Ratio.of(0.5).hashCode());
    assertNotEquals(Ratio.of(0.6), Ratio.of(0.5));
    assertNotEquals(null, Ratio.of(0.5));
  }

  @Test
  void aRatioIsNotEqualToTheNormalizedRatioOfTheSameValue() {
    assertNotEquals(Ratio.of(0.5).normalize(), Ratio.of(0.5));
  }

  @Test
  void toStringIsTheValue() {
    assertEquals("0.5", Ratio.of(0.5).toString());
  }

  @Test
  void normalizeRoundsToAStepOfFiveHundredths() {
    assertEquals(0.1, Ratio.of(0.12).normalize().asDouble());
    assertEquals(0.15, Ratio.of(0.13).normalize().asDouble());
    assertEquals(0.0, Ratio.of(0.0).normalize().asDouble());
    assertEquals(1.0, Ratio.of(1.0).normalize().asDouble());
  }
}
