package org.opentripplanner.gbfs;

import org.jspecify.annotations.Nullable;

/**
 * A problem with a single zone in a GBFS {@code geofencing_zones} feed. The mapping code only
 * describes the problem; the caller decides how to report it, because the graph build has an issue
 * report and the realtime updater does not.
 *
 * @param zoneIndex Position of the zone in the feed. Zone names are optional and not unique.
 * @param detail    Technical explanation of the problem, if there is more to say than the type.
 */
public record GeofencingZoneProblem(
  Type type,
  int zoneIndex,
  @Nullable String zoneName,
  @Nullable String detail
) {
  /**
   * True if the zone was removed, so that its restrictions do not exist in OTP. False if the zone
   * is used in spite of the problem.
   */
  public boolean zoneRemoved() {
    return type != Type.INVALID_GEOMETRY;
  }

  /** A description of the problem and the zone it affects, for logs and reports. */
  public String describe() {
    var name = zoneName == null ? "without a name" : "'" + zoneName + "'";
    var text = "zone %s at index %d %s".formatted(name, zoneIndex, type.description);
    return detail == null ? text : text + ": " + detail;
  }

  public enum Type {
    /** The zone has no geometry, or an empty one. */
    MISSING_GEOMETRY("has no geometry"),
    /** The geometry cannot be represented in OTP, for example because a ring is not closed. */
    UNREADABLE_GEOMETRY("has a geometry that cannot be read"),
    /**
     * The geometry can be represented but is not topologically valid, for example because it
     * intersects itself. The zone is kept, but whether a point is inside it is not well-defined.
     */
    INVALID_GEOMETRY("has an invalid geometry"),
    /** The zone has no rules and therefore no effect. */
    NO_RULES("has no rules");

    private final String description;

    Type(String description) {
      this.description = description;
    }
  }
}
