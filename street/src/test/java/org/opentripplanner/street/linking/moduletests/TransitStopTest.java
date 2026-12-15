package org.opentripplanner.street.linking.moduletests;

import static com.google.common.truth.Truth.assertThat;

import org.junit.jupiter.api.Test;
import org.opentripplanner.street.linking.DefaultGraphBuildLinker;
import org.opentripplanner.street.linking.TestGraphBuildLinkerBuilder;
import org.opentripplanner.street.model.StreetTraversalPermission;

/// Linking transit stops during the graph build. The street network is a footway and, about 55
/// meters north of it, a car-only road. The stop is about 11 meters north of the middle of the
/// footway.
class TransitStopTest {

  private static final double STOP_LAT = 0.0001;
  private static final double STOP_LON = 0.001;
  private static final double CAR_ROAD_LAT = 0.0005;

  private final TestGraphBuildLinkerBuilder env = new TestGraphBuildLinkerBuilder();
  private final DefaultGraphBuildLinker subject;

  TransitStopTest() {
    env.twoWayStreet(0, 0, 0, 0.002, StreetTraversalPermission.PEDESTRIAN);
    env.twoWayStreet(CAR_ROAD_LAT, 0, CAR_ROAD_LAT, 0.002, StreetTraversalPermission.CAR);
    subject = env.build();
  }

  @Test
  void linkTransitStopToWalkableEdgeOnly() {
    var stop = env.transitStop(1, STOP_LAT, STOP_LON);

    subject.linkTransitStop(stop, null);

    // The footway is split once per direction, so there are two split vertices at the same
    // coordinate, and the stop is linked to both of them.
    assertThat(env.summarizeEdges()).containsExactly(
      "(0,0) → (0,0.001) PEDESTRIAN ♿✅",
      "(0,0.001) → (0,0) PEDESTRIAN ♿✅",
      "(0,0.001) → (0,0.002) PEDESTRIAN ♿✅",
      "(0,0.002) → (0,0.001) PEDESTRIAN ♿✅",
      "(0,0.001) linked to (0.0001,0.001)[street:1]",
      "(0,0.001) linked to (0.0001,0.001)[street:1]",
      "(0.0001,0.001)[street:1] linked to (0,0.001)",
      "(0.0001,0.001)[street:1] linked to (0,0.001)",
      "(0.0005,0) → (0.0005,0.002) CAR ♿✅",
      "(0.0005,0.002) → (0.0005,0) CAR ♿✅"
    );
  }

  @Test
  void linkTransitStopForWalkAndCar() {
    var stop = env.transitStop(1, STOP_LAT, STOP_LON);

    subject.linkTransitStopForWalkAndCar(stop, null);

    // The car road is linked once for every split vertex of the footway, so each car link exists
    // twice.
    assertThat(env.summarizeEdges()).containsExactly(
      "(0,0) → (0,0.001) PEDESTRIAN ♿✅",
      "(0,0.001) → (0,0) PEDESTRIAN ♿✅",
      "(0,0.001) → (0,0.002) PEDESTRIAN ♿✅",
      "(0,0.002) → (0,0.001) PEDESTRIAN ♿✅",
      "(0,0.001) linked to (0.0001,0.001)[street:1]",
      "(0,0.001) linked to (0.0001,0.001)[street:1]",
      "(0.0001,0.001)[street:1] linked to (0,0.001)",
      "(0.0001,0.001)[street:1] linked to (0,0.001)",
      "(0.0005,0.001) linked to (0.0001,0.001)[street:1]",
      "(0.0005,0.001) linked to (0.0001,0.001)[street:1]",
      "(0.0005,0.001) linked to (0.0001,0.001)[street:1]",
      "(0.0005,0.001) linked to (0.0001,0.001)[street:1]",
      "(0.0001,0.001)[street:1] linked to (0.0005,0.001)",
      "(0.0001,0.001)[street:1] linked to (0.0005,0.001)",
      "(0.0001,0.001)[street:1] linked to (0.0005,0.001)",
      "(0.0001,0.001)[street:1] linked to (0.0005,0.001)",
      "(0.0005,0) → (0.0005,0.001) CAR ♿✅",
      "(0.0005,0.001) → (0.0005,0) CAR ♿✅",
      "(0.0005,0.001) → (0.0005,0.002) CAR ♿✅",
      "(0.0005,0.002) → (0.0005,0.001) CAR ♿✅"
    );
  }
}
