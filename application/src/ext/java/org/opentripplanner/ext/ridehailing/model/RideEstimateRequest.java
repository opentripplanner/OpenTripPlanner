package org.opentripplanner.ext.ridehailing.model;

import org.opentripplanner.core.geometry.WgsCoordinate;

public record RideEstimateRequest(
  WgsCoordinate startPosition,
  WgsCoordinate endPosition,
  boolean wheelchairAccessible
) {}
