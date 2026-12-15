package org.opentripplanner.street.linking.moduletests;

import static com.google.common.truth.Truth.assertThat;

import org.junit.jupiter.api.Test;
import org.opentripplanner.street.linking.DefaultGraphBuildLinker;
import org.opentripplanner.street.linking.TestGraphBuildLinkerBuilder;
import org.opentripplanner.street.model.StreetTraversalPermission;

/// Linking station entrances and station centroids during the graph build. The street network is
/// a single footway, and the vertices are about 11 meters north of its middle.
class StationTest {

  private static final double LAT = 0.0001;
  private static final double LON = 0.001;

  private final TestGraphBuildLinkerBuilder env = new TestGraphBuildLinkerBuilder();
  private final DefaultGraphBuildLinker subject;

  StationTest() {
    env.twoWayStreet(0, 0, 0, 0.002, StreetTraversalPermission.PEDESTRIAN);
    subject = env.build();
  }

  @Test
  void linkTransitEntrance() {
    var entrance = env.transitEntrance(LAT, LON);

    subject.linkTransitEntrance(entrance, null);

    assertThat(env.summarizeEdges()).containsExactly(
      "(0,0) → (0,0.001) PEDESTRIAN ♿✅",
      "(0,0.001) → (0,0) PEDESTRIAN ♿✅",
      "(0,0.001) → (0,0.002) PEDESTRIAN ♿✅",
      "(0,0.002) → (0,0.001) PEDESTRIAN ♿✅",
      "(0,0.001) linked to (0.0001,0.001)",
      "(0,0.001) linked to (0.0001,0.001)",
      "(0.0001,0.001) linked to (0,0.001)",
      "(0.0001,0.001) linked to (0,0.001)"
    );
  }

  @Test
  void linkStationCentroid() {
    var centroid = env.stationCentroid(LAT, LON);

    subject.linkStationCentroid(centroid);

    assertThat(env.summarizeEdges()).containsExactly(
      "(0,0) → (0,0.001) PEDESTRIAN ♿✅",
      "(0,0.001) → (0,0) PEDESTRIAN ♿✅",
      "(0,0.001) → (0,0.002) PEDESTRIAN ♿✅",
      "(0,0.002) → (0,0.001) PEDESTRIAN ♿✅",
      "(0,0.001) linked to (0.0001,0.001)",
      "(0,0.001) linked to (0.0001,0.001)",
      "(0.0001,0.001) linked to (0,0.001)",
      "(0.0001,0.001) linked to (0,0.001)"
    );
  }
}
