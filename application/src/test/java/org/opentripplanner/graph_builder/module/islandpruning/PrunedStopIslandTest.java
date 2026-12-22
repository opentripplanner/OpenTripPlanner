package org.opentripplanner.graph_builder.module.islandpruning;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.opentripplanner.core.model.id.FeedScopedIdForTestFactory.id;
import static org.opentripplanner.street.model.StreetModelForTest.intersectionVertex;
import static org.opentripplanner.street.model.StreetModelForTest.osmVertex;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.locationtech.jts.geom.Coordinate;
import org.opentripplanner.street.model.vertex.TransitStopVertex;
import org.opentripplanner.street.model.vertex.Vertex;

class PrunedStopIslandTest {

  private static final Vertex OSM_NODE = osmVertex(new Coordinate(0, 0), 42);
  private static final Vertex STOP = TransitStopVertex.of()
    .withId(id("S"))
    .withCoordinate(0, 0)
    .build();

  @Test
  void htmlMessageWithStops() {
    var issue = new PrunedStopIsland(island(OSM_NODE, STOP), 1, 2, 3, "F:S", "");
    assertEquals(
      "Unlinked stops from pruned walk <a href='http://www.openstreetmap.org/node/42'>subgraph 42</a> of 1 street vertices and 1 stops F:S. Edge changes: 1 to nothru, 2 to no walking, 3 erased",
      issue.getHTMLMessage()
    );
  }

  @Test
  void htmlMessageWithEntrances() {
    var issue = new PrunedStopIsland(island(OSM_NODE), 1, 2, 3, "", "F:E");
    assertEquals(
      "Unlinked entrances from pruned walk <a href='http://www.openstreetmap.org/node/42'>subgraph 42</a> of 1 street vertices: F:E. Edge changes: 1 to nothru, 2 to no walking, 3 erased",
      issue.getHTMLMessage()
    );
  }

  @Test
  void htmlMessageWithStopsAndEntrances() {
    var issue = new PrunedStopIsland(island(OSM_NODE, STOP), 1, 2, 3, "F:S", "F:E");
    assertEquals(
      "Unlinked stops and entrances from pruned walk <a href='http://www.openstreetmap.org/node/42'>subgraph 42</a> of 1 street vertices and 1 stops F:S. Entrances: F:E. Edge changes: 1 to nothru, 2 to no walking, 3 erased",
      issue.getHTMLMessage()
    );
  }

  @Test
  void htmlMessageWithoutOsmNodeIsPlainText() {
    var node = intersectionVertex("street", 0, 0);
    var issue = new PrunedStopIsland(island(node), 1, 2, 3, "", "F:E");
    assertEquals(
      "Unlinked entrances from pruned walk subgraph street of 1 street vertices: F:E. Edge changes: 1 to nothru, 2 to no walking, 3 erased",
      issue.getHTMLMessage()
    );
  }

  private static Subgraph island(Vertex... vertices) {
    var index = new VertexIndex(List.of(vertices));
    var island = new Subgraph(index);
    for (var vertex : vertices) {
      island.addVertex(index.idOf(vertex));
    }
    return island;
  }
}
