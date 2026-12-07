package org.opentripplanner.street.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.opentripplanner.street.integration.TurnRestrictionTest.getParentLabelString;

import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.LineString;
import org.opentripplanner.astar.model.ShortestPathTree;
import org.opentripplanner.graph_builder.module.TurnRestrictionModule;
import org.opentripplanner.street.api.path.StreetPath;
import org.opentripplanner.street.api.path.TestStreetPathHelper;
import org.opentripplanner.street.api.request.StreetSearchRequest;
import org.opentripplanner.street.geometry.GeometryUtils;
import org.opentripplanner.street.graph.Graph;
import org.opentripplanner.street.model.StreetMode;
import org.opentripplanner.street.model.StreetModelForTest;
import org.opentripplanner.street.model.StreetTraversalPermission;
import org.opentripplanner.street.model.TurnRestriction;
import org.opentripplanner.street.model.TurnRestrictionType;
import org.opentripplanner.street.model.edge.Edge;
import org.opentripplanner.street.model.edge.StreetEdge;
import org.opentripplanner.street.model.edge.StreetEdgeBuilder;
import org.opentripplanner.street.model.vertex.StreetVertex;
import org.opentripplanner.street.model.vertex.Vertex;
import org.opentripplanner.street.path.DefaultStreetPath;
import org.opentripplanner.street.search.EuclideanRemainingWeightHeuristic;
import org.opentripplanner.street.search.StreetSearchBuilder;
import org.opentripplanner.street.search.TraverseMode;
import org.opentripplanner.street.search.TraverseModeSet;
import org.opentripplanner.street.search.intersection_model.ConstantIntersectionTraversalCalculator;
import org.opentripplanner.street.search.intersection_model.IntersectionTraversalCalculator;
import org.opentripplanner.street.search.state.State;
import org.opentripplanner.street.service.osminfo.OsmInfoGraphBuildRepository;
import org.opentripplanner.street.service.osminfo.internal.DefaultOsmInfoGraphBuildRepository;

public class TurnCostTest {

  private Vertex topRight;

  private Vertex bottomLeft;

  private IntersectionTraversalCalculator calculator;

  @BeforeEach
  public void before() {
    // Graph for a fictional grid city with turn restrictions
    StreetVertex maple1 = vertex("maple_1st", 2.0, 2.0);
    StreetVertex maple2 = vertex("maple_2nd", 1.0, 2.0);
    StreetVertex maple3 = vertex("maple_3rd", 0.0, 2.0);

    StreetVertex main1 = vertex("main_1st", 2.0, 1.0);
    StreetVertex main2 = vertex("main_2nd", 1.0, 1.0);
    StreetVertex main3 = vertex("main_3rd", 0.0, 1.0);

    StreetVertex broad1 = vertex("broad_1st", 2.0, 0.0);
    StreetVertex broad2 = vertex("broad_2nd", 1.0, 0.0);
    StreetVertex broad3 = vertex("broad_3rd", 0.0, 0.0);

    // Each block along the main streets has unit length and is one-way
    edge(maple1, maple2, 100.0, false);
    edge(maple2, maple3, 100.0, false);

    StreetEdge main1_2 = edge(main1, main2, 100.0, false);
    StreetEdge main2_3 = edge(main2, main3, 100.0, false);

    edge(broad1, broad2, 100.0, false);
    StreetEdge broad2_3 = edge(broad2, broad3, 100.0, false);

    // Each cross-street connects
    StreetEdge maple_main1 = edge(maple1, main1, 50.0, false);
    edge(main1, broad1, 100.0, false);

    StreetEdge maple_main2 = edge(maple2, main2, 50.0, false);
    StreetEdge main_broad2 = edge(main2, broad2, 50.0, false);

    edge(maple3, main3, 100.0, false);
    edge(main3, broad3, 100.0, false);

    var osmInfoGraphBuildRepository = new DefaultOsmInfoGraphBuildRepository();
    // Turn restrictions are only for driving modes.
    // - can't turn from 1st onto Main.
    // - can't turn from 2nd onto Main.
    // - can't turn from 2nd onto Broad.
    DisallowTurn(osmInfoGraphBuildRepository, maple_main1, main1_2);
    DisallowTurn(osmInfoGraphBuildRepository, maple_main2, main2_3);
    DisallowTurn(osmInfoGraphBuildRepository, main_broad2, broad2_3);

    // Hold onto some vertices for the tests
    topRight = maple1;
    bottomLeft = broad3;

    Graph graph = StreetModelForTest.makeGraph(topRight);
    TurnRestrictionModule turnRestrictionModule = new TurnRestrictionModule(
      graph,
      osmInfoGraphBuildRepository
    );
    turnRestrictionModule.buildGraph();

    // Turn costs are all 0 by default.
    calculator = new ConstantIntersectionTraversalCalculator(0.0);
  }

  @Test
  public void testForwardDefaultNoTurnCosts() {
    // Without turn costs, this path costs 2x100 + 2x50 = 300.
    checkForwardRouteDuration(StreetMode.WALK, topRight, bottomLeft, 300);
  }

  @Test
  public void testForwardDefaultConstTurnCosts() {
    calculator = new ConstantIntersectionTraversalCalculator(10.0);

    // Without turn costs, this path costs 2x100 + 2x50 = 300.
    // Since we traverse 3 intersections, the total cost should be 330.
    StreetPath path = checkForwardRouteDuration(StreetMode.WALK, topRight, bottomLeft, 330);

    // The intersection traversal cost should be applied to the state *after*
    // the intersection itself.
    List<State> states = TestStreetPathHelper.states(path);
    assertEquals(5, states.size());

    assertEquals("maple_1st", states.get(0).getVertex().getLabelString());
    assertEquals("main_1st", states.get(1).getVertex().getLabelString());
    assertEquals("main_2nd", states.get(2).getVertex().getLabelString());
    assertEquals("broad_2nd", states.get(3).getVertex().getLabelString());
    assertEquals("broad_3rd", states.get(4).getVertex().getLabelString());

    assertEquals(0, states.get(0).getElapsedTimeSeconds());
    // maple_main1 = 50
    assertEquals(50, states.get(1).getElapsedTimeSeconds());
    // main1_2 = 100
    assertEquals(160, states.get(2).getElapsedTimeSeconds());
    // main_broad2 = 50
    assertEquals(220, states.get(3).getElapsedTimeSeconds());
    // broad2_3 = 100
    assertEquals(330, states.get(4).getElapsedTimeSeconds());
  }

  @Test
  public void testForwardCarNoTurnCosts() {
    // Without turn costs, this path costs 3x100 + 1x50 = 300.
    StreetPath path = checkForwardRouteDuration(StreetMode.CAR, topRight, bottomLeft, 350);

    List<State> states = TestStreetPathHelper.states(path);
    assertEquals(5, states.size());

    assertEquals("maple_1st", getParentLabelString(states.get(0).getVertex()));
    assertEquals("main_1st", getParentLabelString(states.get(1).getVertex()));
    assertEquals("broad_1st", getParentLabelString(states.get(2).getVertex()));
    assertEquals("broad_2nd", getParentLabelString(states.get(3).getVertex()));
    assertEquals("broad_3rd", getParentLabelString(states.get(4).getVertex()));
  }

  @Test
  public void testForwardCarConstTurnCosts() {
    calculator = new ConstantIntersectionTraversalCalculator(10.0);

    // Without turn costs, this path costs 3x100 + 1x50 = 350.
    // Since there are 3 turns, the total cost should be 380.
    StreetPath path = checkForwardRouteDuration(StreetMode.CAR, topRight, bottomLeft, 380);

    List<State> states = TestStreetPathHelper.states(path);
    assertEquals(5, states.size());

    assertEquals("maple_1st", getParentLabelString(states.get(0).getVertex()));
    assertEquals("main_1st", getParentLabelString(states.get(1).getVertex()));
    assertEquals("broad_1st", getParentLabelString(states.get(2).getVertex()));
    assertEquals("broad_2nd", getParentLabelString(states.get(3).getVertex()));
    assertEquals("broad_3rd", getParentLabelString(states.get(4).getVertex()));

    assertEquals(0, states.get(0).getElapsedTimeSeconds());
    // maple_main1 = 50
    assertEquals(50, states.get(1).getElapsedTimeSeconds());
    // main1_2 = 100
    assertEquals(160, states.get(2).getElapsedTimeSeconds());
    // broad1_2 = 100
    assertEquals(270, states.get(3).getElapsedTimeSeconds());
    // broad2_3 = 100
    assertEquals(380, states.get(4).getElapsedTimeSeconds());
  }

  private StreetPath checkForwardRouteDuration(
    StreetMode streetMode,
    Vertex from,
    Vertex to,
    int expectedDuration
  ) {
    var request = StreetSearchRequest.of()
      .withMode(streetMode)
      .withCar(c -> c.withReluctance(1.0))
      .withBike(b -> b.withSpeed(1.0).withReluctance(1.0))
      .withScooter(s -> s.withSpeed(1.0).withReluctance(1.0))
      .withWalk(w -> w.withSpeed(1.0).withStairsReluctance(1.0).withReluctance(1.0))
      .withTurnReluctance(1.0)
      .withIntersectionTraversalCalculator(calculator)
      .build();

    ShortestPathTree<State, Edge, Vertex> tree = StreetSearchBuilder.of()
      .withHeuristic(new EuclideanRemainingWeightHeuristic())
      .withRequest(request)
      .withFrom(from)
      .withTo(to)
      .getShortestPathTree();
    State state = tree.getState(bottomLeft);
    assertNotNull(state);
    StreetPath path = new DefaultStreetPath(state);
    List<State> states = TestStreetPathHelper.states(path);

    // Without turn costs, this path costs 2x100 + 2x50 = 300.
    assertEquals(expectedDuration, states.getLast().getElapsedTimeSeconds());

    // Weight == duration when reluctances == 0.
    assertEquals(expectedDuration, (int) states.getLast().getWeight());

    for (State s : states) {
      assertEquals(s.getElapsedTimeSeconds(), (int) s.getWeight());
    }

    return path;
  }

  /****
   * Private Methods
   ****/

  private StreetVertex vertex(String label, double lat, double lon) {
    return StreetModelForTest.intersectionVertex(label, lat, lon);
  }

  /**
   * Create an edge. If twoWay, create two edges (back and forth).
   *
   * @param back true if this is a reverse edge
   */
  private StreetEdge edge(StreetVertex vA, StreetVertex vB, double length, boolean back) {
    var labelA = vA.getLabel();
    var labelB = vB.getLabel();
    String name = String.format("%s_%s", labelA, labelB);
    Coordinate[] coords = new Coordinate[2];
    coords[0] = vA.getCoordinate();
    coords[1] = vB.getCoordinate();
    LineString geom = GeometryUtils.getGeometryFactory().createLineString(coords);

    StreetTraversalPermission perm = StreetTraversalPermission.ALL;
    return new StreetEdgeBuilder<>()
      .withFromVertex(vA)
      .withToVertex(vB)
      .withGeometry(geom)
      .withName(name)
      .withMeterLength(length)
      .withPermission(perm)
      .withBack(back)
      .withCarSpeed(1.0f)
      .buildAndConnect();
  }

  private void DisallowTurn(
    OsmInfoGraphBuildRepository osmInfoGraphBuildRepository,
    StreetEdge from,
    StreetEdge to
  ) {
    TurnRestrictionType rType = TurnRestrictionType.NO_TURN;
    TraverseModeSet restrictedModes = new TraverseModeSet(TraverseMode.CAR);
    TurnRestriction restrict = new TurnRestriction(from, to, rType, restrictedModes);
    osmInfoGraphBuildRepository.addTurnRestriction(restrict);
  }
}
