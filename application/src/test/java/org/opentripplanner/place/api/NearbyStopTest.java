package org.opentripplanner.place.api;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.opentripplanner.core.model.id.FeedScopedIdForTestFactory.id;

import org.junit.jupiter.api.Test;

class NearbyStopTest {

  @Test
  void testIsBetter() {
    // We only test the distance here, since the compareTo method used should have a more complete
    // unit-test including tests on state weight.
    var a = TestNearbyStopFactory.nearbyStop(id("A"), 20.0);
    var b = TestNearbyStopFactory.nearbyStop(id("A"), 30.0);

    assertTrue(a.isBetter(b));
    assertFalse(b.isBetter(a));

    var sameDistance = TestNearbyStopFactory.nearbyStop(id("A"), 20.0);
    assertFalse(a.isBetter(sameDistance));
    assertFalse(sameDistance.isBetter(a));
  }
}
