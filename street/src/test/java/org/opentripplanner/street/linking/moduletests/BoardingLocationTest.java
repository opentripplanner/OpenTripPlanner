package org.opentripplanner.street.linking.moduletests;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Set;
import org.junit.jupiter.api.Test;
import org.opentripplanner.street.geometry.SphericalDistanceLibrary;
import org.opentripplanner.street.linking.TestGraphBuildLinkerBuilder;
import org.opentripplanner.street.model.StreetModelFactory;
import org.opentripplanner.street.model.StreetTraversalPermission;
import org.opentripplanner.street.model.vertex.StreetVertex;

/// Linking OSM boarding locations and platforms during the graph build.
class BoardingLocationTest {

  /// About 11 meters north of the middle of the footway.
  private static final double BOARDING_LOCATION_LAT = 0.0001;
  private static final double BOARDING_LOCATION_LON = 0.001;

  private final TestGraphBuildLinkerBuilder env = new TestGraphBuildLinkerBuilder();

  @Test
  void linkBoardingLocationWithPlatformConnectors() {
    env.twoWayStreet(0, 0, 0, 0.002, StreetTraversalPermission.PEDESTRIAN);
    var subject = env.build();
    var boardingLocation = env.boardingLocation(BOARDING_LOCATION_LAT, BOARDING_LOCATION_LON);

    subject.linkBoardingLocation(boardingLocation);

    // The footway is split once per direction, so there is a connector to each split vertex.
    assertThat(env.summarizeEdges()).containsExactly(
      "(0,0) → (0,0.001) PEDESTRIAN ♿✅",
      "(0,0.001) → (0,0) PEDESTRIAN ♿✅",
      "(0,0.001) → (0,0.002) PEDESTRIAN ♿✅",
      "(0,0.002) → (0,0.001) PEDESTRIAN ♿✅",
      "(0,0.001) → (0.0001,0.001) PEDESTRIAN_AND_BICYCLE ♿✅",
      "(0,0.001) → (0.0001,0.001) PEDESTRIAN_AND_BICYCLE ♿✅",
      "(0.0001,0.001) → (0,0.001) PEDESTRIAN_AND_BICYCLE ♿✅",
      "(0.0001,0.001) → (0,0.001) PEDESTRIAN_AND_BICYCLE ♿✅"
    );
    for (var connector : boardingLocation.getOutgoingStreetEdges()) {
      assertEquals(
        SphericalDistanceLibrary.distance(
          boardingLocation.getCoordinate(),
          connector.getToVertex().getCoordinate()
        ),
        connector.getDistanceMeters(),
        0.01
      );
    }
  }

  @Test
  void linkToPlatformEdgesOnlySplitsThem() {
    var platform = env
      .twoWayStreet(0, 0, 0, 0.002, StreetTraversalPermission.PEDESTRIAN)
      .getFirst();
    var subject = env.build();
    var boardingLocation = env.boardingLocation(BOARDING_LOCATION_LAT, BOARDING_LOCATION_LON);

    Set<StreetVertex> attachmentPoints = subject.linkToPlatformEdges(
      boardingLocation,
      Set.of(platform)
    );

    assertThat(attachmentPoints).hasSize(1);
    // Only the given direction of the platform is split, and the boarding location is not linked.
    assertThat(env.summarizeEdges()).containsExactly(
      "(0,0) → (0,0.001) PEDESTRIAN ♿✅",
      "(0,0.001) → (0,0.002) PEDESTRIAN ♿✅",
      "(0,0.002) → (0,0) PEDESTRIAN ♿✅"
    );
  }

  @Test
  void linkToPlatformArea() {
    var v0 = env.vertex(1, 1);
    var v1 = env.vertex(1, 1.001);
    var v2 = env.vertex(1.001, 1.001);
    var v3 = env.vertex(1.001, 1);
    var areaGroup = StreetModelFactory.areaGroup(v0, v1, v2, v3)
      .withVisibilityVertices(v0, v2)
      .build();
    var subject = env.build();
    var vertex = StreetModelFactory.intersectionVertex(1.0005, 1.0005);

    subject.linkToPlatformArea(vertex, areaGroup);

    // The vertex is connected to the visibility vertices of the area, in both directions.
    assertThat(env.summarizeEdges()).containsExactly(
      "(1,1) → (1,1.001) PEDESTRIAN_AND_BICYCLE ♿✅",
      "(1,1) → (1.0005,1.0005) PEDESTRIAN_AND_BICYCLE ♿✅",
      "(1,1) → (1.001,1) PEDESTRIAN_AND_BICYCLE ♿✅",
      "(1,1.001) → (1,1) PEDESTRIAN_AND_BICYCLE ♿✅",
      "(1,1.001) → (1.001,1.001) PEDESTRIAN_AND_BICYCLE ♿✅",
      "(1.0005,1.0005) → (1,1) PEDESTRIAN_AND_BICYCLE ♿✅",
      "(1.0005,1.0005) → (1.001,1.001) PEDESTRIAN_AND_BICYCLE ♿✅",
      "(1.001,1) → (1,1) PEDESTRIAN_AND_BICYCLE ♿✅",
      "(1.001,1) → (1.001,1.001) PEDESTRIAN_AND_BICYCLE ♿✅",
      "(1.001,1.001) → (1,1.001) PEDESTRIAN_AND_BICYCLE ♿✅",
      "(1.001,1.001) → (1.0005,1.0005) PEDESTRIAN_AND_BICYCLE ♿✅",
      "(1.001,1.001) → (1.001,1) PEDESTRIAN_AND_BICYCLE ♿✅"
    );
  }
}
