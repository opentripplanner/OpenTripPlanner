package org.opentripplanner.graph_builder.module.osm.moduletests;

import static com.google.common.truth.Truth.assertThat;
import static org.opentripplanner.osm.model.NodeBuilder.node;

import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.opentripplanner.graph_builder.module.osm.OsmModuleTestFactory;
import org.opentripplanner.osm.TestOsmProvider;
import org.opentripplanner.osm.model.OsmWay;
import org.opentripplanner.street.geometry.WgsCoordinate;
import org.opentripplanner.street.graph.Graph;
import org.opentripplanner.street.model.edge.AreaEdge;
import org.opentripplanner.street.service.osminfo.internal.DefaultOsmInfoGraphBuildRepository;
import org.opentripplanner.utils.collection.ListUtils;

/// The OSM import records the level of street and area edges for linking.
class EdgeLevelTest {

  static Stream<Arguments> levels() {
    return Stream.of(
      Arguments.of(Map.of(), 0.0),
      Arguments.of(Map.of("level", "-1"), -1.0),
      Arguments.of(Map.of("level", "0"), 0.0),
      // The layer is intentionally not used as the level
      Arguments.of(Map.of("layer", "1"), 0.0),
      Arguments.of(Map.of("level", "-1", "layer", "1"), -1.0),
      // A way spanning several levels has no single level
      Arguments.of(Map.of("level", "0;1"), null)
    );
  }

  @ParameterizedTest
  @MethodSource("levels")
  void recordLevelOfStreetEdges(Map<String, String> tags, @Nullable Double expectedLevel) {
    var way = OsmWay.of().withTag("highway", "footway");
    tags.forEach(way::withTag);
    var provider = TestOsmProvider.of().addWay(way.build()).build();
    var graph = new Graph();
    var osmInfoRepository = new DefaultOsmInfoGraphBuildRepository();

    OsmModuleTestFactory.of(provider)
      .withGraph(graph)
      .withOsmInfoGraphBuildRepository(osmInfoRepository)
      .builder()
      .build()
      .buildGraph();

    var edges = ListUtils.ofIterable(graph.listEdges());
    assertThat(edges).hasSize(2);
    for (var edge : edges) {
      var level = osmInfoRepository.findSingleLevel(edge);
      if (expectedLevel == null) {
        assertThat(level).isEmpty();
      } else {
        assertThat(level).hasValue(expectedLevel);
      }
    }
  }

  static Stream<Arguments> areaLevels() {
    return Stream.of(
      Arguments.of(Map.of(), true, 0.0),
      Arguments.of(Map.of("level", "-1"), true, -1.0),
      Arguments.of(Map.of("level", "-1"), false, -1.0),
      // The layer is intentionally not used as the level
      Arguments.of(Map.of("layer", "1"), true, 0.0),
      // An area spanning several levels has no single level
      Arguments.of(Map.of("level", "0;1"), true, null)
    );
  }

  @ParameterizedTest
  @MethodSource("areaLevels")
  void recordLevelOfAreaEdges(
    Map<String, String> tags,
    boolean visibility,
    @Nullable Double expectedLevel
  ) {
    var corner = node(0, new WgsCoordinate(0, 0));
    var area = List.of(
      corner,
      node(1, new WgsCoordinate(0.001, 0)),
      node(2, new WgsCoordinate(0.001, 0.001)),
      node(3, new WgsCoordinate(0, 0.001))
    );
    // With visibility, only areas reachable from a way get edges
    var outside = node(4, new WgsCoordinate(-0.001, 0));
    var provider = TestOsmProvider.of()
      .addAreaFromNodes(way -> {
        way.withTag("highway", "pedestrian");
        tags.forEach(way::withTag);
      }, area)
      .addWayFromNodes(way -> way.withTag("highway", "footway"), outside, corner)
      .build();
    var graph = new Graph();
    var osmInfoRepository = new DefaultOsmInfoGraphBuildRepository();

    OsmModuleTestFactory.of(provider)
      .withGraph(graph)
      .withOsmInfoGraphBuildRepository(osmInfoRepository)
      .builder()
      .withAreaVisibility(visibility)
      .build()
      .buildGraph();

    var areaEdges = ListUtils.ofIterable(graph.findEdges(AreaEdge.class));
    assertThat(areaEdges).isNotEmpty();
    for (var edge : areaEdges) {
      var level = osmInfoRepository.findSingleLevel(edge);
      if (expectedLevel == null) {
        assertThat(level).isEmpty();
      } else {
        assertThat(level).hasValue(expectedLevel);
      }
    }
  }
}
