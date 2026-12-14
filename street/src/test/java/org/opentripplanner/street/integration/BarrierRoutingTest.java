package org.opentripplanner.street.integration;

import static com.google.common.truth.Truth.assertThat;
import static org.opentripplanner.street.model.StreetTraversalPermission.ALL;
import static org.opentripplanner.street.model.StreetTraversalPermission.PEDESTRIAN;

import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.locationtech.jts.geom.Coordinate;
import org.opentripplanner.street.api.request.StreetSearchRequest;
import org.opentripplanner.street.model.StreetMode;
import org.opentripplanner.street.model.vertex.StreetVertex;

class BarrierRoutingTest extends GraphRoutingTest {

  private StreetVertex S;
  private StreetVertex E;
  private List<StreetVertex> vertices;

  /// ```
  /// S ── A ── G ── B ── E
  ///      │         │
  ///      C ─────── D
  /// ```
  ///
  /// G is a gate that can only be passed on foot. The detour A-C-D-B is six times as long as
  /// A-G-B.
  @BeforeEach
  void setUp() {
    modelOf(
      new Builder() {
        @Override
        public void build() {
          S = intersection("S", 0, 0);
          var A = intersection("A", 0, 0.0005);
          var G = barrier(1, 0, 0.001, PEDESTRIAN);
          var B = intersection("B", 0, 0.0015);
          E = intersection("E", 0, 0.002);
          var C = intersection("C", -0.0005, 0.0005);
          var D = intersection("D", -0.0005, 0.0015);

          street(S, A, 100, ALL, ALL);
          bothWays("AG street", A, G, 50);
          bothWays("GB street", G, B, 50);
          street(B, E, 100, ALL, ALL);
          street(A, C, 100, ALL, ALL);
          street(C, D, 400, ALL, ALL);
          street(D, B, 100, ALL, ALL);

          vertices = List.of(S, A, G, B, E, C, D);
        }

        private void bothWays(String name, StreetVertex from, StreetVertex to, int length) {
          street(name, from, to, length, ALL);
          street(name, to, from, length, ALL);
        }
      }
    );
  }

  /// Walking the bike is expensive by default, so a cyclist takes a detour rather than walking the
  /// bike through a gate that bicycles may not pass.
  @Test
  void shouldTakeDetourToAvoidWalkingTheBike() {
    var request = StreetSearchRequest.of().withMode(StreetMode.BIKE).build();

    assertThat(DirectStreetSearch.search(S, E, request))
      .containsExactly(
        "BICYCLE SA street",
        "BICYCLE AC street",
        "BICYCLE CD street",
        "BICYCLE DB street",
        "BICYCLE BE street"
      )
      .inOrder();
  }

  /// Access restrictions on barriers are taken into account: the bike is walked through a gate
  /// that bicycles may not pass. With a low reluctance for walking the bike, this is preferred to
  /// the detour.
  @Test
  void shouldWalkTheBikeThroughBarriers() {
    var request = StreetSearchRequest.of()
      .withMode(StreetMode.BIKE)
      .withBike(b -> b.withWalking(w -> w.withReluctance(1d)))
      .build();

    assertThat(DirectStreetSearch.search(S, E, request))
      .containsExactly(
        "BICYCLE SA street",
        "🚲WALK AG street",
        "🚲WALK GB street",
        "BICYCLE BE street"
      )
      .inOrder();
  }

  /// Barriers that cars may not pass are driven around.
  @Test
  void shouldDriveAroundBarriers() {
    assertThat(DirectStreetSearch.search(S, E, carRequest()))
      .containsExactly(
        "CAR SA street",
        "CAR AC street",
        "CAR CD street",
        "CAR DB street",
        "CAR BE street"
      )
      .inOrder();
  }

  /// A destination on a street that leads to a barrier can be reached without passing the
  /// barrier.
  @Test
  void shouldDriveToBarrier() {
    var betweenGAndB = new Coordinate(0.0013, 0);

    assertThat(DirectStreetSearch.search(vertices, E.getCoordinate(), betweenGAndB, carRequest()))
      .containsExactly("TemporaryFreeEdge", "CAR BE street", "CAR GB street", "TemporaryFreeEdge")
      .inOrder();
  }

  /// An origin on a street that leads to a barrier can be left without passing the barrier.
  @Test
  void shouldDriveFromBarrier() {
    var betweenAAndG = new Coordinate(0.0007, 0);

    assertThat(DirectStreetSearch.search(vertices, betweenAAndG, E.getCoordinate(), carRequest()))
      .containsExactly(
        "TemporaryFreeEdge",
        "CAR AG street",
        "CAR AC street",
        "CAR CD street",
        "CAR DB street",
        "CAR BE street",
        "TemporaryFreeEdge"
      )
      .inOrder();
  }

  private static StreetSearchRequest carRequest() {
    return StreetSearchRequest.of().withMode(StreetMode.CAR).build();
  }
}
