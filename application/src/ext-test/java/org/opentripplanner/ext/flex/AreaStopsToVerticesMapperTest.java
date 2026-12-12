package org.opentripplanner.ext.flex;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.opentripplanner._support.geometry.Coordinates.BERLIN;
import static org.opentripplanner._support.geometry.Coordinates.HAMBURG;
import static org.opentripplanner.street.model.StreetTraversalPermission.ALL;
import static org.opentripplanner.street.model.StreetTraversalPermission.BICYCLE_AND_CAR;
import static org.opentripplanner.street.model.StreetTraversalPermission.CAR;
import static org.opentripplanner.street.model.StreetTraversalPermission.PEDESTRIAN;
import static org.opentripplanner.street.model.StreetTraversalPermission.PEDESTRIAN_AND_CAR;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.locationtech.jts.geom.Coordinate;
import org.opentripplanner._support.geometry.Polygons;
import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.graph_builder.issue.service.DefaultDataImportIssueStore;
import org.opentripplanner.street.graph.Graph;
import org.opentripplanner.street.model.StreetModelForTest;
import org.opentripplanner.street.model.StreetTraversalPermission;
import org.opentripplanner.transit.model._data.TransitRepositoryForTest;
import org.opentripplanner.transit.model.site.AreaStop;
import org.opentripplanner.transit.service.SiteRepository;
import org.opentripplanner.transit.service.TransitRepository;

class AreaStopsToVerticesMapperTest {

  private static final TransitRepositoryForTest TEST_MODEL = TransitRepositoryForTest.of();

  private static final AreaStop BERLIN_AREA_STOP = TEST_MODEL.areaStop("berlin&surroundings")
    .withGeometry(Polygons.BERLIN)
    .build();
  public static final SiteRepository SITE_REPOSITORY = TEST_MODEL.siteRepositoryBuilder()
    .withAreaStop(AreaStopsToVerticesMapperTest.BERLIN_AREA_STOP)
    .build();

  public static final TransitRepository TRANSIT_MODEL = new TransitRepository(SITE_REPOSITORY);

  static List<TestCase> testCases() {
    return List.of(
      new TestCase(BERLIN, ALL, Set.of(BERLIN_AREA_STOP.getId())),
      new TestCase(BERLIN, PEDESTRIAN_AND_CAR, Set.of(BERLIN_AREA_STOP.getId())),
      new TestCase(BERLIN, BICYCLE_AND_CAR, Set.of()),
      new TestCase(HAMBURG, ALL, Set.of()),
      new TestCase(BERLIN, PEDESTRIAN, Set.of()),
      new TestCase(HAMBURG, PEDESTRIAN, Set.of()),
      new TestCase(BERLIN, CAR, Set.of())
    );
  }

  @ParameterizedTest
  @MethodSource("testCases")
  void mapAreaStopsInVertex(TestCase tc) {
    var graph = new Graph();

    var fromVertex = StreetModelForTest.intersectionVertex(tc.coordinate);
    var toVertex = StreetModelForTest.intersectionVertex(tc.coordinate);

    var edge = StreetModelForTest.streetEdge(fromVertex, toVertex);
    edge.setPermission(tc.permission);
    fromVertex.addOutgoing(edge);

    graph.addVertex(fromVertex);
    assertTrue(fromVertex.areaStops().isEmpty());
    graph.index();

    var issues = new DefaultDataImportIssueStore();
    var mapper = new AreaStopsToVerticesMapper(graph, TRANSIT_MODEL, issues);

    mapper.buildGraph();

    assertEquals(tc.expectedAreaStops, fromVertex.areaStops());
    if (tc.expectedAreaStops.isEmpty()) {
      assertThat(issues.listIssues()).hasSize(1);
      var issue = issues.listIssues().getFirst();
      assertThat(issue.getType()).isEqualTo("UnlinkedFlexAreaStop");
      assertThat(issue.getMessage()).contains(BERLIN_AREA_STOP.getId().toString());
      assertThat(issue.getHTMLMessage()).contains("berlin&amp;surroundings");
      assertThat(issue.getGeometry()).isEqualTo(BERLIN_AREA_STOP.getGeometry());
    } else {
      assertThat(issues.listIssues()).isEmpty();
    }
  }

  private record TestCase(
    Coordinate coordinate,
    StreetTraversalPermission permission,
    Set<FeedScopedId> expectedAreaStops
  ) {}
}
