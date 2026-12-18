package org.opentripplanner.street.stopdistance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.opentripplanner.core.model.id.FeedScopedIdFactory.id;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.street.api.stopdistance.StopDistance;
import org.opentripplanner.street.graph.Graph;
import org.opentripplanner.street.model.StreetModelFactory;
import org.opentripplanner.street.model.edge.StreetTransitStopLink;
import org.opentripplanner.street.model.vertex.IntersectionVertex;
import org.opentripplanner.street.model.vertex.TransitStopVertex;

class DefaultStopDistanceCalculatorTest {

  private static final double RADIUS = 1000;
  private static final double MAX_STREET_DISTANCE = 5000;

  private static final FeedScopedId A = id("A");
  private static final FeedScopedId B = id("B");
  private static final FeedScopedId C = id("C");
  private static final FeedScopedId UNLINKED = id("unlinked");
  private static final FeedScopedId FAR_AWAY = id("far-away");

  private final Graph graph = new Graph();

  /// The street network:
  ///
  /// - A and B are connected by a direct street.
  /// - C is close to A, but only reachable through a detour via X.
  /// - UNLINKED is close to A, but not connected to any street.
  /// - FAR_AWAY is connected, but outside the straight-line radius.
  private DefaultStopDistanceCalculator calculator() {
    var sa = intersection("SA", 60.0, 10.0);
    var sb = intersection("SB", 60.0, 10.002);
    var sc = intersection("SC", 60.002, 10.0);
    var sx = intersection("SX", 60.0, 10.01);
    var sf = intersection("SF", 60.02, 10.0);

    street(sa, sb);
    street(sa, sx);
    street(sx, sc);
    street(sa, sf);

    stop(A, 60.0, 10.0, sa);
    stop(B, 60.0, 10.002, sb);
    stop(C, 60.002, 10.0, sc);
    stop(UNLINKED, 59.999, 10.0, null);
    stop(FAR_AWAY, 60.02, 10.0, sf);

    graph.index();
    return new DefaultStopDistanceCalculator(graph, RADIUS, MAX_STREET_DISTANCE);
  }

  @Test
  void calculate() {
    var result = byDestination(calculator().calculate(A));

    assertTrue(result.get(B).isRouted());
    assertTrue(result.get(C).isRouted());
    assertFalse(result.get(UNLINKED).isRouted());
    assertEquals(3, result.size());

    var ab = result.get(B);
    assertEquals(A, ab.fromStop());
    assertEquals(ab.directDistanceMeters(), ab.streetDistanceMeters(), 1.0);
    assertTrue(ab.ratio() < 1.01);

    var ac = result.get(C);
    assertTrue(ac.ratio() > 2, "Detour expected, but ratio was " + ac.ratio());
  }

  @Test
  void streetDistanceLimit() {
    var sa = intersection("SA", 60.0, 10.0);
    var sb = intersection("SB", 60.0, 10.002);
    var sx = intersection("SX", 60.05, 10.0);
    street(sa, sx);
    street(sx, sb);
    stop(A, 60.0, 10.0, sa);
    stop(B, 60.0, 10.002, sb);

    graph.index();

    // The only route from A to B is more than 10 km long
    var calculator = new DefaultStopDistanceCalculator(graph, RADIUS, MAX_STREET_DISTANCE);
    var result = calculator.calculate(A);

    assertEquals(1, result.size());
    assertFalse(result.getFirst().isRouted());
  }

  @Test
  void unknownOrigin() {
    var calculator = calculator();
    assertThrows(NullPointerException.class, () -> calculator.calculate(id("unknown")));
  }

  private static Map<FeedScopedId, StopDistance> byDestination(List<StopDistance> distances) {
    return distances.stream().collect(Collectors.toMap(StopDistance::toStop, Function.identity()));
  }

  private IntersectionVertex intersection(String label, double lat, double lon) {
    var v = StreetModelFactory.intersectionVertex(label, lat, lon);
    graph.addVertex(v);
    return v;
  }

  private static void street(IntersectionVertex a, IntersectionVertex b) {
    StreetModelFactory.streetEdge(a, b);
    StreetModelFactory.streetEdge(b, a);
  }

  private void stop(FeedScopedId id, double lat, double lon, IntersectionVertex linkTo) {
    var stop = TransitStopVertex.of().withId(id).withCoordinate(lat, lon).build();
    graph.addVertex(stop);
    if (linkTo != null) {
      StreetTransitStopLink.createStreetTransitStopLink(stop, linkTo);
      StreetTransitStopLink.createStreetTransitStopLink(linkTo, stop);
    }
  }
}
