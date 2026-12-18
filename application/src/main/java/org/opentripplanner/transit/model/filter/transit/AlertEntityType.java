package org.opentripplanner.transit.model.filter.transit;

/**
 * The type of entity affected by an alert, used when filtering alerts by the entities they affect.
 * <p>
 * The type depends only on the kind of the entity, not on whether it exists in the transit data:
 * a route which doesn't exist is still a {@link #ROUTE}. Use {@link AlertEntityResolution} to
 * select entities based on whether they exist. {@link #UNKNOWN} is only used for entities which
 * don't refer to anything recognised.
 */
public enum AlertEntityType {
  AGENCY,
  PATTERN,
  ROUTE,
  ROUTE_TYPE,
  STOP,
  STOP_ON_ROUTE,
  STOP_ON_TRIP,
  TRIP,
  UNKNOWN,
}
