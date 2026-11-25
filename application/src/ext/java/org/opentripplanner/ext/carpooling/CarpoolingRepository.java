package org.opentripplanner.ext.carpooling;

import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import org.jspecify.annotations.Nullable;
import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.ext.carpooling.corridor.RoutableCarpoolTrip;
import org.opentripplanner.ext.carpooling.model.CarpoolTrip;

/**
 * Holds the driver trips ({@link CarpoolTrip}) in memory, each with its corridor
 * ({@link RoutableCarpoolTrip}).
 */
public interface CarpoolingRepository {
  /** Returns the current trips: those upserted and neither removed nor expired. */
  Collection<RoutableCarpoolTrip> getCarpoolTrips();

  /**
   * Returns the trip with the given id, or {@code null} when no such trip exists.
   */
  @Nullable
  RoutableCarpoolTrip getCarpoolTrip(FeedScopedId id);

  /** Returns the number of trips from the given feed. */
  int countCarpoolTrips(String feedId);

  /** Inserts the trip, replacing any trip with the same id. The trip is not validated. */
  void upsertCarpoolTrip(RoutableCarpoolTrip trip);

  /**
   * Removes the carpool trip with the given id. No-op if no trip with this id exists.
   */
  void removeCarpoolTrip(FeedScopedId id);

  /**
   * Removes the trips whose {@link CarpoolTrip#latestEndTime()} is more than {@code expiry} before
   * {@code now}. The sweep runs at most once per sweep interval, across all callers: a call made
   * before the interval has elapsed removes nothing.
   *
   * @return the number of trips removed, {@code 0} for a call made before the interval has elapsed
   */
  int removeExpiredTrips(Instant now, Duration expiry);
}
