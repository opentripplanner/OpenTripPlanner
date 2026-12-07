package org.opentripplanner.apis.transmodel.model.stop;

import static com.google.common.truth.Truth.assertThat;

import graphql.ExecutionInput;
import graphql.ExecutionResult;
import graphql.GraphQL;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.opentripplanner._support.time.ZoneIds;
import org.opentripplanner.api.model.transit.DefaultFeedIdMapper;
import org.opentripplanner.apis.support.graphql.injectdoc.ApiDocumentationProfile;
import org.opentripplanner.apis.transmodel.TransmodelAPITestContextBuilder;
import org.opentripplanner.apis.transmodel.TransmodelGraphQLSchemaFactory;
import org.opentripplanner.routing.algorithm.raptoradapter.transit.TransitTuningParametersTestFactory;
import org.opentripplanner.routing.api.request.RouteRequest;
import org.opentripplanner.transit.model.TransitTestEnvironment;

class StopPlaceTypeTest {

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
   * An explicit {@code startTime: null} must be treated as "now", like an omitted argument.
   */
  @Test
  void estimatedCallsAcceptsExplicitNullStartTime() {
    var result = execute(
      "{ stopPlace(id: \"F:S\") { estimatedCalls(startTime: null) { realtime } } }"
    );

    assertThat(result.getErrors()).isEmpty();
  }

  /**
   * An explicit {@code includeCancelledTrips: null} must be treated as {@code false}, like an
   * omitted argument.
   */
  @Test
  void estimatedCallsAcceptsExplicitNullIncludeCancelledTrips() {
    var result = execute(
      "{ stopPlace(id: \"F:S\") { estimatedCalls(includeCancelledTrips: null) { realtime } } }"
    );

    assertThat(result.getErrors()).isEmpty();
  }

  @Test
  void quayEstimatedCallsAcceptsExplicitNullIncludeCancelledTrips() {
    var result = execute(
      "{ stopPlace(id: \"F:S\") { quays { estimatedCalls(includeCancelledTrips: null) { realtime } } } }"
    );

    assertThat(result.getErrors()).isEmpty();
  }

  private static ExecutionResult execute(String query) {
    var builder = TransitTestEnvironment.of(LocalDate.of(2024, 5, 7), ZoneIds.OSLO);
    builder.stopAtStation("A", "S");
    var context = TransmodelAPITestContextBuilder.of(builder.build()).build();

    return GRAPHQL.execute(
      ExecutionInput.newExecutionInput().query(query).context(context).build()
    );
  }
}
