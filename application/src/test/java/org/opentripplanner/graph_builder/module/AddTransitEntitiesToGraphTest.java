package org.opentripplanner.graph_builder.module;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.opentripplanner.core.model.id.FeedScopedIdForTestFactory.id;
import static org.opentripplanner.graph_builder.issue.api.DataImportIssueStore.NOOP;

import com.google.common.collect.Streams;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.opentripplanner.model.impl.TransitDataImportBuilder;
import org.opentripplanner.street.graph.Graph;
import org.opentripplanner.street.model.edge.Edge;
import org.opentripplanner.street.model.edge.PathwayEdge;
import org.opentripplanner.street.model.edge.PathwayEscalatorEdge;
import org.opentripplanner.street.model.vertex.TransitStopVertex;
import org.opentripplanner.street.service.streetdetails.internal.DefaultStreetDetailsRepository;
import org.opentripplanner.transit.model._data.TransitRepositoryForTest;
import org.opentripplanner.transit.model.site.Pathway;
import org.opentripplanner.transit.model.site.PathwayMode;
import org.opentripplanner.transit.model.site.RegularStop;

class AddTransitEntitiesToGraphTest {

  private static final TransitRepositoryForTest TEST_MODEL = TransitRepositoryForTest.of();
  private static final RegularStop STOP_A = TEST_MODEL.stop("A", 60.0, 10.0).build();
  private static final RegularStop STOP_B = TEST_MODEL.stop("B", 60.0001, 10.0).build();

  @Test
  void escalatorPathway() {
    var graph = buildGraph(
      Pathway.of(id("p1"))
        .withPathwayMode(PathwayMode.ESCALATOR)
        .withFromStop(STOP_A)
        .withToStop(STOP_B)
        .withSignpostedAs("Up")
        .withReverseSignpostedAs("Down")
        .withTraversalTime(30)
        .withLength(12)
        .withStairCount(15)
        .withIsBidirectional(true)
        .build()
    );

    assertThat(edges(graph, PathwayEdge.class)).isEmpty();
    var edges = edges(graph, PathwayEscalatorEdge.class);
    assertEquals(2, edges.size());

    var up = edges
      .stream()
      .filter(e -> e.getFromVertex() == graph.getStopVertex(STOP_A.getId()))
      .findFirst()
      .orElseThrow();
    assertEquals("Up", up.getName().toString(Locale.ENGLISH));
    assertEquals(12, up.getDistanceMeters());
    assertEquals(Duration.ofSeconds(30), up.getDuration().orElseThrow());
    assertEquals(15, up.stairCount());

    var down = edges
      .stream()
      .filter(e -> e != up)
      .findFirst()
      .orElseThrow();
    assertEquals("Down", down.getName().toString(Locale.ENGLISH));
    assertEquals(-15, down.stairCount());

    for (var v : graph.findVertices(TransitStopVertex.class)) {
      assertTrue(v.hasPathways());
    }
  }

  @Test
  void escalatorPathwayWithoutTraversalTime() {
    var graph = buildGraph(
      Pathway.of(id("p1"))
        .withPathwayMode(PathwayMode.ESCALATOR)
        .withFromStop(STOP_A)
        .withToStop(STOP_B)
        .build()
    );
    var edges = edges(graph, PathwayEscalatorEdge.class);
    assertEquals(1, edges.size());
    var edge = edges.getFirst();
    assertThat(edge.getDuration()).isEmpty();
    // length falls back to the distance between the stops
    assertThat(edge.getDistanceMeters()).isGreaterThan(10.0);
  }

  @Test
  void walkwayPathway() {
    var graph = buildGraph(
      Pathway.of(id("p1"))
        .withPathwayMode(PathwayMode.WALKWAY)
        .withFromStop(STOP_A)
        .withToStop(STOP_B)
        .build()
    );
    assertThat(edges(graph, PathwayEscalatorEdge.class)).isEmpty();
    assertEquals(1, edges(graph, PathwayEdge.class).size());
  }

  private static <T extends Edge> List<T> edges(Graph graph, Class<T> type) {
    return Streams.stream(graph.findEdges(type)).toList();
  }

  private static Graph buildGraph(Pathway pathway) {
    var builder = new TransitDataImportBuilder(TEST_MODEL.siteRepositoryBuilder().build(), NOOP);
    builder.siteRepository().withRegularStops(List.of(STOP_A, STOP_B));
    builder.getPathways().add(pathway);
    var graph = new Graph();
    AddTransitEntitiesToGraph.addToGraph(
      builder.build(),
      0,
      graph,
      new DefaultStreetDetailsRepository()
    );
    graph.index();
    return graph;
  }
}
