package org.opentripplanner.gbfs;

import java.util.List;
import org.opentripplanner.service.vehiclerental.model.GeofencingZone;

/**
 * The result of mapping a GBFS {@code geofencing_zones} feed: the zones OTP can use, and the
 * problems found on the way.
 */
public record MappedGeofencingZones(
  List<GeofencingZone> zones,
  List<GeofencingZoneProblem> problems
) {
  public static final MappedGeofencingZones EMPTY = new MappedGeofencingZones(List.of(), List.of());

  public MappedGeofencingZones {
    zones = List.copyOf(zones);
    problems = List.copyOf(problems);
  }
}
