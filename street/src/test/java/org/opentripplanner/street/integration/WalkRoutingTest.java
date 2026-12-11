package org.opentripplanner.street.integration;

import static com.google.common.truth.Truth.assertThat;
import static org.opentripplanner.street.model.StreetModelFactory.intersectionVertex;
import static org.opentripplanner.street.model.StreetTraversalPermission.ALL;
import static org.opentripplanner.street.model.StreetTraversalPermission.PEDESTRIAN;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.LineString;
import org.opentripplanner.street.api.request.StreetSearchRequest;
import org.opentripplanner.street.geometry.GeometryUtils;
import org.opentripplanner.street.model.StreetMode;
import org.opentripplanner.street.model.StreetTraversalPermission;
import org.opentripplanner.street.model.edge.StreetEdgeBuilder;
import org.opentripplanner.street.model.vertex.StreetVertex;

class WalkRoutingTest {

  /// Two one-way streets form a roundabout: `AB street` leads from A to B north of `BA street`,
  /// which leads back from B to A. Both may be walked in either direction.
  ///
  /// ```
  ///      AB street ->
  ///    /--------------\
  ///   A                B
  ///    \--------------/
  ///      <- BA street
  /// ```
  private final StreetVertex A = intersectionVertex("A", 0, 0);
  private final StreetVertex B = intersectionVertex("B", 0, 0.002);

  {
    oneWayStreet("AB street", A, new Coordinate(0.001, 0.0005), B);
    oneWayStreet("BA street", B, new Coordinate(0.001, -0.0005), A);
  }

  /// A walk from a point on the first street of a roundabout to a point on the second must be
  /// possible, even though both streets connect the same two intersections. The temporary edges
  /// at the origin and destination are split from different streets, so they are not each
  /// other's reverse.
  ///
  /// See [issue #5706](https://github.com/opentripplanner/OpenTripPlanner/issues/5706).
  @Test
  void shouldRouteAroundRoundabout() {
    var onAB = new Coordinate(0.0016, 0.0002);
    var onBA = new Coordinate(0.0016, -0.0002);

    assertThat(search(onAB, onBA))
      .containsExactly("TemporaryFreeEdge", "WALK AB street", "WALK BA street", "TemporaryFreeEdge")
      .inOrder();
    assertThat(search(onBA, onAB))
      .containsExactly("TemporaryFreeEdge", "WALK BA street", "WALK AB street", "TemporaryFreeEdge")
      .inOrder();
  }

  private List<String> search(Coordinate from, Coordinate to) {
    var request = StreetSearchRequest.of().withMode(StreetMode.WALK).build();
    return DirectStreetSearch.search(List.of(A, B), from, to, request);
  }

  /// Creates a street that cars and bicycles may only use from `from` to `to`, but which can be
  /// walked in both directions. It bends through `via`.
  private static void oneWayStreet(
    String name,
    StreetVertex from,
    Coordinate via,
    StreetVertex to
  ) {
    var geometry = GeometryUtils.makeLineString(from.getCoordinate(), via, to.getCoordinate());
    street(name, from, to, geometry, ALL, false);
    street(name, to, from, geometry.reverse(), PEDESTRIAN, true);
  }

  private static void street(
    String name,
    StreetVertex from,
    StreetVertex to,
    LineString geometry,
    StreetTraversalPermission permission,
    boolean back
  ) {
    new StreetEdgeBuilder<>()
      .withFromVertex(from)
      .withToVertex(to)
      .withGeometry(geometry)
      .withName(name)
      .withMeterLength(250)
      .withPermission(permission)
      .withBack(back)
      .buildAndConnect();
  }
}
