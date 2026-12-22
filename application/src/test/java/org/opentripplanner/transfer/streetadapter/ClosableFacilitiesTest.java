package org.opentripplanner.transfer.streetadapter;

import static com.google.common.truth.Truth.assertThat;
import static org.opentripplanner.street.model.StreetModelForTest.intersectionVertex;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.opentripplanner.core.model.accessibility.Accessibility;
import org.opentripplanner.street.api.path.SerializableStreetPath;
import org.opentripplanner.street.model.StreetModelForTest;
import org.opentripplanner.street.model.StreetTraversalPermission;
import org.opentripplanner.street.model.edge.Edge;
import org.opentripplanner.street.model.edge.ElevatorHopEdge;
import org.opentripplanner.street.path.DefaultSerializableStreetPath;

class ClosableFacilitiesTest {

  private static final Edge STREET = StreetModelForTest.streetEdge(
    intersectionVertex("A", 0, 0),
    intersectionVertex("B", 0, 1)
  );

  @Test
  void anElevatorWithAnIdMayBeClosed() {
    var path = new DefaultSerializableStreetPath(List.of(STREET, elevator("C", "Lutz:1")));

    assertThat(path.closableFacilities()).containsExactly("Lutz:1");
    assertThat(!path.closableFacilities().isEmpty()).isTrue();
  }

  @Test
  void anElevatorWithoutAnIdCanNotBeClosed() {
    var path = new DefaultSerializableStreetPath(List.of(STREET, elevator("D", null)));

    assertThat(path.closableFacilities()).isEmpty();
    assertThat(!path.closableFacilities().isEmpty()).isFalse();
  }

  @Test
  void aPathWithoutEdgesCanNotBeClosed() {
    var path = SerializableStreetPath.straightLine(100);

    assertThat(path.closableFacilities()).isEmpty();
    assertThat(!path.closableFacilities().isEmpty()).isFalse();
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
