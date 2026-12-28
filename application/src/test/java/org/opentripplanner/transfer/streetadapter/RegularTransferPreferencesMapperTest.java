package org.opentripplanner.transfer.streetadapter;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.opentripplanner.core.model.basic.Ratio;
import org.opentripplanner.core.model.basic.Reluctance;
import org.opentripplanner.core.model.basic.Speed;
import org.opentripplanner.routing.api.request.RouteRequest;
import org.opentripplanner.routing.api.request.request.StreetRequest;
import org.opentripplanner.street.model.StreetMode;
import org.opentripplanner.street.model.VehicleRoutingOptimizeType;
import org.opentripplanner.transit.transfer.regular.api.parameters.TransferProfileType;
import org.opentripplanner.transit.transfer.regular.api.preferences.BicyclePreferences;
import org.opentripplanner.transit.transfer.regular.api.preferences.BicycleWalk;
import org.opentripplanner.transit.transfer.regular.api.preferences.CarPreferences;
import org.opentripplanner.transit.transfer.regular.api.preferences.TimeSlopeSafetyTrianglePreference;
import org.opentripplanner.transit.transfer.regular.api.preferences.WalkPreferences;
import org.opentripplanner.transit.transfer.regular.api.preferences.WheelchairPreferences;

class RegularTransferPreferencesMapperTest {

  private static final RegularTransferPreferencesMapper SUBJECT =
    new RegularTransferPreferencesMapper();

  private static final WalkPreferences PREFERENCES = WalkPreferences.of()
    .withSpeed(Speed.ofMetersPerSecond(1.1))
    .withReluctance(Reluctance.of(3.0))
    .build();

  @Test
  void toRequestAppliesThePreferencesOnTheBaseRequest() {
    var base = RouteRequest.defaultValue().copyOf().withNumItineraries(7).buildDefault();

    var request = SUBJECT.toRequest(PREFERENCES, base);

    assertEquals(1.1, request.preferences().walk().speed());
    assertEquals(3.0, request.preferences().walk().reluctance());
    assertEquals(StreetMode.WALK, request.journey().transfer().mode());
    // The rest of the base request is kept
    assertEquals(7, request.numItineraries());
  }

  @Test
  void preferencesOfTheBaseRequestAreOverridden() {
    var base = RouteRequest.defaultValue()
      .copyOf()
      .withPreferences(p -> p.withWalk(w -> w.withSpeed(9.0).withReluctance(9.0)))
      .buildDefault();

    var request = SUBJECT.toRequest(PREFERENCES, base);

    assertEquals(1.1, request.preferences().walk().speed());
    assertEquals(3.0, request.preferences().walk().reluctance());
  }

  @Test
  void toUserPreferencesIsTheInverseOfToRequest() {
    var request = SUBJECT.toRequest(PREFERENCES, RouteRequest.defaultValue());

    assertEquals(PREFERENCES, SUBJECT.toUserPreferences(request));
  }

  @Test
  void toUserPreferencesReadsTheWalkPreferencesOfARequest() {
    var request = RouteRequest.defaultValue()
      .copyOf()
      .withPreferences(p -> p.withWalk(w -> w.withSpeed(1.2).withReluctance(4.0)))
      .buildDefault();

    assertEquals(
      WalkPreferences.of()
        .withSpeed(Speed.ofMetersPerSecond(1.2))
        .withReluctance(Reluctance.of(4.0))
        .build(),
      SUBJECT.toUserPreferences(request)
    );
  }

  @Test
  void aWheelchairRequestHasWheelchairPreferences() {
    var request = RouteRequest.defaultValue()
      .copyOf()
      .withJourney(j -> j.withWheelchair(true))
      .withPreferences(p ->
        p
          .withWalk(w -> w.withSpeed(1.7).withReluctance(1.5))
          .withWheelchair(w -> w.withSpeed(0.9).withReluctance(4.0).withSafetyFactor(0.4))
      )
      .buildDefault();

    assertEquals(
      WheelchairPreferences.of()
        .withSpeed(Speed.ofMetersPerSecond(0.9))
        .withReluctance(Reluctance.of(4.0))
        .withSafetyFactor(Ratio.of(0.4).normalize())
        .build(),
      SUBJECT.toUserPreferences(request)
    );
  }

  @Test
  void wheelchairPreferencesMakeAWheelchairRequest() {
    var preferences = WheelchairPreferences.of()
      .withSpeed(Speed.ofMetersPerSecond(0.9))
      .withReluctance(Reluctance.of(4.0))
      .withSafetyFactor(Ratio.of(0.4).normalize())
      .build();

    var request = SUBJECT.toRequest(preferences, RouteRequest.defaultValue());

    assertTrue(request.journey().wheelchair());
    assertEquals(StreetMode.WALK, request.journey().transfer().mode());
    assertEquals(0.9, request.preferences().wheelchair().speed());
    assertEquals(4.0, request.preferences().wheelchair().reluctance());
    assertEquals(0.4, request.preferences().wheelchair().safetyFactor());
    assertEquals(preferences, SUBJECT.toUserPreferences(request));
  }

  @Test
  void walkPreferencesMakeARequestThatIsNotWheelchair() {
    var base = RouteRequest.defaultValue()
      .copyOf()
      .withJourney(j -> j.withWheelchair(true))
      .buildDefault();

    var request = SUBJECT.toRequest(PREFERENCES, base);

    assertFalse(request.journey().wheelchair());
  }

  @Test
  void aTransferModeWithoutAProfileTypeIsNotAccepted() {
    var request = RouteRequest.defaultValue()
      .copyOf()
      .withJourney(j -> j.withTransfer(new StreetRequest(StreetMode.SCOOTER_RENTAL)))
      .buildDefault();

    var ex = assertThrows(IllegalArgumentException.class, () -> SUBJECT.toUserPreferences(request));
    assertThat(ex.getMessage()).contains("SCOOTER_RENTAL");
  }

  @Test
  void aBikeTransferRequestHasBicyclePreferences() {
    var request = RouteRequest.defaultValue()
      .copyOf()
      .withJourney(j -> j.withTransfer(new StreetRequest(StreetMode.BIKE)))
      .withPreferences(p ->
        p
          .withWalk(w -> w.withSpeed(1.0))
          // The walk preferences must not be used
          .withBike(b -> b.withSpeed(6.0).withReluctance(3.0))
      )
      .buildDefault();

    assertEquals(
      BicyclePreferences.of()
        .withSpeed(Speed.ofMetersPerSecond(6.0))
        .withReluctance(Reluctance.of(3.0))
        .build(),
      SUBJECT.toUserPreferences(request)
    );
  }

  @Test
  void bicyclePreferencesMakeABikeRequest() {
    var preferences = BicyclePreferences.of()
      .withSpeed(Speed.ofMetersPerSecond(6.0))
      .withReluctance(Reluctance.of(3.0))
      .build();

    var request = SUBJECT.toRequest(preferences, RouteRequest.defaultValue());

    assertEquals(StreetMode.BIKE, request.journey().transfer().mode());
    assertFalse(request.journey().wheelchair());
    assertEquals(6.0, request.preferences().bike().speed());
    assertEquals(3.0, request.preferences().bike().reluctance());
    assertEquals(preferences, SUBJECT.toUserPreferences(request));
  }

  @Test
  void theUserPreferencesOfAProfileTypeAreTakenFromTheRequestPreferencesOfThatType() {
    // A profile without preferences of its own is of a type, but its request is a default request
    var request = RouteRequest.defaultValue()
      .copyOf()
      .withPreferences(p -> p.withWalk(w -> w.withSpeed(1.0)).withBike(b -> b.withSpeed(6.0)))
      .buildDefault();

    var bicycle = (BicyclePreferences) SUBJECT.toUserPreferences(
      TransferProfileType.BICYCLE,
      request
    );
    var walk = (WalkPreferences) SUBJECT.toUserPreferences(TransferProfileType.WALK, request);

    assertEquals(Speed.ofMetersPerSecond(6.0), bicycle.speed());
    assertEquals(Speed.ofMetersPerSecond(1.0), walk.speed());
  }

  @Test
  void aCarTransferRequestHasCarPreferences() {
    var request = RouteRequest.defaultValue()
      .copyOf()
      .withJourney(j -> j.withTransfer(new StreetRequest(StreetMode.CAR)))
      .withPreferences(p -> p.withCar(c -> c.withReluctance(3.0)))
      .buildDefault();

    assertEquals(
      CarPreferences.of().withReluctance(Reluctance.of(3.0)).build(),
      SUBJECT.toUserPreferences(request)
    );
  }

  @Test
  void carPreferencesMakeACarRequest() {
    var preferences = CarPreferences.of().withReluctance(Reluctance.of(3.0)).build();

    var request = SUBJECT.toRequest(preferences, RouteRequest.defaultValue());

    assertEquals(StreetMode.CAR, request.journey().transfer().mode());
    assertFalse(request.journey().wheelchair());
    assertEquals(3.0, request.preferences().car().reluctance());
    assertEquals(preferences, SUBJECT.toUserPreferences(request));
  }

  @Test
  void theWalkingWithTheBicycleIsTheWalkingOfTheBikePreferences() {
    var request = RouteRequest.defaultValue()
      .copyOf()
      .withJourney(j -> j.withTransfer(StreetMode.BIKE))
      .withPreferences(p ->
        p
          .withWalk(w -> w.withSpeed(1.0).withReluctance(9.0))
          .withBike(b -> b.withWalking(w -> w.withSpeed(0.9).withReluctance(7.0)))
      )
      .buildDefault();

    var bicycle = (BicyclePreferences) SUBJECT.toUserPreferences(request);

    assertEquals(BicycleWalk.of(Speed.ofMetersPerSecond(0.9), Reluctance.of(7.0)), bicycle.walk());
  }

  @Test
  void theWalkingWithTheBicycleMakesTheWalkingOfTheBikePreferences() {
    var preferences = BicyclePreferences.of()
      .withWalk(BicycleWalk.of(Speed.ofMetersPerSecond(0.9), Reluctance.of(7.0)))
      .build();

    var request = SUBJECT.toRequest(preferences, RouteRequest.defaultValue());

    assertEquals(0.9, request.preferences().bike().walking().speed());
    assertEquals(7.0, request.preferences().bike().walking().reluctance());
    assertEquals(preferences, SUBJECT.toUserPreferences(request));
  }

  @Test
  void theSafetyFactorOfAWalkRequestIsTheSafetyFactorOfTheWalkPreferences() {
    var walkRequest = RouteRequest.defaultValue()
      .copyOf()
      .withPreferences(p -> p.withWalk(w -> w.withSafetyFactor(0.4)))
      .buildDefault();

    var walk = (WalkPreferences) SUBJECT.toUserPreferences(walkRequest);

    assertEquals(Ratio.of(0.4).normalize(), walk.safetyFactor());
  }

  @Test
  void wheelchairRequestsThatDifferOnlyInTheWalkSafetyFactorHaveTheSamePreferences() {
    // The street search does not use the safety factor of a wheelchair request
    var wheelchairRequest = RouteRequest.defaultValue()
      .copyOf()
      .withJourney(j -> j.withWheelchair(true))
      .buildDefault();
    var safeWheelchairRequest = wheelchairRequest
      .copyOf()
      .withPreferences(p -> p.withWalk(w -> w.withSafetyFactor(0.4)))
      .buildDefault();

    assertEquals(
      SUBJECT.toUserPreferences(wheelchairRequest),
      SUBJECT.toUserPreferences(safeWheelchairRequest)
    );
  }

  @Test
  void theSafetyFactorMakesTheSafetyFactorOfTheWalkPreferencesOfTheRequest() {
    var walk = WalkPreferences.of().withSafetyFactor(Ratio.of(0.4).normalize()).build();
    var base = RouteRequest.defaultValue()
      .copyOf()
      .withPreferences(p -> p.withWalk(w -> w.withSafetyFactor(0.2)))
      .buildDefault();

    var walkRequest = SUBJECT.toRequest(walk, RouteRequest.defaultValue());
    var wheelchairRequest = SUBJECT.toRequest(WheelchairPreferences.DEFAULT, base);

    assertEquals(0.4, walkRequest.preferences().walk().safetyFactor());
    // The safety factor of the base request is kept for a wheelchair request
    assertEquals(0.2, wheelchairRequest.preferences().walk().safetyFactor());
    assertEquals(walk, SUBJECT.toUserPreferences(walkRequest));
  }

  @Test
  void theOptimizationTypesOfABikeRequestAreTrianglesWithOneValueOfOne() {
    assertEquals(
      TimeSlopeSafetyTrianglePreference.of(1.0, 0.0, 0.0),
      optimizeOf(VehicleRoutingOptimizeType.SHORTEST_DURATION)
    );
    assertEquals(
      TimeSlopeSafetyTrianglePreference.of(0.0, 1.0, 0.0),
      optimizeOf(VehicleRoutingOptimizeType.FLAT_STREETS)
    );
    assertEquals(
      TimeSlopeSafetyTrianglePreference.of(0.0, 0.0, 1.0),
      optimizeOf(VehicleRoutingOptimizeType.SAFE_STREETS)
    );
  }

  @Test
  void theTriangleOfABikeRequestIsNormalized() {
    var request = RouteRequest.defaultValue()
      .copyOf()
      .withJourney(j -> j.withTransfer(StreetMode.BIKE))
      .withPreferences(p ->
        p.withBike(b ->
          b
            .withOptimizeType(VehicleRoutingOptimizeType.TRIANGLE)
            .withOptimizeTriangle(t -> t.withTime(2.0).withSlope(3.0).withSafety(5.0))
        )
      )
      .buildDefault();

    var bicycle = (BicyclePreferences) SUBJECT.toUserPreferences(request);

    assertEquals(TimeSlopeSafetyTrianglePreference.of(0.2, 0.3, 0.5), bicycle.optimize());
  }

  @Test
  void anAllZeroTriangleOfABikeRequestIsOneThirdEach() {
    var request = RouteRequest.defaultValue()
      .copyOf()
      .withJourney(j -> j.withTransfer(StreetMode.BIKE))
      .withPreferences(p ->
        p.withBike(b ->
          b
            .withOptimizeType(VehicleRoutingOptimizeType.TRIANGLE)
            .withOptimizeTriangle(t -> t.withTime(0.0).withSlope(0.0).withSafety(0.0))
        )
      )
      .buildDefault();

    var bicycle = (BicyclePreferences) SUBJECT.toUserPreferences(request);

    assertEquals(TimeSlopeSafetyTrianglePreference.of(1.0, 1.0, 1.0), bicycle.optimize());
  }

  @Test
  void theOptimizationMakesATriangleRequestAndIsReadBack() {
    var preferences = BicyclePreferences.of()
      .withOptimize(TimeSlopeSafetyTrianglePreference.of(0.2, 0.3, 0.5))
      .build();

    var request = SUBJECT.toRequest(preferences, RouteRequest.defaultValue());

    assertEquals(VehicleRoutingOptimizeType.TRIANGLE, request.preferences().bike().optimizeType());
    assertEquals(0.2, request.preferences().bike().optimizeTriangle().time());
    assertEquals(0.3, request.preferences().bike().optimizeTriangle().slope());
    assertEquals(0.5, request.preferences().bike().optimizeTriangle().safety());
    assertEquals(preferences, SUBJECT.toUserPreferences(request));
  }

  private static TimeSlopeSafetyTrianglePreference optimizeOf(VehicleRoutingOptimizeType type) {
    var request = RouteRequest.defaultValue()
      .copyOf()
      .withJourney(j -> j.withTransfer(StreetMode.BIKE))
      .withPreferences(p -> p.withBike(b -> b.withOptimizeType(type)))
      .buildDefault();
    return ((BicyclePreferences) SUBJECT.toUserPreferences(request)).optimize();
  }
}
