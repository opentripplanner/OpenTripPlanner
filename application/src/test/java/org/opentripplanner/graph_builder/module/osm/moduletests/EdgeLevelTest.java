package org.opentripplanner.graph_builder.module.osm.moduletests;

import static com.google.common.truth.Truth.assertThat;

import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.opentripplanner.graph_builder.module.osm.OsmModuleTestFactory;
import org.opentripplanner.osm.TestOsmProvider;
import org.opentripplanner.osm.model.OsmWay;
import org.opentripplanner.street.graph.Graph;
import org.opentripplanner.street.service.osminfo.internal.DefaultOsmInfoGraphBuildRepository;
import org.opentripplanner.utils.collection.ListUtils;

/// The OSM import records the level of street edges for linking.
class EdgeLevelTest {

  static Stream<Arguments> levels() {
    return Stream.of(
      Arguments.of(Map.of(), 0),
      Arguments.of(Map.of("level", "-1"), -1),
      Arguments.of(Map.of("level", "0"), 0),
      Arguments.of(Map.of("layer", "1"), 1),
      Arguments.of(Map.of("level", "-1", "layer", "1"), -1),
      // A way spanning several levels has no single level
      Arguments.of(Map.of("level", "0;1"), 0)
    );
  }

  @ParameterizedTest
  @MethodSource("levels")
  void recordLevelOfStreetEdges(Map<String, String> tags, double expectedLevel) {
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
      assertThat(osmInfoRepository.findLevel(edge)).isEqualTo(expectedLevel);
    }
  }
}
