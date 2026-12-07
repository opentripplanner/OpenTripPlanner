package org.opentripplanner.routing.algorithm.raptoradapter.router.street;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.opentripplanner.core.model.basic.Cost;
import org.opentripplanner.framework.model.TimeAndCost;
import org.opentripplanner.routing.algorithm.raptoradapter.transit.DefaultAccessEgress;
import org.opentripplanner.routing.algorithm.raptoradapter.transit.RoutingAccessEgress;
import org.opentripplanner.street.api.path.TestVertexArrivalBuilder;

class AccessEgressesTest {

  public static final Duration D3_m = Duration.ofMinutes(3);
  public static final Duration D7_m = Duration.ofMinutes(7);
  private static final RoutingAccessEgress ACCESS_A = new DefaultAccessEgress(
    1,
    TestVertexArrivalBuilder.ofWalking().build()
  ).withPenalty(new TimeAndCost(D3_m, Cost.ZERO));
  private static final RoutingAccessEgress ACCESS_B = new DefaultAccessEgress(
    1,
    TestVertexArrivalBuilder.ofWalking().build()
  ).withPenalty(new TimeAndCost(D7_m, Cost.ZERO));
  private static final RoutingAccessEgress ACCESS_C = new DefaultAccessEgress(
    1,
    TestVertexArrivalBuilder.ofWalking().build()
  );
  private static final List<RoutingAccessEgress> ACCESSES = List.of(ACCESS_A, ACCESS_B, ACCESS_C);
  private static final RoutingAccessEgress EGRESS_A = new DefaultAccessEgress(
    1,
    TestVertexArrivalBuilder.ofWalking().build()
  );
  private static final RoutingAccessEgress EGRESS_B = new DefaultAccessEgress(
    1,
    TestVertexArrivalBuilder.ofWalking().build()
  );
  private static final List<RoutingAccessEgress> EGRESSES = List.of(EGRESS_A, EGRESS_B);

  private final AccessEgresses subject = new AccessEgresses(ACCESSES, EGRESSES);

  @Test
  void getAccesses() {
    assertEquals(ACCESSES, subject.getAccesses());
  }

  @Test
  void getEgresses() {
    assertEquals(EGRESSES, subject.getEgresses());
  }
}
