package org.opentripplanner.street.integration;

import static com.google.common.collect.Iterables.filter;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.locationtech.jts.linearref.LinearLocation;
import org.opentripplanner.core.model.i18n.NonLocalizedString;
import org.opentripplanner.model.GenericLocation;
import org.opentripplanner.routing.api.request.RouteRequest;
import org.opentripplanner.routing.linking.LinkingContextFactory;
import org.opentripplanner.routing.linking.SameEdgeAdjuster;
import org.opentripplanner.routing.linking.VertexLinkerTestFactory;
import org.opentripplanner.routing.linking.internal.VertexCreationService;
import org.opentripplanner.routing.linking.mapping.LinkingContextRequestMapper;
import org.opentripplanner.street.api.path.StreetLeg;
import org.opentripplanner.street.api.request.StreetSearchRequest;
import org.opentripplanner.street.geometry.GeometryUtils;
import org.opentripplanner.street.graph.Graph;
import org.opentripplanner.street.linking.DisposableEdgeCollection;
import org.opentripplanner.street.linking.TemporaryVerticesContainer;
import org.opentripplanner.street.model.StreetModelForTest;
import org.opentripplanner.street.model.StreetTraversalPermission;
import org.opentripplanner.street.model.edge.Edge;
import org.opentripplanner.street.model.edge.StreetEdge;
import org.opentripplanner.street.model.edge.StreetEdgeBuilder;
import org.opentripplanner.street.model.vertex.IntersectionVertex;
import org.opentripplanner.street.model.vertex.TemporaryStreetLocation;
import org.opentripplanner.street.model.vertex.Vertex;
import org.opentripplanner.street.search.EuclideanRemainingWeightHeuristic;
import org.opentripplanner.street.search.StreetSearchBuilder;
import org.opentripplanner.street.service.streetdetails.internal.DefaultStreetDetailsRepository;
import org.opentripplanner.street.service.streetdetails.internal.DefaultStreetDetailsService;
import org.opentripplanner.streetadapter.StreetSearchRequestMapper;
import org.opentripplanner.streetadapter.VertexFactory;
import org.opentripplanner.transit.service.NoopSiteResolver;

public class EdgeSplittingTest {

  private Graph graph;
  private StreetEdge bottom;
  private StreetEdge left;
  private StreetEdge right;
  private StreetEdge leftBack;
  private IntersectionVertex br;
  private IntersectionVertex tr;
  private IntersectionVertex bl;
  private IntersectionVertex tl;

  @BeforeEach
  public void setUp() {
    graph = new Graph();
    var factory = new VertexFactory(graph);
    // a 0.1 degree x 0.1 degree square
    tl = factory.intersection("tl", -74.01, 40.01);
    tr = factory.intersection("tr", -74.0, 40.01);
    bl = factory.intersection("bl", -74.01, 40.0);
    br = factory.intersection("br", -74.00, 40.0);

    var top = new StreetEdgeBuilder<>()
      .withFromVertex(tl)
      .withToVertex(tr)
      .withGeometry(GeometryUtils.makeLineString(-74.01, 40.01, -74.0, 40.01))
      .withName("top")
      .withMeterLength(1500)
      .withPermission(StreetTraversalPermission.ALL)
      .withBack(false)
      .buildAndConnect();
    bottom = new StreetEdgeBuilder<>()
      .withFromVertex(br)
      .withToVertex(bl)
      .withGeometry(GeometryUtils.makeLineString(-74.01, 40.0, -74.0, 40.0))
      .withName("bottom")
      .withMeterLength(1500)
      .withPermission(StreetTraversalPermission.ALL)
      .withBack(false)
      .buildAndConnect();
    left = new StreetEdgeBuilder<>()
      .withFromVertex(bl)
      .withToVertex(tl)
      .withGeometry(GeometryUtils.makeLineString(-74.01, 40.0, -74.01, 40.01))
      .withName("left")
      .withMeterLength(1500)
      .withPermission(StreetTraversalPermission.ALL)
      .withBack(false)
      .buildAndConnect();
    right = new StreetEdgeBuilder<>()
      .withFromVertex(br)
      .withToVertex(tr)
      .withGeometry(GeometryUtils.makeLineString(-74.0, 40.0, -74.0, 40.01))
      .withName("right")
      .withMeterLength(1500)
      .withPermission(StreetTraversalPermission.PEDESTRIAN)
      .withBack(false)
      .buildAndConnect();

    new StreetEdgeBuilder<>()
      .withFromVertex(tr)
      .withToVertex(tl)
      .withGeometry(top.getGeometry().reverse())
      .withName("topBack")
      .withMeterLength(1500)
      .withPermission(StreetTraversalPermission.ALL)
      .withBack(true)
      .buildAndConnect();
    new StreetEdgeBuilder<>()
      .withFromVertex(br)
      .withToVertex(bl)
      .withGeometry(bottom.getGeometry().reverse())
      .withName("bottomBack")
      .withMeterLength(1500)
      .withPermission(StreetTraversalPermission.ALL)
      .withBack(true)
      .buildAndConnect();
    leftBack = new StreetEdgeBuilder<>()
      .withFromVertex(tl)
      .withToVertex(bl)
      .withGeometry(left.getGeometry().reverse())
      .withName("leftBack")
      .withMeterLength(1500)
      .withPermission(StreetTraversalPermission.ALL)
      .withBack(true)
      .buildAndConnect();

    //Linkers aren't run otherwise in testNetworkLinker
    graph.hasStreets = true;

    graph.index();
  }

  @Test
  public void testRouteToSameEdge() {
    HashSet<Edge> turns = new HashSet<>();
    turns.add(left);
    turns.add(leftBack);

    TemporaryStreetLocation start = StreetModelForTest.createTemporaryStreetLocationForTest(
      new NonLocalizedString("start"),
      filter(turns, StreetEdge.class),
      new LinearLocation(0, 0.4).getCoordinate(left.getGeometry()),
      false
    );

    TemporaryStreetLocation end = StreetModelForTest.createTemporaryStreetLocationForTest(
      new NonLocalizedString("end"),
      filter(turns, StreetEdge.class),
      new LinearLocation(0, 0.8).getCoordinate(left.getGeometry()),
      true
    );

    DisposableEdgeCollection connection = SameEdgeAdjuster.adjust(start, end, graph);

    assertEquals(start.getX(), end.getX(), 0.0001);
    assertTrue(start.getY() < end.getY());

    Collection<Edge> edges = end.getIncoming();

    assertEquals(3, edges.size());

    var request = StreetSearchRequest.of().build();

    var leg = route(request, Set.of(start), Set.of(end));
    // Directly along the edge, without leaving it: 0.4 x 1500m
    assertEquals(List.of("left"), streetNames(leg));
    assertEquals(600, leg.distanceMeters(), 0.01);
    connection.disposeEdges();
  }

  @Test
  public void testRouteToSameEdgeBackwards() {
    // Sits only on the leftmost edge, not on its reverse.
    HashSet<Edge> turns = new HashSet<>();
    turns.add(left);

    TemporaryStreetLocation start = StreetModelForTest.createTemporaryStreetLocationForTest(
      new NonLocalizedString("start"),
      filter(turns, StreetEdge.class),
      new LinearLocation(0, 0.8).getCoordinate(left.getGeometry()),
      false
    );

    TemporaryStreetLocation end = StreetModelForTest.createTemporaryStreetLocationForTest(
      new NonLocalizedString("end"),
      filter(turns, StreetEdge.class),
      new LinearLocation(0, 0.4).getCoordinate(left.getGeometry()),
      true
    );

    DisposableEdgeCollection connection = SameEdgeAdjuster.adjust(start, end, graph);

    assertEquals(start.getX(), end.getX(), 0.001);
    assertTrue(start.getY() > end.getY());

    Collection<Edge> edges = end.getIncoming();
    assertEquals(1, edges.size());

    var request = StreetSearchRequest.of().build();

    var leg = route(request, Set.of(start), Set.of(end));
    // The edge is one-way, so the path goes up to tl, back down leftBack and up again:
    // 0.2 x 1500m + 1500m + 0.4 x 1500m
    assertEquals(List.of("start", "leftBack", "end"), streetNames(leg));
    assertEquals(2400, leg.distanceMeters(), 0.01);
    connection.disposeEdges();
  }

  @Test
  public void testTemporaryVerticesContainer() {
    // test that it is possible to travel between two splits on the same street
    var from = GenericLocation.fromCoordinate(40.004, -74.0);
    var to = GenericLocation.fromCoordinate(40.008, -74.0);
    RouteRequest walking = RouteRequest.of().withFrom(from).withTo(to).buildRequest();

    try (var temporaryVerticesContainer = new TemporaryVerticesContainer()) {
      var vertexLinker = VertexLinkerTestFactory.of(graph);
      var vertexCreationService = new VertexCreationService(vertexLinker);
      var linkingContextFactory = new LinkingContextFactory(
        graph,
        vertexCreationService,
        new NoopSiteResolver()
      );
      var linkingRequest = LinkingContextRequestMapper.map(walking);
      var linkingContext = linkingContextFactory.create(temporaryVerticesContainer, linkingRequest);
      var fromVertices = linkingContext.findVertices(from);
      assertFalse(fromVertices.isEmpty());
      var toVertices = linkingContext.findVertices(to);
      assertFalse(toVertices.isEmpty());
      var leg = route(StreetSearchRequestMapper.map(walking).build(), fromVertices, toVertices);
      // Between the two splits, without detouring via the other streets: 0.4 x 1500m
      assertEquals(List.of("right"), streetNames(leg));
      assertEquals(600, leg.distanceMeters(), 0.01);
    }
  }

  /// Route between the vertices and return the single leg of the best path.
  private static StreetLeg route(StreetSearchRequest request, Set<Vertex> from, Set<Vertex> to) {
    var paths = StreetSearchBuilder.of()
      .withHeuristic(new EuclideanRemainingWeightHeuristic())
      .withRequest(request)
      .withFrom(from)
      .withTo(to)
      .getPathsToTarget();
    assertFalse(paths.isEmpty(), "There must be a path from start to end");
    var legs = paths
      .getFirst()
      .computeLegs(0, new DefaultStreetDetailsService(new DefaultStreetDetailsRepository()));
    assertEquals(1, legs.size());
    return legs.getFirst();
  }

  private static List<String> streetNames(StreetLeg leg) {
    return leg
      .computeSteps()
      .stream()
      .map(step -> step.directionText().toString())
      .toList();
  }
}
