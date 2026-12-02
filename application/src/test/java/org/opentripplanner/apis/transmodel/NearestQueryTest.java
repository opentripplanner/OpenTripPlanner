package org.opentripplanner.apis.transmodel;

import static com.google.common.truth.Truth.assertThat;

import graphql.ExecutionInput;
import graphql.GraphQL;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.opentripplanner._support.time.ZoneIds;
import org.opentripplanner.api.model.transit.DefaultFeedIdMapper;
import org.opentripplanner.apis.support.graphql.injectdoc.ApiDocumentationProfile;
import org.opentripplanner.routing.algorithm.raptoradapter.transit.TransitTuningParametersTestFactory;
import org.opentripplanner.routing.api.request.RouteRequest;
import org.opentripplanner.street.graph.Graph;
import org.opentripplanner.street.model.StreetModelForTest;
import org.opentripplanner.transit.model.TransitTestEnvironment;

class NearestQueryTest {

  private static final GraphQL GRAPHQL = GraphQL.newGraphQL(
    new TransmodelGraphQLSchemaFactory(
      RouteRequest.defaultValue(),
      ZoneIds.OSLO,
      TransitTuningParametersTestFactory.forTest(),
      new DefaultFeedIdMapper(),
      ApiDocumentationProfile.DEFAULT
    ).create()
  ).build();

  /**
   * An explicit {@code maximumResults: null} must be treated as the default, like an omitted
   * argument.
   */
  @Test
  void nearestAcceptsExplicitNullMaximumResults() {
    var builder = TransitTestEnvironment.of(LocalDate.of(2024, 5, 7), ZoneIds.OSLO);
    builder.stopAtStation("A", "S");
    var graph = new Graph();
    var a = StreetModelForTest.intersectionVertex("A", 59.99, 9.99);
    var b = StreetModelForTest.intersectionVertex("B", 60.01, 9.99);
    var c = StreetModelForTest.intersectionVertex("C", 60.0, 10.01);
    List.of(a, b, c).forEach(graph::addVertex);
    StreetModelForTest.bidirectional(a, b);
    StreetModelForTest.bidirectional(b, c);
    StreetModelForTest.bidirectional(c, a);
    graph.calculateConvexHull();
    graph.index();
    var context = TransmodelAPITestContextBuilder.of(builder.build()).withGraph(graph).build();

    var result = GRAPHQL.execute(
      ExecutionInput.newExecutionInput()
        .query(
          "{ nearest(latitude: 60.0, longitude: 10.0, maximumResults: null) { edges { node { distance } } } }"
        )
        .context(context)
        .build()
    );

    assertThat(result.getErrors()).isEmpty();
  }
}
