package org.opentripplanner.transfer.streetadapter;

import static com.google.common.truth.Truth.assertThat;
import static org.opentripplanner.street.model.StreetModelForTest.intersectionVertex;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.opentripplanner.core.model.accessibility.Accessibility;
import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.place.api.NearbyStop;
import org.opentripplanner.street.model.StreetModelForTest;
import org.opentripplanner.street.model.StreetTraversalPermission;
import org.opentripplanner.street.model.edge.Edge;
import org.opentripplanner.street.model.edge.ElevatorHopEdge;

class ClosableFacilitiesTest {

  private static final FeedScopedId STOP = new FeedScopedId("F", "S");

  private static final Edge STREET = StreetModelForTest.streetEdge(
    intersectionVertex("A", 0, 0),
    intersectionVertex("B", 0, 1)
  );
  private static final Edge ELEVATOR = elevator("C", "Lutz:1");
  private static final Edge ELEVATOR_WITHOUT_ID = elevator("D", null);

  @Test
  void anElevatorWithAnIdMayBeClosed() {
    var path = path(STREET, ELEVATOR);

    assertThat(ClosableFacilities.ids(path)).containsExactly("Lutz:1");
    assertThat(ClosableFacilities.mayBeClosed(path)).isTrue();
  }

  @Test
  void anElevatorWithoutAnIdCanNotBeClosed() {
    var path = path(STREET, ELEVATOR_WITHOUT_ID);

    assertThat(ClosableFacilities.ids(path)).isEmpty();
    assertThat(ClosableFacilities.mayBeClosed(path)).isFalse();
  }

  @Test
  void aPathWithoutEdgesCanNotBeClosed() {
    var path = new NearbyStop(STOP, 0, List.of(), List.of());

    assertThat(ClosableFacilities.ids(path)).isEmpty();
    assertThat(ClosableFacilities.mayBeClosed(path)).isFalse();
  }

  private static NearbyStop path(Edge... edges) {
    return new NearbyStop(STOP, 100, List.of(edges), List.of());
  }

  private static Edge elevator(String label, String id) {
    var from = intersectionVertex(label + "0", 1, 0);
    var to = intersectionVertex(label + "1", 1, 0);
    ElevatorHopEdge.bidirectional(
      from,
      to,
      StreetTraversalPermission.ALL,
      Accessibility.POSSIBLE,
      1,
      -1,
      id
    );
    return from.getOutgoing().iterator().next();
  }
}
