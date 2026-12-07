package org.opentripplanner.street.elevator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.opentripplanner.street.model.StreetModelFactory.intersectionVertex;

import java.util.Objects;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.opentripplanner.core.model.accessibility.Accessibility;
import org.opentripplanner.street.graph.Graph;
import org.opentripplanner.street.model.StreetTraversalPermission;
import org.opentripplanner.street.model.edge.ElevatorHopEdge;
import org.opentripplanner.street.model.vertex.Vertex;
import org.opentripplanner.street.search.request.StreetSearchRequest;
import org.opentripplanner.street.search.state.State;

class ElevatorEdgeIndexTest {

  private static final String ELEVATOR_A = "Lutz:1";
  private static final String ELEVATOR_B = "Koch:2";

  private final Graph graph = new Graph();
  private final Vertex a0 = vertex(0, 0);
  private final Vertex a1 = vertex(0, 1);
  private final Vertex a2 = vertex(0, 2);
  private final Vertex b0 = vertex(1, 0);
  private final Vertex b1 = vertex(1, 1);
  private final Vertex c0 = vertex(2, 0);
  private final Vertex c1 = vertex(2, 1);

  {
    // Elevator A has three levels, B two, and C has no id
    elevator(a0, a1, ELEVATOR_A);
    elevator(a1, a2, ELEVATOR_A);
    elevator(b0, b1, ELEVATOR_B);
    elevator(c0, c1, null);
  }

  private final ElevatorEdgeIndex subject = ElevatorEdgeIndex.of(graph);

  @Test
  void indexesTheElevatorsWithAnId() {
    assertEquals(Set.of(ELEVATOR_A, ELEVATOR_B), subject.elevatorIds());
  }

  @Test
  void setOutOfService() {
    assertTrue(subject.setOutOfService(ELEVATOR_A, true));

    assertEquals(4, countOutOfService(ELEVATOR_A));
    assertEquals(0, countOutOfService(ELEVATOR_B));
    assertEquals(0, countOutOfService(null));
  }

  @Test
  void anElevatorThatIsNotInTheIndexIsIgnored() {
    assertFalse(subject.setOutOfService("unknown", true));
  }

  @Test
  void theOtherElevatorsAreNotChanged() {
    subject.setOutOfService(ELEVATOR_A, true);
    subject.setOutOfService(ELEVATOR_B, true);

    assertEquals(4, countOutOfService(ELEVATOR_A));
    assertEquals(2, countOutOfService(ELEVATOR_B));

    subject.setOutOfService(ELEVATOR_A, false);

    assertEquals(0, countOutOfService(ELEVATOR_A));
    assertEquals(2, countOutOfService(ELEVATOR_B));
  }

  private long countOutOfService(String id) {
    long count = 0;
    for (var edge : graph.findEdges(ElevatorHopEdge.class)) {
      if (Objects.equals(edge.id().orElse(null), id) && isOutOfService(edge)) {
        count++;
      }
    }
    return count;
  }

  /** An elevator out of service can not be traversed. */
  private static boolean isOutOfService(ElevatorHopEdge edge) {
    var request = StreetSearchRequest.of().build();
    return State.isEmpty(edge.traverse(new State(edge.getFromVertex(), request)));
  }

  private Vertex vertex(double x, double y) {
    var vertex = intersectionVertex(x, y);
    graph.addVertex(vertex);
    return vertex;
  }

  private static void elevator(Vertex from, Vertex to, String id) {
    ElevatorHopEdge.bidirectional(
      from,
      to,
      StreetTraversalPermission.ALL,
      Accessibility.POSSIBLE,
      1,
      -1,
      id
    );
  }
}
