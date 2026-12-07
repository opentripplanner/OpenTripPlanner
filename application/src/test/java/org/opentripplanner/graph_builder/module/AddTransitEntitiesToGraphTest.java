package org.opentripplanner.graph_builder.module;

import static com.google.common.truth.Truth.assertThat;
import static org.opentripplanner.core.model.id.FeedScopedIdForTestFactory.id;
import static org.opentripplanner.graph_builder.issue.api.DataImportIssueStore.NOOP;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.opentripplanner.model.impl.TransitDataImportBuilder;
import org.opentripplanner.street.graph.Graph;
import org.opentripplanner.street.graph.summary.GraphSummarizer;
import org.opentripplanner.street.service.streetdetails.internal.DefaultStreetDetailsRepository;
import org.opentripplanner.transit.model._data.TransitRepositoryForTest;
import org.opentripplanner.transit.model.site.Pathway;
import org.opentripplanner.transit.model.site.PathwayMode;
import org.opentripplanner.transit.model.site.RegularStop;

class AddTransitEntitiesToGraphTest {

  private final TransitRepositoryForTest TEST_MODEL = TransitRepositoryForTest.of();
  private final RegularStop STOP_A = TEST_MODEL.stop("A", 60.0, 10.0).build();
  private final RegularStop STOP_B = TEST_MODEL.stop("B", 60.0001, 10.0).build();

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

    var summarizer = new GraphSummarizer(graph);
    assertThat(summarizer.summarizeEdges()).containsExactly(
      "(60,10)[F:A] → (60.0001,10)[F:B] PATHWAY ESCALATOR 'Up' 12m 30s stairs=15 slope=0",
      "(60.0001,10)[F:B] → (60,10)[F:A] PATHWAY ESCALATOR 'Down' 12m 30s stairs=-15 slope=0"
    );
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

    // without a traversal time there is no duration, and the length falls back to the distance
    // between the stops
    assertThat(new GraphSummarizer(graph).summarizeEdges()).containsExactly(
      "(60,10)[F:A] → (60.0001,10)[F:B] PATHWAY ESCALATOR 'escalator' 11.12m stairs=0 slope=0"
    );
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

    assertThat(new GraphSummarizer(graph).summarizeEdges()).containsExactly(
      "(60,10)[F:A] → (60.0001,10)[F:B] PATHWAY 'pathway' 11.12m ♿✅"
    );
  }

  private Graph buildGraph(Pathway pathway) {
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
