package org.opentripplanner.routing.algorithm.raptoradapter.transit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.opentripplanner.core.model.basic.Cost;
import org.opentripplanner.framework.model.TimeAndCost;
import org.opentripplanner.raptor.spi.RaptorConstants;
import org.opentripplanner.raptor.spi.RaptorCostConverter;
import org.opentripplanner.routing.cost.CostLimit;
import org.opentripplanner.street.api.path.TestVertexArrivalBuilder;
import org.opentripplanner.street.api.path.VertexArrival;

class DefaultAccessEgressTest {

  private static final int STOP = 5;
  private static final int DURATION = 600;
  private static final Cost COST = Cost.costOfSeconds(1200);
  private static final VertexArrival ARRIVAL = TestVertexArrivalBuilder.ofWalking()
    .withDurationSeconds(DURATION)
    .withGeneralizedCost(COST)
    .build();
  public static final Duration TIME_PENALTY = Duration.ofSeconds(1);
  public static final Cost COST_PENALTY = Cost.costOfSeconds(11);
  public static final TimeAndCost PENALTY = new TimeAndCost(TIME_PENALTY, COST_PENALTY);

  private final DefaultAccessEgress subject = new DefaultAccessEgress(STOP, ARRIVAL);
  private final RoutingAccessEgress subjectWithPenalty = subject.withPenalty(PENALTY);

  @Test
  void canNotAddPenaltyTwice() {
    assertThrows(IllegalStateException.class, () -> subjectWithPenalty.withPenalty(PENALTY));
  }

  @Test
  void durationInSeconds() {
    assertEquals(DURATION, subject.durationInSeconds());
    assertEquals(DURATION, subjectWithPenalty.durationInSeconds());
  }

  @Test
  void timePenalty() {
    int expected = (int) TIME_PENALTY.toSeconds();
    assertEquals(RaptorConstants.TIME_NOT_SET, subject.timePenalty());
    assertEquals(expected, subjectWithPenalty.timePenalty());
  }

  @Test
  void stop() {
    assertEquals(STOP, subject.stop());
  }

  @Test
  void generalizedCost() {
    int expected = COST.toCentiSeconds();
    assertEquals(expected, subject.c1());
    assertEquals(expected + COST_PENALTY.toCentiSeconds(), subjectWithPenalty.c1());
  }

  @Test
  void hasOpeningHours() {
    assertFalse(subject.hasOpeningHours());
  }

  /**
   * A long access leg — e.g. a walk over steep, wheelchair-inaccessible stairs — can accumulate a
   * generalized cost so large that converting it straight to Raptor's {@code int} cost overflows to
   * a negative value, crashing the whole request (issue #7679). The cost must instead be capped to
   * {@link CostLimit#MAX_COST} so a valid (finite, non-negative) cost is produced.
   */
  @Test
  void generalizedCostDoesNotOverflow() {
    var arrival = TestVertexArrivalBuilder.ofWalking()
      .withGeneralizedCost(Cost.costOfSeconds(CostLimit.MAX_COST + 1))
      .build();

    var subject = new DefaultAccessEgress(STOP, arrival);

    assertEquals(RaptorCostConverter.toRaptorCost((double) CostLimit.MAX_COST), subject.c1());
    assertTrue(subject.c1() > 0, "capped access cost must stay positive");
  }

  @Test
  void containsModeCar() {
    assertFalse(subject.containsModeCar());
    assertTrue(
      new DefaultAccessEgress(0, TestVertexArrivalBuilder.ofDriving().build()).containsModeCar()
    );
  }

  @Test
  void isRentingVehicleFromStation() {
    assertFalse(subject.isRentingVehicleFromStation());
    var rental = TestVertexArrivalBuilder.ofCarRental().build();
    assertTrue(new DefaultAccessEgress(0, rental).isRentingVehicleFromStation());
  }

  @Test
  void containsModeWalkOnly() {
    var walk = TestVertexArrivalBuilder.ofWalking().build();
    var subject = new DefaultAccessEgress(0, walk);
    assertTrue(subject.isWalkOnly());

    var carRental = TestVertexArrivalBuilder.ofCarRental().build();
    subject = new DefaultAccessEgress(0, carRental);
    assertFalse(subject.isWalkOnly());
  }

  @Test
  void penalty() {
    assertEquals(TimeAndCost.ZERO, subject.penalty());
    assertEquals(PENALTY, subjectWithPenalty.penalty());
  }

  @Test
  void earliestDepartureTime() {
    assertEquals(89, subject.earliestDepartureTime(89));
  }

  @Test
  void latestArrivalTime() {
    assertEquals(89, subject.latestArrivalTime(89));
  }

  @Test
  void testToString() {
    assertEquals("Walk 10m C₁1_200 ~ 5", subject.toString());
    assertEquals("Walk 10m C₁1_211 Pₜ1 w/penalty(1s $11) ~ 5", subjectWithPenalty.toString());
  }
}
