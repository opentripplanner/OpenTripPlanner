package org.opentripplanner.street.api.stopdistance;

import org.opentripplanner.core.model.id.FeedScopedId;

/// The straight-line and street distance between two nearby transit stops.
///
public final class StopDistance {

  private final FeedScopedId from;
  private final FeedScopedId to;
  private final double directDistance_m;
  private final double streetDistance_m;

  ///
  /// @param from           the id of the origin stop
  /// @param to             the id of the destination stop
  /// @param directDistance_m the straight-line distance in meters
  /// @param streetDistance_m the walking distance along the street network in meters, or a negative
  /// value if no street route was found
  public StopDistance(
    FeedScopedId from,
    FeedScopedId to,
    double directDistance_m,
    double streetDistance_m
  ) {
    this.from = from;
    this.to = to;
    this.directDistance_m = directDistance_m;
    this.streetDistance_m = streetDistance_m;
  }

  /// Whether a street route between the two stops was found.
  public boolean isRouted() {
    return streetDistance_m >= 0;
  }

  /// The street distance divided by the straight-line distance, or `0` if the stops are at the same
  /// location. A high ratio indicates a detour, often caused by missing or incorrect OSM data.
  public double ratio() {
    return directDistance_m != 0 ? streetDistance_m / directDistance_m : 0;
  }

  public FeedScopedId fromStop() {
    return from;
  }

  public FeedScopedId toStop() {
    return to;
  }

  public double directDistanceMeters() {
    return directDistance_m;
  }

  public double streetDistanceMeters() {
    return streetDistance_m;
  }
}
