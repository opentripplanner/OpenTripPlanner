package org.opentripplanner.street.linking.moduletests;

import static com.google.common.truth.Truth.assertWithMessage;

import org.junit.jupiter.api.Test;
import org.opentripplanner.street.linking.DefaultGraphBuildLinker;
import org.opentripplanner.street.linking.TestGraphBuildLinkerBuilder;
import org.opentripplanner.street.linking.VisibilityMode;
import org.opentripplanner.street.model.StreetTraversalPermission;
import org.opentripplanner.street.model.edge.AreaGroup;

/// Linking vertices to street edges on their own level during the graph build. The street network
/// is a footway at ground level, an underground footway at level -1 about 33 meters south of it,
/// and a car-only road about 55 meters north of it. Unless stated otherwise, vertices are linked
/// from a point about 11 meters north of the middle of the ground footway.
class LevelTest {

  private static final double LAT = 0.0001;
  private static final double LON = 0.001;
  private static final double CAR_ROAD_LAT = 0.0005;
  private static final double TUNNEL_LAT = -0.0003;
  private static final double TUNNEL_LEVEL = -1;

  private final TestGraphBuildLinkerBuilder env = new TestGraphBuildLinkerBuilder();
  private final DefaultGraphBuildLinker subject;

  LevelTest() {
    env.twoWayStreet(0, 0, 0, 0.002, StreetTraversalPermission.PEDESTRIAN);
    env.twoWayStreet(CAR_ROAD_LAT, 0, CAR_ROAD_LAT, 0.002, StreetTraversalPermission.CAR);
    env.recordLevel(
      env.twoWayStreet(TUNNEL_LAT, 0, TUNNEL_LAT, 0.002, StreetTraversalPermission.PEDESTRIAN),
      TUNNEL_LEVEL
    );
    subject = env.build();
  }

  @Test
  void linkTransitStopToEdgeOnSameLevel() {
    var stop = env.transitStop(1, LAT, LON);

    subject.linkTransitStop(stop, TUNNEL_LEVEL);

    // Linked to both directions of the tunnel, not to the closer ground footway
    assertWithMessage("Inspect graph at %s", env.geoJsonUrl())
      .that(env.summarizeLinks())
      .containsExactly(
        "(-0.0003,0.001) linked to (0.0001,0.001)[street:1]",
        "(-0.0003,0.001) linked to (0.0001,0.001)[street:1]",
        "(0.0001,0.001)[street:1] linked to (-0.0003,0.001)",
        "(0.0001,0.001)[street:1] linked to (-0.0003,0.001)"
      );
  }

  @Test
  void stopAtGroundLevelIsNotLinkedToCloserTunnel() {
    // About 5 meters from the tunnel and 28 meters from the ground footway
    var stop = env.transitStop(1, -0.00025, LON);

    subject.linkTransitStop(stop, 0.0);

    assertWithMessage("Inspect graph at %s", env.geoJsonUrl())
      .that(env.summarizeLinks())
      .containsExactly(
        "(0,0.001) linked to (-0.00025,0.001)[street:1]",
        "(0,0.001) linked to (-0.00025,0.001)[street:1]",
        "(-0.00025,0.001)[street:1] linked to (0,0.001)",
        "(-0.00025,0.001)[street:1] linked to (0,0.001)"
      );
  }

  @Test
  void stopWithoutLevelIsLinkedToClosestEdge() {
    // About 5 meters from the tunnel and 28 meters from the ground footway
    var stop = env.transitStop(1, -0.00025, LON);

    subject.linkTransitStop(stop, null);

    assertWithMessage("Inspect graph at %s", env.geoJsonUrl())
      .that(env.summarizeLinks())
      .containsExactly(
        "(-0.0003,0.001) linked to (-0.00025,0.001)[street:1]",
        "(-0.0003,0.001) linked to (-0.00025,0.001)[street:1]",
        "(-0.00025,0.001)[street:1] linked to (-0.0003,0.001)",
        "(-0.00025,0.001)[street:1] linked to (-0.0003,0.001)"
      );
  }

  @Test
  void linkToNearestEdgeIfNoneIsOnTheSameLevel() {
    var stop = env.transitStop(1, LAT, LON);

    subject.linkTransitStop(stop, 3.0);

    // Linked to the ground footway, the closest edge
    assertWithMessage("Inspect graph at %s", env.geoJsonUrl())
      .that(env.summarizeLinks())
      .containsExactly(
        "(0,0.001) linked to (0.0001,0.001)[street:1]",
        "(0,0.001) linked to (0.0001,0.001)[street:1]",
        "(0.0001,0.001)[street:1] linked to (0,0.001)",
        "(0.0001,0.001)[street:1] linked to (0,0.001)"
      );
  }

  @Test
  void halvesOfSplitEdgeKeepTheirLevel() {
    var first = env.transitStop(1, LAT, 0.0008);
    var second = env.transitStop(2, LAT, 0.0012);

    subject.linkTransitStop(first, TUNNEL_LEVEL);
    subject.linkTransitStop(second, TUNNEL_LEVEL);

    // The second stop links to the halves of the tunnel edges the first one split
    assertWithMessage("Inspect graph at %s", env.geoJsonUrl())
      .that(env.summarizeLinks())
      .containsExactly(
        "(-0.0003,0.0008) linked to (0.0001,0.0008)[street:1]",
        "(-0.0003,0.0008) linked to (0.0001,0.0008)[street:1]",
        "(0.0001,0.0008)[street:1] linked to (-0.0003,0.0008)",
        "(0.0001,0.0008)[street:1] linked to (-0.0003,0.0008)",
        "(-0.0003,0.0012) linked to (0.0001,0.0012)[street:2]",
        "(-0.0003,0.0012) linked to (0.0001,0.0012)[street:2]",
        "(0.0001,0.0012)[street:2] linked to (-0.0003,0.0012)",
        "(0.0001,0.0012)[street:2] linked to (-0.0003,0.0012)"
      );
  }

  @Test
  void linkTransitStopForWalkAndCarOnLevel() {
    var stop = env.transitStop(1, LAT, LON);

    subject.linkTransitStopForWalkAndCar(stop, TUNNEL_LEVEL);

    // The car road has no level, so the stop falls back to the nearest drivable edge. It is linked
    // once for every split vertex of the tunnel, so each car link exists twice.
    assertWithMessage("Inspect graph at %s", env.geoJsonUrl())
      .that(env.summarizeLinks())
      .containsExactly(
        "(-0.0003,0.001) linked to (0.0001,0.001)[street:1]",
        "(-0.0003,0.001) linked to (0.0001,0.001)[street:1]",
        "(0.0001,0.001)[street:1] linked to (-0.0003,0.001)",
        "(0.0001,0.001)[street:1] linked to (-0.0003,0.001)",
        "(0.0005,0.001) linked to (0.0001,0.001)[street:1]",
        "(0.0005,0.001) linked to (0.0001,0.001)[street:1]",
        "(0.0005,0.001) linked to (0.0001,0.001)[street:1]",
        "(0.0005,0.001) linked to (0.0001,0.001)[street:1]",
        "(0.0001,0.001)[street:1] linked to (0.0005,0.001)",
        "(0.0001,0.001)[street:1] linked to (0.0005,0.001)",
        "(0.0001,0.001)[street:1] linked to (0.0005,0.001)",
        "(0.0001,0.001)[street:1] linked to (0.0005,0.001)"
      );
  }

  @Test
  void linkTransitEntranceOnLevel() {
    var entrance = env.transitEntrance(LAT, LON);

    subject.linkTransitEntrance(entrance, TUNNEL_LEVEL);

    assertWithMessage("Inspect graph at %s", env.geoJsonUrl())
      .that(env.summarizeLinks())
      .containsExactly(
        "(-0.0003,0.001) linked to (0.0001,0.001)",
        "(-0.0003,0.001) linked to (0.0001,0.001)",
        "(0.0001,0.001) linked to (-0.0003,0.001)",
        "(0.0001,0.001) linked to (-0.0003,0.001)"
      );
  }

  @Test
  void linkToAreaEdgeOnSameLevel() {
    // A ground footway and a walkable area at level -1 in place of the tunnel
    var areaEnv = new TestGraphBuildLinkerBuilder();
    areaEnv.twoWayStreet(0, 0, 0, 0.002, StreetTraversalPermission.PEDESTRIAN);
    var areaStart = areaEnv.vertex(TUNNEL_LAT, 0);
    var areaEnd = areaEnv.vertex(TUNNEL_LAT, 0.002);
    var areaGroup = AreaGroup.of(null).build();
    areaEnv.areaEdge(areaStart, areaEnd, areaGroup);
    areaEnv.areaEdge(areaEnd, areaStart, areaGroup);
    areaEnv.recordLevel(areaGroup, TUNNEL_LEVEL);
    var linker = areaEnv.linker(VisibilityMode.TRAVERSE_AREA_EDGES);
    var first = areaEnv.transitStop(1, LAT, 0.0008);
    var second = areaEnv.transitStop(2, LAT, 0.0012);

    linker.linkTransitStop(first, TUNNEL_LEVEL);
    // The second stop links to a half of the area edge the first one split
    linker.linkTransitStop(second, TUNNEL_LEVEL);

    assertWithMessage("Inspect graph at %s", areaEnv.geoJsonUrl())
      .that(areaEnv.summarizeLinks())
      .containsExactly(
        "(-0.0003,0.0008) linked to (0.0001,0.0008)[street:1]",
        "(-0.0003,0.0008) linked to (0.0001,0.0008)[street:1]",
        "(0.0001,0.0008)[street:1] linked to (-0.0003,0.0008)",
        "(0.0001,0.0008)[street:1] linked to (-0.0003,0.0008)",
        "(-0.0003,0.0012) linked to (0.0001,0.0012)[street:2]",
        "(-0.0003,0.0012) linked to (0.0001,0.0012)[street:2]",
        "(0.0001,0.0012)[street:2] linked to (-0.0003,0.0012)",
        "(0.0001,0.0012)[street:2] linked to (-0.0003,0.0012)"
      );
  }
}
