package org.opentripplanner.inspector.vector.edge;

import static com.google.common.truth.Truth.assertThat;
import static org.opentripplanner.inspector.vector.KeyValue.kv;
import static org.opentripplanner.street.model.StreetModelForTest.intersectionVertex;

import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.opentripplanner.core.model.accessibility.Accessibility;
import org.opentripplanner.inspector.vector.KeyValue;
import org.opentripplanner.street.model.StreetTraversalPermission;
import org.opentripplanner.street.model.edge.ElevatorHopEdge;
import org.opentripplanner.street.service.streetdetails.internal.DefaultStreetDetailsRepository;
import org.opentripplanner.street.service.streetdetails.internal.DefaultStreetDetailsService;

class EdgePropertyMapperTest {

  private static final String IN_SERVICE = "Koch:1";
  private static final String OUT_OF_SERVICE = "Lutz:2";

  private static final EdgePropertyMapper MAPPER = new EdgePropertyMapper(
    new DefaultStreetDetailsService(new DefaultStreetDetailsRepository()),
    Set.of(OUT_OF_SERVICE)::contains
  );

  @Test
  void elevatorInService() {
    assertThat(MAPPER.map(elevator(IN_SERVICE))).containsAtLeast(
      kv("class", "ElevatorHopEdge"),
      kv("elevatorId", IN_SERVICE),
      kv("outOfService", false)
    );
  }

  @Test
  void elevatorOutOfService() {
    assertThat(MAPPER.map(elevator(OUT_OF_SERVICE))).containsAtLeast(
      kv("elevatorId", OUT_OF_SERVICE),
      kv("outOfService", true)
    );
  }

  @Test
  void elevatorWithoutIdHasNoStatus() {
    var keys = MAPPER.map(elevator(null)).stream().map(KeyValue::key).toList();

    assertThat(keys).containsNoneOf("elevatorId", "outOfService");
  }

  private static ElevatorHopEdge elevator(@Nullable String id) {
    var from = intersectionVertex("A", 1, 0);
    var to = intersectionVertex("B", 1, 0);
    ElevatorHopEdge.bidirectional(
      from,
      to,
      StreetTraversalPermission.PEDESTRIAN,
      Accessibility.POSSIBLE,
      1,
      -1,
      id
    );
    return (ElevatorHopEdge) from.getOutgoing().iterator().next();
  }
}
