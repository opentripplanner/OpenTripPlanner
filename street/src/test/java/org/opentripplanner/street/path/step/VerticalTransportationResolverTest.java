package org.opentripplanner.street.path.step;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;
import org.opentripplanner.street.api.path.step.VerticalDirection;
import org.opentripplanner.street.model.StreetModelFactory;
import org.opentripplanner.street.model.edge.ElevatorAlightEdge;
import org.opentripplanner.street.model.edge.ElevatorBoardEdge;
import org.opentripplanner.street.model.edge.StreetEdge;
import org.opentripplanner.street.model.vertex.OsmVertex;
import org.opentripplanner.street.search.state.TestStateBuilder;
import org.opentripplanner.street.service.streetdetails.internal.DefaultStreetDetailsRepository;
import org.opentripplanner.street.service.streetdetails.internal.DefaultStreetDetailsService;
import org.opentripplanner.street.service.streetdetails.model.InclinedEdgeLevelInfo;
import org.opentripplanner.street.service.streetdetails.model.Level;
import org.opentripplanner.street.service.streetdetails.model.VertexLevelInfo;

class VerticalTransportationResolverTest {

  private static final Level LEVEL_MINUS_ONE = new Level(-1.0, "-1");
  private static final Level LEVEL_ONE = new Level(1.0, "1");
  private static final Level LEVEL_TWO = new Level(2.0, "2");
  private static final long LOWER_NODE_ID = 1;
  private static final long UPPER_NODE_ID = 2;

  private final DefaultStreetDetailsRepository repository = new DefaultStreetDetailsRepository();
  private final VerticalTransportationResolver subject = new VerticalTransportationResolver(
    new DefaultStreetDetailsService(repository)
  );

  private final OsmVertex lowerVertex = new OsmVertex(0, 0, LOWER_NODE_ID);
  private final OsmVertex upperVertex = new OsmVertex(1, 1, UPPER_NODE_ID);

  @Test
  void elevatorUp() {
    var elevator = elevatorEdges();
    repository.addHorizontalEdgeLevelInfo(elevator.board(), LEVEL_MINUS_ONE);
    repository.addHorizontalEdgeLevelInfo(elevator.alight(), LEVEL_ONE);

    var result = subject.elevator(elevator.board(), elevator.alight());

    assertEquals(LEVEL_MINUS_ONE, result.from());
    assertEquals(LEVEL_ONE, result.to());
    assertEquals(VerticalDirection.UP, result.verticalDirection());
  }

  @Test
  void elevatorDown() {
    var elevator = elevatorEdges();
    repository.addHorizontalEdgeLevelInfo(elevator.board(), LEVEL_TWO);
    repository.addHorizontalEdgeLevelInfo(elevator.alight(), LEVEL_ONE);

    var result = subject.elevator(elevator.board(), elevator.alight());

    assertEquals(VerticalDirection.DOWN, result.verticalDirection());
  }

  @Test
  void elevatorSameLevel() {
    var elevator = elevatorEdges();
    repository.addHorizontalEdgeLevelInfo(elevator.board(), LEVEL_ONE);
    repository.addHorizontalEdgeLevelInfo(elevator.alight(), LEVEL_ONE);

    var result = subject.elevator(elevator.board(), elevator.alight());

    assertEquals(VerticalDirection.UNKNOWN, result.verticalDirection());
  }

  @Test
  void elevatorWithOnlyBoardLevel() {
    var elevator = elevatorEdges();
    repository.addHorizontalEdgeLevelInfo(elevator.board(), LEVEL_ONE);

    var result = subject.elevator(elevator.board(), elevator.alight());

    assertEquals(LEVEL_ONE, result.from());
    assertNull(result.to());
    assertEquals(VerticalDirection.UNKNOWN, result.verticalDirection());
  }

  @Test
  void elevatorWithOnlyAlightLevel() {
    var elevator = elevatorEdges();
    repository.addHorizontalEdgeLevelInfo(elevator.alight(), LEVEL_ONE);

    var result = subject.elevator(elevator.board(), elevator.alight());

    assertNull(result.from());
    assertEquals(LEVEL_ONE, result.to());
    assertEquals(VerticalDirection.UNKNOWN, result.verticalDirection());
  }

  @Test
  void elevatorWithoutLevels() {
    var elevator = elevatorEdges();

    var result = subject.elevator(elevator.board(), elevator.alight());

    assertNull(result.from());
    assertNull(result.to());
    assertEquals(VerticalDirection.UNKNOWN, result.verticalDirection());
  }

  @Test
  void stairsUp() {
    var edge = inclinedEdge(lowerVertex, upperVertex);

    var result = subject.stairs(edge);

    assertEquals(LEVEL_ONE, result.from());
    assertEquals(LEVEL_TWO, result.to());
    assertEquals(VerticalDirection.UP, result.verticalDirection());
  }

  @Test
  void stairsDown() {
    var edge = inclinedEdge(upperVertex, lowerVertex);

    var result = subject.stairs(edge);

    assertEquals(LEVEL_TWO, result.from());
    assertEquals(LEVEL_ONE, result.to());
    assertEquals(VerticalDirection.DOWN, result.verticalDirection());
  }

  @Test
  void stairsWithoutLevels() {
    var edge = StreetModelFactory.streetEdge(lowerVertex, upperVertex);

    var result = subject.stairs(edge);

    assertNull(result.from());
    assertNull(result.to());
    assertEquals(VerticalDirection.UNKNOWN, result.verticalDirection());
  }

  @Test
  void escalatorUp() {
    var edge = inclinedEdge(lowerVertex, upperVertex);

    var result = subject.escalator(edge);

    assertEquals(LEVEL_ONE, result.from());
    assertEquals(LEVEL_TWO, result.to());
    assertEquals(VerticalDirection.UP, result.verticalDirection());
  }

  @Test
  void escalatorDown() {
    var edge = inclinedEdge(upperVertex, lowerVertex);

    var result = subject.escalator(edge);

    assertEquals(LEVEL_TWO, result.from());
    assertEquals(LEVEL_ONE, result.to());
    assertEquals(VerticalDirection.DOWN, result.verticalDirection());
  }

  @Test
  void escalatorWithoutLevels() {
    var edge = StreetModelFactory.streetEdge(lowerVertex, upperVertex);

    var result = subject.escalator(edge);

    assertNull(result.from());
    assertNull(result.to());
    assertEquals(VerticalDirection.UNKNOWN, result.verticalDirection());
  }

  private StreetEdge inclinedEdge(OsmVertex from, OsmVertex to) {
    var edge = StreetModelFactory.streetEdge(from, to);
    repository.addInclinedEdgeLevelInfo(
      edge,
      new InclinedEdgeLevelInfo(
        new VertexLevelInfo(LEVEL_ONE, LOWER_NODE_ID),
        new VertexLevelInfo(LEVEL_TWO, UPPER_NODE_ID)
      )
    );
    return edge;
  }

  private static ElevatorEdges elevatorEdges() {
    var state = TestStateBuilder.ofWalking().elevator().build();
    var board = (ElevatorBoardEdge) state.getBackState().getBackState().getBackEdge();
    var alight = (ElevatorAlightEdge) state.getBackEdge();
    return new ElevatorEdges(board, alight);
  }

  private record ElevatorEdges(ElevatorBoardEdge board, ElevatorAlightEdge alight) {}
}
