package org.opentripplanner.graph_builder.module.islandpruning.moduletests;

import static com.google.common.truth.Truth.assertWithMessage;
import static org.opentripplanner.graph_builder.module.islandpruning.IslandPruningLinkingEnvironment.edgeSummary;
import static org.opentripplanner.graph_builder.module.islandpruning.IslandPruningLinkingEnvironment.hasWalkableStreetEdge;
import static org.opentripplanner.graph_builder.module.islandpruning.IslandPruningLinkingEnvironment.linkTargets;
import static org.opentripplanner.street.model.StreetModelForTest.bidirectional;
import static org.opentripplanner.street.model.StreetModelForTest.intersectionVertex;
import static org.opentripplanner.street.model.StreetModelForTest.streetEdgeBuilder;
import static org.opentripplanner.street.model.StreetModelForTest.transitEntranceVertex;
import static org.opentripplanner.street.model.StreetTraversalPermission.PEDESTRIAN;

import java.util.List;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.Test;
import org.opentripplanner.graph_builder.module.islandpruning.IslandPruningLinkingEnvironment;
import org.opentripplanner.graph_builder.module.islandpruning.IslandPruningParameters;
import org.opentripplanner.street.model.edge.Edge;
import org.opentripplanner.street.model.vertex.IntersectionVertex;
import org.opentripplanner.street.model.vertex.TransitEntranceVertex;
import org.opentripplanner.street.model.vertex.Vertex;

/**
 * Cases where island pruning must leave the entrance links as they were. Stops and entrances on a
 * pruned island are unlinked and linked again (see {@link StrandedEntranceRelinkedTest}).
 */
class EntranceLinksKeptByPruningTest {

  /** 0.0001 degrees, about 11 meters at the equator. */
  private static final double U = 0.0001;

  private static final IslandPruningParameters PRUNE_BELOW_6 = IslandPruningParameters.of()
    .withPruningThresholdIslandWithoutStops(6)
    .withPruningThresholdIslandWithStops(6)
    .withAdaptivePruningFactor(1)
    .build();

  private static IntersectionVertex v(double lat, double lon) {
    return intersectionVertex(lat * U, lon * U);
  }

  /** A ring of eight intersections, about 44 x 44 m, never pruned. */
  private static List<IntersectionVertex> mainRing() {
    var ring = List.of(v(0, 0), v(0, 2), v(0, 4), v(2, 4), v(4, 4), v(4, 2), v(4, 0), v(2, 0));
    for (int i = 0; i < ring.size(); i++) {
      bidirectional(ring.get(i), ring.get((i + 1) % ring.size()));
    }
    return ring;
  }

  private static IslandPruningLinkingEnvironment env(
    List<IntersectionVertex> ring,
    Vertex... more
  ) {
    var env = IslandPruningLinkingEnvironment.of(ring.toArray(new Vertex[0]));
    for (Vertex vertex : more) {
      env.add(vertex);
    }
    return env;
  }

  private static List<Edge> edgesOf(Vertex vertex) {
    return Stream.concat(vertex.getOutgoing().stream(), vertex.getIncoming().stream()).toList();
  }

  private static void assertEdgesUnchanged(
    String what,
    List<String> before,
    IslandPruningLinkingEnvironment env
  ) {
    assertWithMessage("%s: island pruning must not change any other edge", what)
      .that(env.edgeSummary())
      .containsExactlyElementsIn(before);
  }

  @Test
  void entranceOnMainNetworkIsUntouched() {
    var ring = mainRing();
    // an island that gets pruned, unrelated to the entrance
    var i0 = v(6, 1);
    var i1 = v(6, 3);
    bidirectional(i0, i1);
    var entrance = transitEntranceVertex("main-entrance", 3.8 * U, 2 * U);
    var env = env(ring, i0, i1, entrance);
    env.addPathwayPlatform("platform", 2 * U, 2 * U, entrance);
    env.link();
    var before = linkTargets(entrance);
    var vertexCount = env.graph().getVertices().size();
    List<Vertex> island = List.of(i0, i1);
    var edgesOutsideIsland = edgeSummary(
      StreamSupport.stream(env.graph().listEdges().spliterator(), false)
        .filter(e -> !island.contains(e.getFromVertex()) && !island.contains(e.getToVertex()))
        .toList()
    );

    env.prune(PRUNE_BELOW_6);

    assertWithMessage("Precondition: entrance is linked").that(before).isNotEmpty();
    assertEdgesUnchanged("Entrance next to the main network", edgesOutsideIsland, env);
    assertWithMessage("Only the pruned island's two intersections are removed")
      .that(env.graph().getVertices().size())
      .isEqualTo(vertexCount - 2);
  }

  @Test
  void linkedEntranceIsNotLinkedAgainWhenAnotherIsRelinked() {
    var ring = mainRing();
    var i0 = v(6, 1);
    var i1 = v(6, 3);
    bidirectional(i0, i1);
    var mainEntrance = transitEntranceVertex("main-entrance", 3.8 * U, 2 * U);
    var islandEntrance = transitEntranceVertex("island-entrance", 5.8 * U, 2 * U);
    var env = env(ring, i0, i1, mainEntrance, islandEntrance);
    env.addPathwayPlatform("platform", 2 * U, 2 * U, mainEntrance);
    env.addPathwayPlatform("island-platform", 7 * U, 2 * U, islandEntrance);
    env.link();
    var before = edgeSummary(edgesOf(mainEntrance));

    env.prune(PRUNE_BELOW_6);

    assertWithMessage("Precondition: the entrance on the island is relinked")
      .that(linkTargets(islandEntrance))
      .containsExactly(ring.get(5));
    assertWithMessage("Entrance next to the main network must not get duplicate links")
      .that(edgeSummary(edgesOf(mainEntrance)))
      .containsExactlyElementsIn(before);
  }

  @Test
  void entranceThatWasNeverLinkedStaysUnlinked() {
    var ring = mainRing();
    // about 330 m away from any street, outside the linking radius
    var entrance = transitEntranceVertex("far-entrance", 30 * U, 30 * U);
    var env = env(ring, entrance);
    env.addPathwayPlatform("platform", 30 * U, 31 * U, entrance);
    env.link();
    var before = env.edgeSummary();

    env.prune(PRUNE_BELOW_6);

    assertEdgesUnchanged("Entrance without links", before, env);

    assertWithMessage("Entrance without links must not be linked by pruning")
      .that(linkTargets(entrance))
      .isEmpty();
  }

  @Test
  void entranceOnDeadEndConvertedToNoThruKeepsItsLinks() {
    var ring = mainRing();
    // Dead end reachable from the ring only through a destination-only connector: it is not
    // removed, its edges become no-thru-traffic instead. Walking there is still allowed.
    var e = v(0, 6);
    var f = v(0, 8);
    bidirectional(e, f);
    var b = ring.get(2);
    streetEdgeBuilder(b, e, 22, PEDESTRIAN).withWalkNoThruTraffic(true).buildAndConnect();
    streetEdgeBuilder(e, b, 22, PEDESTRIAN).withWalkNoThruTraffic(true).buildAndConnect();
    var entrance = transitEntranceVertex("dead-end-entrance", 0.2 * U, 7 * U);
    var env = env(ring, e, f, entrance);
    env.addPathwayPlatform("platform", 1 * U, 7 * U, entrance);
    env.link();
    var before = linkTargets(entrance);
    var edgesBefore = env.edgeSummary();

    env.prune(PRUNE_BELOW_6);

    assertWithMessage("Precondition: entrance is linked to the dead end").that(before).isNotEmpty();
    assertWithMessage("Precondition: dead end is still walkable")
      .that(before.stream().allMatch(t -> hasWalkableStreetEdge(t)))
      .isTrue();
    assertEdgesUnchanged("Entrance on a no-thru dead end", edgesBefore, env);
  }

  @Test
  void entranceOnRetainedFerryIslandIsUntouched() {
    var ring = mainRing();
    // A small, distant island that only serves a ferry stop is never pruned.
    var i0 = v(100, 100);
    var i1 = v(100, 102);
    bidirectional(i0, i1);
    var entrance = transitEntranceVertex("ferry-entrance", 100.2 * U, 101 * U);
    var env = env(ring, i0, i1, entrance);
    env.addStop("ferry", 99.8 * U, 101 * U, true);
    env.addPathwayPlatform("platform", 101 * U, 101 * U, entrance);
    env.link();
    var before = linkTargets(entrance);
    var edgesBefore = env.edgeSummary();

    env.prune(PRUNE_BELOW_6);

    assertWithMessage("Precondition: entrance is linked").that(before).isNotEmpty();
    assertEdgesUnchanged("Entrance on a ferry island", edgesBefore, env);
  }

  @Test
  void entranceLinkedToMainNetworkAndIslandIsUntouched() {
    var ring = mainRing();
    var i0 = v(6, 1);
    var i1 = v(6, 3);
    bidirectional(i0, i1);
    // Equally far from the ring and the island: it is linked to both, which connects them, so the
    // island is not an island any more and is not pruned.
    TransitEntranceVertex entrance = transitEntranceVertex("shared-entrance", 5 * U, 2 * U);
    var env = env(ring, i0, i1, entrance);
    env.addPathwayPlatform("platform", 5 * U, 1.5 * U, entrance);
    env.link();
    var before = linkTargets(entrance);
    var edgesBefore = env.edgeSummary();

    env.prune(PRUNE_BELOW_6);

    assertWithMessage("Precondition: entrance is linked to more than one street vertex")
      .that(before.size())
      .isGreaterThan(1);
    assertEdgesUnchanged("Entrance linked to the ring and the island", edgesBefore, env);
  }

  @Test
  void stopOnPrunedIslandIsStillRelinked() {
    var ring = mainRing();
    var i0 = v(6, 1);
    var i1 = v(6, 3);
    bidirectional(i0, i1);
    var env = env(ring, i0, i1);
    var stop = env.addStop("stop", 5.8 * U, 2 * U, false);
    env.link();

    env.prune(PRUNE_BELOW_6);

    // the closest walkable street vertex is the ring intersection south of the stop
    assertWithMessage("Stops on pruned islands are relinked, as before")
      .that(linkTargets(stop))
      .containsExactly(ring.get(5));
  }
}
