package org.opentripplanner.place.nearbystopfinder;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.opentripplanner.place.api.NearbyStop;
import org.opentripplanner.street.search.state.TestStateBuilder;
import org.opentripplanner.transit.model._data.TransitRepositoryForTest;
import org.opentripplanner.transit.model.site.RegularStop;

class StopFinderTraverseVisitorTest {

  static final RegularStop STOP = TransitRepositoryForTest.of().stop("a-stop", 1, 1).build();

  @Test
  void deduplicateStops() {
    var visitor = new StopFinderTraverseVisitor(1000);

    assertEquals(List.of(), visitor.stopsFound());
    var state1 = TestStateBuilder.ofWalking().streetEdge().stop(STOP).build();

    visitor.visitVertex(state1);

    final NearbyStop nearbyStop = NearbyStopFactory.nearbyStopForState(state1, STOP.getId());

    assertEquals(List.of(nearbyStop), visitor.stopsFound());

    visitor.visitVertex(state1);

    assertEquals(List.of(nearbyStop), visitor.stopsFound());

    // taking a different path to the same stop
    var state2 = TestStateBuilder.ofWalking().streetEdge().streetEdge().stop(STOP).build();

    visitor.visitVertex(state2);

    assertEquals(List.of(nearbyStop), visitor.stopsFound());
  }
}
