package org.opentripplanner.service.shape;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.opentripplanner.street.geometry.GeometryUtils.makeLineString;

import org.opentripplanner.service.shape.model.CompactLineStringSequence;
import org.opentripplanner.transit.model.network.TripPattern;

public final class ShapeAssertions {

  private static final double PACKED_COORDINATE_TOLERANCE = 0.0000015;

  private ShapeAssertions() {}

  public static void assertStraightLines(TripPattern pattern, CompactLineStringSequence shape) {
    int expectedHopCount = Math.max(pattern.numberOfStops() - 1, 0);
    assertEquals(expectedHopCount, shape.size(), "Unexpected number of hop shapes");

    for (int i = 0; i < expectedHopCount; i++) {
      var from = pattern.getStop(i).getCoordinate();
      var to = pattern.getStop(i + 1).getCoordinate();
      var expected = makeLineString(from, to);
      var actual = shape.get(i);

      assertTrue(
        expected.equalsExact(actual, PACKED_COORDINATE_TOLERANCE),
        "Hop %d was %s, expected %s".formatted(i, actual, expected)
      );
    }
  }
}
