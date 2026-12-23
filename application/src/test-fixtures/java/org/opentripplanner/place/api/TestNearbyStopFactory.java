package org.opentripplanner.place.api;

import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.street.api.path.VertexArrival;

/// Creates [NearbyStop]s for tests which do not need the path to the stop.
public final class TestNearbyStopFactory {

  private TestNearbyStopFactory() {}

  /// A stop without a path to it. Its arrival is [VertexArrival#EMPTY], so it has no duration and
  /// no cost.
  public static NearbyStop nearbyStop(FeedScopedId stopId, double distance) {
    return new NearbyStop(stopId, distance, VertexArrival.EMPTY);
  }
}
