package org.opentripplanner.place.nearbystopfinder;

import java.util.List;
import java.util.Set;
import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.place.api.NearbyStop;
import org.opentripplanner.street.api.path.VertexArrival;
import org.opentripplanner.street.model.vertex.TransitStopVertex;
import org.opentripplanner.street.path.DefaultVertexArrival;
import org.opentripplanner.street.search.state.State;

public class NearbyStopFactory {

  /**
   * Given a State at a StopVertex, bundle the stop's id together with information about how far
   * away it is and the path leading up to the given State.
   */
  public static NearbyStop nearbyStopForState(State state, FeedScopedId stopId) {
    var arrival = DefaultVertexArrival.of(state);
    return new NearbyStop(stopId, arrival.traversalDistance(), state.getVertex(), arrival);
  }

  /**
   * Create zero distance NearbyStops given a list of TransitStopVertices
   */
  public static List<NearbyStop> nearbyStopsForTransitStopVertices(
    Set<TransitStopVertex> stopVertices
  ) {
    if (stopVertices.isEmpty()) {
      return List.of();
    }

    return stopVertices
      .stream()
      .map(s -> new NearbyStop(s.getId(), 0d, s, VertexArrival.EMPTY))
      .toList();
  }
}
