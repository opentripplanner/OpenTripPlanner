package org.opentripplanner.service.shape;

import org.opentripplanner.service.shape.model.CompactLineStringSequence;
import org.opentripplanner.transit.model.network.TripPattern;

/**
 * A read-only, request-scoped view over a {@link ShapeRepositorySnapshot}. Real-time shapes
 * override scheduled shapes when both are present.
 */
public interface ShapeService {
  /**
   * The shape of the trip pattern.
   * <p>
   * If no stored shape is available, a shape with straight lines between the stops is returned.
   * This should not happen, but it keeps otherwise valid trips usable if a data inconsistency
   * leaves a pattern without a shape.
   */
  CompactLineStringSequence getTripPatternShape(TripPattern tripPattern);
}
