package org.opentripplanner.transit.model.filter.transit;

/**
 * Whether an entity affected by an alert resolves to something in the transit data. This is
 * independent of the {@link AlertEntityType}, so that for example alerts on routes which don't
 * exist can be selected separately from alerts on existing routes.
 */
public enum AlertEntityResolution {
  /**
   * The entity exists in the transit data. For entities which refer to several things, for example
   * a stop on a route, all of them must exist.
   */
  RESOLVED,
  /**
   * The entity doesn't exist in the transit data or the alert has no recognised entity.
   */
  UNRESOLVED,
}
