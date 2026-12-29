package org.opentripplanner.street.search;

import java.util.HashSet;
import java.util.Set;
import org.opentripplanner.service.vehiclerental.GeofencingZoneService;
import org.opentripplanner.service.vehiclerental.model.GeofencingZone;
import org.opentripplanner.street.model.StreetMode;
import org.opentripplanner.street.model.vertex.Vertex;

/// The geofencing zones at the destination of an arriveBy search with a rental vehicle. The search
/// starts at its destination, so without them it could drop off a free-floating vehicle where that
/// is not allowed.
public final class ArriveByDestinationZones {

  private ArriveByDestinationZones() {}

  /// @return the zones containing any of the destinations, or empty for any search which is not
  ///         an arriveBy search with a rental vehicle
  public static Set<GeofencingZone> find(
    GeofencingZoneService geofencingZoneService,
    boolean arriveBy,
    StreetMode mode,
    Set<Vertex> destinations
  ) {
    if (!arriveBy || !mode.includesRenting() || !geofencingZoneService.hasIndexedZones()) {
      return Set.of();
    }
    var zones = new HashSet<GeofencingZone>();
    for (var vertex : destinations) {
      zones.addAll(geofencingZoneService.findZonesContaining(vertex.getCoordinate()));
    }
    return zones;
  }
}
