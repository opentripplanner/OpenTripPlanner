package org.opentripplanner.ext.accessibilityscore;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.opentripplanner.model.plan.TestItineraryBuilder.newItinerary;

import java.util.List;
import java.util.OptionalDouble;
import java.util.function.Function;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.opentripplanner.model.plan.Itinerary;
import org.opentripplanner.model.plan.Place;
import org.opentripplanner.model.plan.PlanTestConstants;
import org.opentripplanner.model.plan.TestItineraryBuilder;
import org.opentripplanner.model.plan.leg.StreetLeg;
import org.opentripplanner.model.plan.leg.StreetLegBuilder;
import org.opentripplanner.routing.api.request.preference.WheelchairPreferences;

class DecorateWithAccessibilityScoreTest implements PlanTestConstants {

  private static final int ID = 1;
  private static final DecorateWithAccessibilityScore DECORATOR =
    new DecorateWithAccessibilityScore(WheelchairPreferences.DEFAULT.maxSlope());

  static List<Arguments> accessibilityScoreTestCase() {
    return List.of(
      Arguments.of(
        newItinerary(A, 0)
          .walk(20, Place.forStop(TEST_MODEL.stop("1:stop", 1d, 1d).build()))
          .bus(ID, 0, 50, B)
          .bus(ID, 52, 100, C)
          .build(),
        0.5f
      ),
      Arguments.of(
        newItinerary(A, 0)
          .walk(20, Place.forStop(TEST_MODEL.stop("1:stop", 1d, 1d).build()))
          .bus(ID, 0, 50, B)
          .bus(ID, 52, 100, C)
          .build(),
        0.5f
      ),
      Arguments.of(
        newItinerary(A, 0)
          .walk(20, Place.forStop(TEST_MODEL.stop("1:stop", 1d, 1d).build()))
          .bus(ID, 0, 50, B)
          .bus(ID, 52, 100, C)
          .build(),
        0.5f
      )
    );
  }

  @ParameterizedTest
  @MethodSource("accessibilityScoreTestCase")
  void accessibilityScoreTest(Itinerary itinerary, float expectedAccessibilityScore) {
    itinerary = DECORATOR.decorate(itinerary);

    assertEquals(expectedAccessibilityScore, itinerary.accessibilityScore());

    itinerary.legs().forEach(l -> assertNotNull(l.accessibilityScore()));
  }

  static List<Arguments> walkLegCases() {
    var maxSlope = WheelchairPreferences.DEFAULT.maxSlope();
    return List.of(
      Arguments.of(
        "accessible, no elevation data",
        (Function<StreetLegBuilder, StreetLegBuilder>) b -> b,
        1f
      ),
      Arguments.of(
        "accessible, below the max slope",
        (Function<StreetLegBuilder, StreetLegBuilder>) b ->
          b.withMaxSlope(OptionalDouble.of(maxSlope - 0.01)),
        1f
      ),
      Arguments.of(
        "accessible, one percent above the max slope",
        (Function<StreetLegBuilder, StreetLegBuilder>) b ->
          b.withMaxSlope(OptionalDouble.of(maxSlope + 0.01)),
        0.9f
      ),
      Arguments.of(
        "not accessible",
        (Function<StreetLegBuilder, StreetLegBuilder>) b -> b.withWheelchairAccessible(false),
        0.5f
      )
    );
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("walkLegCases")
  void walkLegScore(
    String description,
    Function<StreetLegBuilder, StreetLegBuilder> modifier,
    float expectedScore
  ) {
    var itinerary = newItinerary(A, 0).walk(20, B).build();
    itinerary = itinerary
      .copyOf()
      .transformLegs(leg -> modifier.apply(((StreetLeg) leg).copyOf()).build())
      .build();

    itinerary = DECORATOR.decorate(itinerary);

    assertEquals(expectedScore, itinerary.legs().getFirst().accessibilityScore(), 0.001f);
    assertEquals(expectedScore, itinerary.accessibilityScore(), 0.001f);
  }

  private static List<Function<TestItineraryBuilder, TestItineraryBuilder>> nonWalkingCases() {
    return List.of(
      b -> b.bicycle(10, 20, B),
      b -> b.drive(10, 20, B),
      b -> b.rentedBicycle(10, 20, B)
    );
  }

  @MethodSource("nonWalkingCases")
  @ParameterizedTest
  void noScoreForNonWalking(Function<TestItineraryBuilder, TestItineraryBuilder> modifier) {
    var itinerary = modifier.apply(newItinerary(A, 0)).build();
    itinerary = DECORATOR.decorate(itinerary);
    assertNull(itinerary.accessibilityScore());
    itinerary.legs().forEach(l -> assertNull(l.accessibilityScore()));
  }

  /**
   * Only itinerary which are walk-only or have a transit leg should have an itinerary-level score.
   */
  @MethodSource("nonWalkingCases")
  @ParameterizedTest
  void itineraryLevelScore(Function<TestItineraryBuilder, TestItineraryBuilder> modifier) {
    var itinerary = modifier.apply(newItinerary(A, 0)).walk(10, C).build();
    itinerary = DECORATOR.decorate(itinerary);
    assertNull(itinerary.accessibilityScore());
  }
}
