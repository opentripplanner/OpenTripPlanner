package org.opentripplanner.street.linking.moduletests;

import static com.google.common.truth.Truth.assertWithMessage;

import org.junit.jupiter.api.Test;
import org.opentripplanner.street.linking.DefaultGraphBuildLinker;
import org.opentripplanner.street.linking.TestGraphBuildLinkerBuilder;
import org.opentripplanner.street.model.StreetTraversalPermission;

/// Linking when one of the edges spans several levels: it has no single level, so it is never a
/// candidate when linking on a specific level, even if it is the closest edge. The street network
/// is a footway at ground level and a footway about 33 meters south of it marked as multilevel.
class MultipleLevelsTest {

  private static final double LON = 0.001;
  private static final double TUNNEL_LAT = -0.0003;

  private final TestGraphBuildLinkerBuilder env = new TestGraphBuildLinkerBuilder();
  private final DefaultGraphBuildLinker subject;

  MultipleLevelsTest() {
    env.twoWayStreet(0, 0, 0, 0.002, StreetTraversalPermission.PEDESTRIAN);
    env.recordAsMultiLevel(
      env.twoWayStreet(TUNNEL_LAT, 0, TUNNEL_LAT, 0.002, StreetTraversalPermission.PEDESTRIAN)
    );
    subject = env.build();
  }

  @Test
  void multiLevelEdgeIsNotLinkedOnAnyLevel() {
    // About 5 meters from the multilevel footway and 28 meters from the ground footway
    var stop = env.transitStop(1, -0.00025, LON);

    subject.linkTransitStop(stop, 0.0);

    // Linked to the ground footway on its level, not to the closer multilevel footway
    assertWithMessage("Inspect graph at %s", env.geoJsonUrl())
      .that(env.summarizeLinks())
      .containsExactly(
        "(0,0.001) linked to (-0.00025,0.001)[street:1]",
        "(0,0.001) linked to (-0.00025,0.001)[street:1]",
        "(-0.00025,0.001)[street:1] linked to (0,0.001)",
        "(-0.00025,0.001)[street:1] linked to (0,0.001)"
      );
  }
}
