package org.opentripplanner.street.linking.moduletests;

import static com.google.common.truth.Truth.assertThat;

import org.junit.jupiter.api.Test;
import org.opentripplanner.street.linking.DefaultGraphBuildLinker;
import org.opentripplanner.street.linking.TestGraphBuildLinkerBuilder;
import org.opentripplanner.street.model.StreetTraversalPermission;
import org.opentripplanner.street.model.vertex.VehicleParkingEntranceVertex;

/// Linking vehicle parking entrances during the graph build. The street network is a footway and,
/// about 55 meters north of it, a car-only road. The entrance is about 11 meters north of the
/// middle of the footway.
class VehicleParkingTest {

  private static final double ENTRANCE_LAT = 0.0001;
  private static final double ENTRANCE_LON = 0.001;
  private static final double CAR_ROAD_LAT = 0.0005;

  private final TestGraphBuildLinkerBuilder env = new TestGraphBuildLinkerBuilder();
  private final DefaultGraphBuildLinker subject;

  VehicleParkingTest() {
    env.twoWayStreet(0, 0, 0, 0.002, StreetTraversalPermission.PEDESTRIAN);
    env.twoWayStreet(CAR_ROAD_LAT, 0, CAR_ROAD_LAT, 0.002, StreetTraversalPermission.CAR);
    subject = env.build();
  }

  @Test
  void linkWalkAccessibleEntrance() {
    subject.linkVehicleParkingEntrance(entrance(true, false));

    assertThat(env.summarizeEdges()).containsExactly(
      "(0,0) → (0,0.001) PEDESTRIAN ♿✅",
      "(0,0.001) → (0,0) PEDESTRIAN ♿✅",
      "(0,0.001) → (0,0.002) PEDESTRIAN ♿✅",
      "(0,0.002) → (0,0.001) PEDESTRIAN ♿✅",
      "(0,0.001) linked to (0.0001,0.001)[Vehicle parking F:entrance]",
      "(0,0.001) linked to (0.0001,0.001)[Vehicle parking F:entrance]",
      "(0.0001,0.001)[Vehicle parking F:entrance] linked to (0,0.001)",
      "(0.0001,0.001)[Vehicle parking F:entrance] linked to (0,0.001)",
      "(0.0005,0) → (0.0005,0.002) CAR ♿✅",
      "(0.0005,0.002) → (0.0005,0) CAR ♿✅"
    );
  }

  @Test
  void linkCarAccessibleEntrance() {
    subject.linkVehicleParkingEntrance(entrance(false, true));

    assertThat(env.summarizeEdges()).containsExactly(
      "(0,0) → (0,0.002) PEDESTRIAN ♿✅",
      "(0,0.002) → (0,0) PEDESTRIAN ♿✅",
      "(0.0005,0.001) linked to (0.0001,0.001)[Vehicle parking F:entrance]",
      "(0.0005,0.001) linked to (0.0001,0.001)[Vehicle parking F:entrance]",
      "(0.0001,0.001)[Vehicle parking F:entrance] linked to (0.0005,0.001)",
      "(0.0001,0.001)[Vehicle parking F:entrance] linked to (0.0005,0.001)",
      "(0.0005,0) → (0.0005,0.001) CAR ♿✅",
      "(0.0005,0.001) → (0.0005,0) CAR ♿✅",
      "(0.0005,0.001) → (0.0005,0.002) CAR ♿✅",
      "(0.0005,0.002) → (0.0005,0.001) CAR ♿✅"
    );
  }

  @Test
  void linkWalkAndCarAccessibleEntrance() {
    subject.linkVehicleParkingEntrance(entrance(true, true));

    assertThat(env.summarizeEdges()).containsExactly(
      "(0,0) → (0,0.001) PEDESTRIAN ♿✅",
      "(0,0.001) → (0,0) PEDESTRIAN ♿✅",
      "(0,0.001) → (0,0.002) PEDESTRIAN ♿✅",
      "(0,0.002) → (0,0.001) PEDESTRIAN ♿✅",
      "(0,0.001) linked to (0.0001,0.001)[Vehicle parking F:entrance]",
      "(0,0.001) linked to (0.0001,0.001)[Vehicle parking F:entrance]",
      "(0.0001,0.001)[Vehicle parking F:entrance] linked to (0,0.001)",
      "(0.0001,0.001)[Vehicle parking F:entrance] linked to (0,0.001)",
      "(0.0005,0.001) linked to (0.0001,0.001)[Vehicle parking F:entrance]",
      "(0.0005,0.001) linked to (0.0001,0.001)[Vehicle parking F:entrance]",
      "(0.0001,0.001)[Vehicle parking F:entrance] linked to (0.0005,0.001)",
      "(0.0001,0.001)[Vehicle parking F:entrance] linked to (0.0005,0.001)",
      "(0.0005,0) → (0.0005,0.001) CAR ♿✅",
      "(0.0005,0.001) → (0.0005,0) CAR ♿✅",
      "(0.0005,0.001) → (0.0005,0.002) CAR ♿✅",
      "(0.0005,0.002) → (0.0005,0.001) CAR ♿✅"
    );
  }

  private VehicleParkingEntranceVertex entrance(boolean walkAccessible, boolean carAccessible) {
    return env.vehicleParkingEntrance(ENTRANCE_LAT, ENTRANCE_LON, walkAccessible, carAccessible);
  }
}
