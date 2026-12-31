package org.opentripplanner.routing.algorithm.raptoradapter.router.street;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.opentripplanner.core.model.basic.Cost;
import org.opentripplanner.core.model.time.TimePenalty;
import org.opentripplanner.routing.algorithm.raptoradapter.transit.DefaultAccessEgress;
import org.opentripplanner.routing.algorithm.raptoradapter.transit.RoutingAccessEgress;
import org.opentripplanner.routing.api.request.framework.TimeAndCostPenalty;
import org.opentripplanner.routing.api.request.framework.TimeAndCostPenaltyForEnum;
import org.opentripplanner.street.api.path.TestVertexArrival;
import org.opentripplanner.street.model.StreetMode;
import org.opentripplanner.utils.time.DurationUtils;

class AccessEgressPenaltyDecoratorTest {

  private static final int DURATION_CAR_RENTAL = 45;
  private static final int DURATION_WALKING = 135;
  private static final Duration D10_m = DurationUtils.duration("10m");
  private static final RoutingAccessEgress WALK = ofWalking(DURATION_WALKING);
  private static final RoutingAccessEgress CAR_RENTAL = ofCarRental(DURATION_CAR_RENTAL);
  private static final TimeAndCostPenalty PENALTY = new TimeAndCostPenalty(
    TimePenalty.of(D10_m, 1.5),
    2.0
  );

  // We use the penalty to calculate the expected value, this is not pure, but the
  // TimeAndCostPenalty is unit-tested elsewhere.
  private static final RoutingAccessEgress EXP_WALK_W_PENALTY = WALK.withPenalty(
    PENALTY.calculate(DURATION_WALKING)
  );
  private static final RoutingAccessEgress EXP_CAR_RENTAL_W_PENALTY = CAR_RENTAL.withPenalty(
    PENALTY.calculate(DURATION_CAR_RENTAL)
  );

  @BeforeAll
  static void verifyTestSetup() {
    assertEquals(
      "Walk 2m15s C₁238_035 Pₜ803 w/penalty(13m23s $1606) ~ 1",
      EXP_WALK_W_PENALTY.toString()
    );
    assertEquals(
      "Walk 45s C₁237_887 Pₜ668 w/penalty(11m8s $1336) ~ 1",
      EXP_CAR_RENTAL_W_PENALTY.toString()
    );
  }

  private static List<Arguments> decorateCarRentalTestCase() {
    return List.of(
      Arguments.of(List.of(), List.of()),
      Arguments.of(List.of(WALK), List.of(WALK)),
      Arguments.of(List.of(EXP_CAR_RENTAL_W_PENALTY), List.of(CAR_RENTAL)),
      Arguments.of(List.of(WALK, EXP_CAR_RENTAL_W_PENALTY), List.of(WALK, CAR_RENTAL))
    );
  }

  @ParameterizedTest
  @MethodSource("decorateCarRentalTestCase")
  void decorateCarRentalTest(List<RoutingAccessEgress> expected, List<RoutingAccessEgress> input) {
    var subject = new AccessEgressPenaltyDecorator(
      StreetMode.CAR_RENTAL,
      StreetMode.WALK,
      TimeAndCostPenaltyForEnum.of(StreetMode.class).with(StreetMode.CAR_RENTAL, PENALTY).build()
    );

    // Only access is decorated, since egress mode is WALK
    assertEquals(expected, subject.decorateAccess(input));
    assertEquals(input, subject.decorateEgress(input));
  }

  private static List<Arguments> decorateWalkTestCase() {
    return List.of(
      Arguments.of(List.of(), List.of()),
      Arguments.of(List.of(EXP_WALK_W_PENALTY), List.of(WALK))
    );
  }

  @ParameterizedTest
  @MethodSource("decorateWalkTestCase")
  void decorateWalkTest(List<RoutingAccessEgress> expected, List<RoutingAccessEgress> input) {
    var subject = new AccessEgressPenaltyDecorator(
      StreetMode.CAR_RENTAL,
      StreetMode.WALK,
      TimeAndCostPenaltyForEnum.of(StreetMode.class).with(StreetMode.WALK, PENALTY).build()
    );

    // Only egress is decorated, since access mode is not WALKING (but CAR_RENTAL)
    assertEquals(expected, subject.decorateAccess(input));
    assertEquals(expected, subject.decorateEgress(input));
  }

  /**
   * Waiting at via locations is not traveling, so it is left out of the penalty.
   */
  @Test
  void penaltyIsCalculatedFromTheTimeSpentTraveling() {
    int waitingSeconds = 600;
    var withWaiting = new DefaultAccessEgress(
      1,
      TestVertexArrival.ofCarRental()
        .withDurationSeconds(DURATION_CAR_RENTAL + waitingSeconds)
        .withWaitingSeconds(waitingSeconds)
        .build()
    );
    var subject = new AccessEgressPenaltyDecorator(
      StreetMode.CAR_RENTAL,
      StreetMode.WALK,
      TimeAndCostPenaltyForEnum.of(StreetMode.class).with(StreetMode.CAR_RENTAL, PENALTY).build()
    );

    var result = subject.decorateAccess(List.of(withWaiting));

    assertEquals(PENALTY.calculate(DURATION_CAR_RENTAL), result.iterator().next().penalty());
  }

  @Test
  void doNotDecorateAnyIfNoPenaltyIsSet() {
    // Set penalty on BIKE, should not have an effect on the decoration
    var input = List.of(WALK, CAR_RENTAL);

    var subject = new AccessEgressPenaltyDecorator(
      StreetMode.CAR_RENTAL,
      StreetMode.WALK,
      TimeAndCostPenaltyForEnum.of(StreetMode.class).with(StreetMode.BIKE, PENALTY).build()
    );

    assertSame(input, subject.decorateAccess(input));
    assertSame(input, subject.decorateEgress(input));
  }

  @Test
  void filterEgress() {}

  private static RoutingAccessEgress ofCarRental(int duration) {
    return new DefaultAccessEgress(
      1,
      TestVertexArrival.ofCarRental()
        .withDurationSeconds(duration)
        .withGeneralizedCost(Cost.costOfSeconds(236_551))
        .build()
    );
  }

  private static RoutingAccessEgress ofWalking(int duration) {
    return new DefaultAccessEgress(
      1,
      TestVertexArrival.ofWalking()
        .withDurationSeconds(duration)
        .withGeneralizedCost(Cost.costOfSeconds(236_429))
        .build()
    );
  }
}
