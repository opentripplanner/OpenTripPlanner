package org.opentripplanner.service.shape;

import org.jspecify.annotations.Nullable;
import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.service.shape.model.CompactLineStringSequence;

/**
 * An immutable, read-only snapshot of the shape data. This includes the shapes of the scheduled
 * trip patterns and trips, and of the patterns created by real-time updates. A new snapshot is
 * published each time a transaction that touched the {@link ShapeRepository} commits. Request
 * threads read a snapshot resolved at the start of the request, usually through the
 * request-scoped {@link ShapeService}.
 * <p>
 * The mutable {@link ShapeRepository} extends this interface, so that the writer thread can read
 * its own in-progress additions in the same way.
 */
public interface ShapeRepositorySnapshot {
  /**
   * The stored shape of the trip pattern with the given id, with realtime shapes taking precedence
   * over scheduled ones. Returns {@code null} when no shape is stored.
   */
  @Nullable
  CompactLineStringSequence getTripPatternShape(FeedScopedId tripPatternId);

  /**
   * The shape of the trip on the given scheduled trip pattern, if it differs from the shape of the
   * pattern, otherwise {@code null}. These shapes are imported at graph build time and are never
   * changed by real-time updates. A real-time pattern has no trip shapes.
   */
  @Nullable
  CompactLineStringSequence getScheduledTripShape(FeedScopedId tripPatternId, FeedScopedId tripId);
}
