package org.opentripplanner.street.integration;

import static com.google.common.truth.Truth.assertThat;
import static org.opentripplanner.street.model.StreetTraversalPermission.ALL;

import java.util.List;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.locationtech.jts.geom.Envelope;
import org.opentripplanner.street.api.request.StreetSearchRequest;
import org.opentripplanner.street.api.request.StreetSearchRequestBuilder;
import org.opentripplanner.street.model.StreetMode;
import org.opentripplanner.street.model.edge.StreetEdge;
import org.opentripplanner.street.model.vertex.IntersectionVertex;
import org.opentripplanner.street.model.vertex.StreetVertex;
import org.opentripplanner.street.model.vertex.SubsidiaryVertex;
import org.opentripplanner.street.model.vertex.Vertex;

class CarRoutingTest extends GraphRoutingTest {

  private StreetVertex S;
  private StreetVertex E;
  private StreetVertex G;
  private List<StreetEdge> AB;
  private StreetVertex loopFrom;
  private StreetVertex loopTo;

  /// ```
  ///      G
  ///      │
  ///      F
  ///      │
  /// S ── A ── B ── E
  ///      │    │
  ///      C ── D
  /// ```
  ///
  /// The detour A-C-D-B is three times as long as AB. G and F can only be reached through A.
  @BeforeEach
  void setUp() {
    modelOf(
      new Builder() {
        @Override
        public void build() {
          S = intersection("S", 0, 0);
          var A = intersection("A", 0, 0.0005);
          var B = intersection("B", 0, 0.001);
          E = intersection("E", 0, 0.0015);
          var C = intersection("C", -0.0005, 0.0005);
          var D = intersection("D", -0.0005, 0.001);
          var F = intersection("F", 0.0005, 0.0005);
          G = intersection("G", 0.001, 0.0005);

          street(S, A, 100, ALL, ALL);
          AB = street(A, B, 100, ALL, ALL);
          street(B, E, 100, ALL, ALL);
          street(A, C, 100, ALL, ALL);
          street(C, D, 100, ALL, ALL);
          street(D, B, 100, ALL, ALL);
          street(A, F, 100, ALL, ALL).forEach(e -> e.setMotorVehicleNoThruTraffic(true));
          street(F, G, 100, ALL, ALL).forEach(e -> e.setMotorVehicleNoThruTraffic(true));
        }
      }
    );
  }

  /// A street with general no-through-traffic restrictions (`access=destination` in OSM) may not
  /// be used to pass through by car.
  @Test
  void shouldRespectGeneralNoThroughTraffic() {
    AB.forEach(e -> {
      e.setWalkNoThruTraffic(true);
      e.setBicycleNoThruTraffic(true);
      e.setMotorVehicleNoThruTraffic(true);
    });

    assertDetourAroundAB();
  }

  /// A street with a no-through-traffic restriction for motor vehicles (`motor_vehicle=destination`
  /// in OSM) may not be used to pass through by car.
  @Test
  void shouldRespectMotorVehicleNoThroughTraffic() {
    AB.forEach(e -> e.setMotorVehicleNoThruTraffic(true));

    assertDetourAroundAB();
  }

  /// Leaving a no-through-traffic area from inside it, and entering it to reach a destination
  /// inside it, is allowed. Here the origin or destination G is two streets deep inside the area.
  @Test
  void planningFromNoThroughTrafficPlaceTest() {
    assertThat(search(G, S))
      .containsExactly("CAR FG street", "CAR AF street", "CAR SA street")
      .inOrder();
    assertThat(search(S, G))
      .containsExactly("CAR SA street", "CAR AF street", "CAR FG street")
      .inOrder();
  }

  /// The search tries hard never to visit the same vertex twice: a state usually dominates all
  /// later states at the same vertex. However, there are rare cases where a series of turn
  /// restrictions forces a car to pass a vertex twice. Close to the origin and destination such
  /// loops are allowed.
  ///
  /// ```
  ///      D
  ///      │
  /// S -> A -- B -> C
  ///            ↖   ↓
  ///              E
  /// ```
  ///
  /// Coming from S, a car must go straight on at A, as an "only straight on" turn restriction is
  /// in effect. U-turns are not allowed, so the car must go around the loop B-C-E-B, then back
  /// to A, and from there to D. The restriction is modelled the way OSM import does it: the street
  /// SA ends at a subsidiary vertex of A, from which only AB continues.
  ///
  /// More information: [issue #3393](https://github.com/opentripplanner/OpenTripPlanner/issues/3393)
  @Test
  @DisplayName("car routes can contain loops (traversing the same edge twice)")
  void shouldAllowLoopCausedByTurnRestrictions() {
    modelOf(
      new Builder() {
        @Override
        public void build() {
          var S = intersection("S", 0, 0);
          var A = intersection("A", 0, 0.0005);
          var A_straightOnOnly = new SubsidiaryVertex((IntersectionVertex) A);
          var B = intersection("B", 0, 0.001);
          var C = intersection("C", 0, 0.0015);
          var D = intersection("D", 0.0005, 0.0005);
          var E = intersection("E", -0.0005, 0.00125);

          street("SA street", S, A_straightOnOnly, 100, ALL);
          street("SA street", A, S, 100, ALL);
          street("AB street", A_straightOnOnly, B, 100, ALL);
          street("AB street", A, B, 100, ALL);
          street("AB street", B, A, 100, ALL);
          street("BC street", B, C, 100, ALL);
          street("CE street", C, E, 100, ALL);
          street("EB street", E, B, 100, ALL);
          street("AD street", A, D, 100, ALL);
          street("AD street", D, A, 100, ALL);

          loopFrom = S;
          loopTo = D;
        }
      }
    );

    var closeToOriginAndDestination = new Envelope(-1, 1, -1, 1);
    var path = search(loopFrom, loopTo, b ->
      b.withFromEnvelope(closeToOriginAndDestination).withToEnvelope(closeToOriginAndDestination)
    );
    assertThat(path)
      .containsExactly(
        "CAR SA street",
        "CAR AB street",
        "CAR BC street",
        "CAR CE street",
        "CAR EB street",
        "CAR AB street",
        "CAR AD street"
      )
      .inOrder();

    // Far away from the origin and destination the second visit to B is dominated by the first.
    assertThat(search(loopFrom, loopTo, b -> b)).isEmpty();
  }

  private void assertDetourAroundAB() {
    assertThat(search(S, E))
      .containsExactly(
        "CAR SA street",
        "CAR AC street",
        "CAR CD street",
        "CAR DB street",
        "CAR BE street"
      )
      .inOrder();
    assertThat(search(E, S))
      .containsExactly(
        "CAR BE street",
        "CAR DB street",
        "CAR CD street",
        "CAR AC street",
        "CAR SA street"
      )
      .inOrder();
  }

  private static List<String> search(Vertex from, Vertex to) {
    return search(from, to, b -> b);
  }

  private static List<String> search(
    Vertex from,
    Vertex to,
    UnaryOperator<StreetSearchRequestBuilder> body
  ) {
    var request = body.apply(StreetSearchRequest.of().withMode(StreetMode.CAR)).build();
    return DirectStreetSearch.search(from, to, request);
  }
}
