package org.opentripplanner.street.integration;

import static com.google.common.truth.Truth.assertThat;
import static org.opentripplanner.street.model.StreetTraversalPermission.ALL;

import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.opentripplanner.street.api.request.StreetSearchRequest;
import org.opentripplanner.street.model.StreetMode;
import org.opentripplanner.street.model.edge.StreetEdge;
import org.opentripplanner.street.model.vertex.StreetVertex;
import org.opentripplanner.street.model.vertex.Vertex;

class BicycleRoutingTest extends GraphRoutingTest {

  private StreetVertex S;
  private StreetVertex E;
  private List<StreetEdge> AB;

  /// ```
  /// S ── A ── B ── E
  ///      │    │
  ///      C ── D
  /// ```
  ///
  /// The detour A-C-D-B is three times as long as AB.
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

          street(S, A, 100, ALL, ALL);
          AB = street(A, B, 100, ALL, ALL);
          street(B, E, 100, ALL, ALL);
          street(A, C, 100, ALL, ALL);
          street(C, D, 100, ALL, ALL);
          street(D, B, 100, ALL, ALL);
        }
      }
    );
  }

  /// A street with general no-through-traffic restrictions (`access=destination` in OSM) may not
  /// be used to pass through by bicycle.
  @Test
  void shouldRespectGeneralNoThroughTraffic() {
    AB.forEach(e -> {
      e.setWalkNoThruTraffic(true);
      e.setBicycleNoThruTraffic(true);
      e.setMotorVehicleNoThruTraffic(true);
    });

    assertThat(search(S, E))
      .containsExactly(
        "BICYCLE SA street",
        "BICYCLE AC street",
        "BICYCLE CD street",
        "BICYCLE DB street",
        "BICYCLE BE street"
      )
      .inOrder();
    assertThat(search(E, S))
      .containsExactly(
        "BICYCLE BE street",
        "BICYCLE DB street",
        "BICYCLE CD street",
        "BICYCLE AC street",
        "BICYCLE SA street"
      )
      .inOrder();
  }

  /// A no-through-traffic restriction for motor vehicles (`motor_vehicle=destination` in OSM) does
  /// not apply to bicycles.
  @Test
  void shouldNotRespectMotorVehicleNoThroughTraffic() {
    AB.forEach(e -> e.setMotorVehicleNoThruTraffic(true));

    assertThat(search(S, E))
      .containsExactly("BICYCLE SA street", "BICYCLE AB street", "BICYCLE BE street")
      .inOrder();
    assertThat(search(E, S))
      .containsExactly("BICYCLE BE street", "BICYCLE AB street", "BICYCLE SA street")
      .inOrder();
  }

  private static List<String> search(Vertex from, Vertex to) {
    var request = StreetSearchRequest.of().withMode(StreetMode.BIKE).build();
    return DirectStreetSearch.search(from, to, request);
  }
}
