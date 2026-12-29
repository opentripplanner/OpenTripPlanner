package org.opentripplanner.transit.model.timetable;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;
import org.opentripplanner.core.model.id.FeedScopedId;

class VehicleAssignmentTest {

  private static final FeedScopedId VEHICLE = new FeedScopedId("F", "Vehicle");
  private static final String VEHICLE_TYPE = "F:VehicleType:1";

  @Test
  void isNullWhenNothingKnown() {
    assertNull(VehicleAssignment.ofNullable(null, null));
  }

  @Test
  void keepsTheKnownReferences() {
    assertEquals(new VehicleAssignment(VEHICLE, null), VehicleAssignment.ofNullable(VEHICLE, null));
    assertEquals(
      new VehicleAssignment(null, VEHICLE_TYPE),
      VehicleAssignment.ofNullable(null, VEHICLE_TYPE)
    );
    assertEquals(
      new VehicleAssignment(VEHICLE, VEHICLE_TYPE),
      VehicleAssignment.ofNullable(VEHICLE, VEHICLE_TYPE)
    );
  }
}
