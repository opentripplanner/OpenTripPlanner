package org.opentripplanner.graph_builder.module.islandpruning.moduletests;

import static com.google.common.truth.Truth.assertWithMessage;
import static org.opentripplanner.graph_builder.module.islandpruning.IslandPruningLinkingEnvironment.hasPathway;
import static org.opentripplanner.graph_builder.module.islandpruning.IslandPruningLinkingEnvironment.hasWalkableStreetEdge;
import static org.opentripplanner.graph_builder.module.islandpruning.IslandPruningLinkingEnvironment.linkTargets;
import static org.opentripplanner.street.model.StreetModelForTest.bidirectional;
import static org.opentripplanner.street.model.StreetModelForTest.intersectionVertex;
import static org.opentripplanner.street.model.StreetModelForTest.transitEntranceVertex;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.opentripplanner.graph_builder.module.islandpruning.IslandPruningLinkingEnvironment;
import org.opentripplanner.graph_builder.module.islandpruning.IslandPruningParameters;
import org.opentripplanner.graph_builder.module.islandpruning.PrunedStopIsland;
import org.opentripplanner.street.model.vertex.IntersectionVertex;
import org.opentripplanner.street.model.vertex.Vertex;

/**
 * An entrance linked to a pruned island must be linked to the remaining street network again,
 * like stops are. Otherwise a station that is only reachable through pathways can't be entered
 * on foot (#7153).
 */
class StrandedEntranceRelinkedTest {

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

  @Test
  void entranceOnPrunedIslandIsRelinkedToMainNetwork() {
    // Main street network: a ring of eight intersections (about 44 x 44 m), larger than the island
    // so that it is never considered for pruning.
    var a = v(0, 0);
    var m1 = v(0, 2);
    var b = v(0, 4);
    var m2 = v(2, 4);
    var c = v(4, 4);
    var m3 = v(4, 2);
    var d = v(4, 0);
    var m4 = v(2, 0);
    bidirectional(a, m1);
    bidirectional(m1, b);
    bidirectional(b, m2);
    bidirectional(m2, c);
    bidirectional(c, m3);
    bidirectional(m3, d);
    bidirectional(d, m4);
    bidirectional(m4, a);

    // Island: a short street about 22 m north of the main network, not connected to it.
    var i0 = v(6, 1);
    var i1 = v(6, 3);
    bidirectional(i0, i1);

    // The entrance stands right next to the island street, so the initial linking connects it to
    // the island. The platform is only reachable through the entrance.
    var entrance = transitEntranceVertex("entrance", 5.8 * U, 2 * U);
    var env = IslandPruningLinkingEnvironment.of(a, m1, b, m2, c, m3, d, m4, i0, i1, entrance);
    var platform = env.addPathwayPlatform("platform", 7 * U, 2 * U, entrance);
    env.link();

    List<Vertex> islandVertices = List.of(i0, i1);
    var initialTargets = linkTargets(entrance);
    assertWithMessage("Precondition: entrance is initially linked to the island street")
      .that(initialTargets)
      .isNotEmpty();

    // The island has 2 intersections, the entrance and the split vertices created by linking: a
    // threshold of 6 prunes it.
    env.prune(
      IslandPruningParameters.of()
        .withPruningThresholdIslandWithoutStops(6)
        .withPruningThresholdIslandWithStops(6)
        .withAdaptivePruningFactor(1)
        .build()
    );

    assertWithMessage("Precondition: the island street lost its walk access")
      .that(islandVertices.stream().anyMatch(v -> hasWalkableStreetEdge(v)))
      .isFalse();
    assertWithMessage("Precondition: pathways between entrance and platform are kept")
      .that(hasPathway(entrance, platform) && hasPathway(platform, entrance))
      .isTrue();

    var targets = linkTargets(entrance);
    assertWithMessage(
      "Entrance must be linked to walkable street vertices after pruning, but its links are %s",
      targets
        .stream()
        .map(t -> describe(env, t))
        .toList()
    )
      .that(!targets.isEmpty() && targets.stream().allMatch(t -> hasWalkableStreetEdge(t)))
      .isTrue();
    var issue = onlyPrunedStopIsland(env);
    assertWithMessage("The platform connected by pathways must not be reported as unlinked")
      .that(issue.stopLabels())
      .isEmpty();
    assertWithMessage("The unlinked entrance is reported as an issue")
      .that(issue.entranceLabels())
      .isEqualTo(entrance.getLabel().toString());
    assertWithMessage("Entrance must not stay linked to the vertices of the pruned island")
      .that(
        targets.stream().anyMatch(t -> initialTargets.contains(t) || islandVertices.contains(t))
      )
      .isFalse();
  }

  @Test
  void entranceOnPrunedIslandOutOfLinkingRangeLosesItsLinks() {
    var ring = mainRing();
    // Island: a short street about 180 m north of the main network, beyond the linking radius.
    var i0 = v(20, 1);
    var i1 = v(20, 3);
    bidirectional(i0, i1);
    var entrance = transitEntranceVertex("entrance", 19.8 * U, 2 * U);
    var env = IslandPruningLinkingEnvironment.of(ring.toArray(new Vertex[0]));
    env.add(i0).add(i1).add(entrance);
    var platform = env.addPathwayPlatform("platform", 21 * U, 2 * U, entrance);
    env.link();

    List<Vertex> islandVertices = List.of(i0, i1);
    var initialTargets = linkTargets(entrance);
    assertWithMessage("Precondition: entrance is initially linked to the island street")
      .that(initialTargets)
      .isNotEmpty();

    env.prune(PRUNE_BELOW_6);

    assertWithMessage("Precondition: pathways between entrance and platform are kept")
      .that(hasPathway(entrance, platform) && hasPathway(platform, entrance))
      .isTrue();
    assertWithMessage(
      "Entrance that cannot be linked again must not keep links to the pruned island, but its links are %s",
      linkTargets(entrance)
        .stream()
        .map(t -> describe(env, t))
        .toList()
    )
      .that(linkTargets(entrance))
      .isEmpty();
    assertWithMessage("The pruned island and its split vertices are removed from the graph")
      .that(
        islandVertices.stream().anyMatch(env.graph()::containsVertex) ||
          initialTargets.stream().anyMatch(env.graph()::containsVertex)
      )
      .isFalse();
  }

  @Test
  void stopAndEntranceOnSameIslandAreReportedTogether() {
    var ring = mainRing();
    var i0 = v(6, 1);
    var i1 = v(6, 3);
    bidirectional(i0, i1);
    var entrance = transitEntranceVertex("entrance", 6 * U, U);
    var env = IslandPruningLinkingEnvironment.of(ring.toArray(new Vertex[0]));
    env.add(i0).add(i1).add(entrance);
    var stop = env.addStop("stop", 6 * U, 3 * U, false);
    env.link();

    env.prune(PRUNE_BELOW_6);

    var issue = onlyPrunedStopIsland(env);
    assertWithMessage("The issue must list the unlinked stop")
      .that(issue.stopLabels())
      .isEqualTo(stop.getLabel().toString());
    assertWithMessage("The same issue must list the unlinked entrance")
      .that(issue.entranceLabels())
      .isEqualTo(entrance.getLabel().toString());
    assertWithMessage("The message must identify both the stop and the entrance")
      .that(issue.getMessage())
      .contains("stops " + stop.getLabel() + ". Entrances: " + entrance.getLabel());
  }

  private static PrunedStopIsland onlyPrunedStopIsland(IslandPruningLinkingEnvironment env) {
    var issues = env
      .issues()
      .stream()
      .filter(PrunedStopIsland.class::isInstance)
      .map(PrunedStopIsland.class::cast)
      .toList();
    assertWithMessage("The pruned island must produce exactly one PrunedStopIsland issue")
      .that(issues)
      .hasSize(1);
    return issues.getFirst();
  }

  /** A ring of eight intersections, about 44 x 44 m, never pruned. */
  private static List<IntersectionVertex> mainRing() {
    var ring = List.of(v(0, 0), v(0, 2), v(0, 4), v(2, 4), v(4, 4), v(4, 2), v(4, 0), v(2, 0));
    for (int i = 0; i < ring.size(); i++) {
      bidirectional(ring.get(i), ring.get((i + 1) % ring.size()));
    }
    return ring;
  }

  private static String describe(IslandPruningLinkingEnvironment env, Vertex v) {
    return String.format(
      "%s(%s,%s) walkable=%s inGraph=%s",
      v.getLabel(),
      v.getLat(),
      v.getLon(),
      hasWalkableStreetEdge(v),
      env.graph().containsVertex(v)
    );
  }
}
