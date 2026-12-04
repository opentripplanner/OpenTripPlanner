package org.opentripplanner.street.model.edge;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.opentripplanner.core.model.i18n.NonLocalizedString;
import org.opentripplanner.street.model.StreetMode;
import org.opentripplanner.street.model.vertex.SimpleVertex;
import org.opentripplanner.street.model.vertex.Vertex;
import org.opentripplanner.street.search.request.StreetSearchRequest;
import org.opentripplanner.street.search.state.State;

class PathwayEscalatorEdgeTest {

  private final Vertex from = new SimpleVertex("A", 10, 10);
  private final Vertex to = new SimpleVertex("B", 10.001, 10.001);

  @Test
  void signpostedName() {
    var edge = PathwayEscalatorEdge.create(
      from,
      to,
      10,
      null,
      new NonLocalizedString("To platform 1"),
      20,
      0.5
    );
    assertEquals("To platform 1", edge.getName().toString(Locale.ENGLISH));
    assertThat(edge.signpostedAs()).isPresent();
    assertEquals(20, edge.stairCount());
    assertEquals(0.5, edge.slope());
  }

  @Test
  void defaultName() {
    var edge = PathwayEscalatorEdge.create(from, to, 10, null, null, 0, 0);
    assertEquals("escalator", edge.getName().toString(Locale.ENGLISH));
    assertThat(edge.signpostedAs()).isEmpty();
    assertTrue(edge.isEscalator());
    assertTrue(edge.isPathway());
  }

  @Test
  void traversal() {
    var edge = PathwayEscalatorEdge.create(from, to, 45, Duration.ofSeconds(60), null, 0, 0);
    var walk = StreetSearchRequest.of().withMode(StreetMode.WALK).build();
    assertEquals(60_000, edge.traverse(new State(from, walk))[0].getTimeDeltaMilliseconds());

    var wheelchair = StreetSearchRequest.of()
      .withMode(StreetMode.WALK)
      .withWheelchairEnabled(true)
      .build();
    assertThat(edge.traverse(new State(from, wheelchair))).isEmpty();
  }
}
