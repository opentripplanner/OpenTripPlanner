package org.opentripplanner.apis.gtfs.model;

import org.opentripplanner.core.model.id.FeedScopedId;

/// A stop and the distance to it from an origin, like another stop or a coordinate. This is the
/// source object of the `stopAtDistance` GraphQL type.
///
/// @param distance the distance to the stop in meters
public record StopAtDistance(FeedScopedId stopId, double distance) {}
