package org.opentripplanner.service.shape;

import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.service.shape.model.CompactLineStringSequence;
import org.opentripplanner.transit.model.network.TripPattern;

/**
 * A read-only, request-scoped view over a {@link ShapeRepositorySnapshot}. It serves the shapes of
 * trip patterns and trips, with one hop shape for each pair of consecutive stops. Real-time shapes
 * override scheduled shapes when both are present.
 */
public interface ShapeService {
  /**
   * The shape of the trip pattern. Trips of the pattern can follow other shapes, so use
   * {@link #getTripShape} when the trip is known.
   * <p>
   * If no stored shape is available, a shape with straight lines between the stops is returned.
   * This should not happen, but it keeps otherwise valid trips usable if a data inconsistency
   * leaves a pattern without a shape.
   */
  CompactLineStringSequence getTripPatternShape(TripPattern tripPattern);

  /**
   * The shape of the trip when it runs on the given trip pattern. Trips of one pattern can follow
   * different shapes. A trip without a shape of its own follows the
   * {@link #getTripPatternShape trip pattern shape}, including its straight-line fallback.
   */
  CompactLineStringSequence getTripShape(TripPattern tripPattern, FeedScopedId tripId);
}
