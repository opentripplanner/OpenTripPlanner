package org.opentripplanner.street.model.edge;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.opentripplanner.street.model.StreetModelFactory.intersectionVertex;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.opentripplanner.street.api.request.StreetSearchRequest;
import org.opentripplanner.street.geometry.TestCoordinates;
import org.opentripplanner.street.model.StreetMode;
import org.opentripplanner.street.model.StreetModelFactory;
import org.opentripplanner.street.search.state.State;

public class StreetEdgeTraversalDistanceTest {

  /**
   * We test that length is really in the correct unit.
   */
  @ParameterizedTest
  @EnumSource(StreetMode.class)
  void lengthIsInMeters(StreetMode mode) {
    var v0 = intersectionVertex(TestCoordinates.BERLIN_TV_TOWER);
    var v1 = intersectionVertex(TestCoordinates.BERLIN_BRANDENBURG_GATE);
    var edge = StreetModelFactory.streetEdge(v0, v1);
    assertTrue(edge.getDistanceMeters() >= 2000d);
    assertTrue(edge.getDistanceMeters() <= 3000d);
    State s0 = new State(
      v0,
      StreetSearchRequest.copyOf(StreetSearchRequest.DEFAULT).withMode(mode).build()
    );
    State s1 = edge.traverse(s0)[0];
    assertTrue(s1.getTraversalDistanceMeters() >= 2000d);
    assertTrue(s1.getTraversalDistanceMeters() <= 3000d);
  }
}
