package org.opentripplanner.routing.algorithm.raptoradapter.router.street;

import java.util.HashSet;
import java.util.Set;
import org.opentripplanner.routing.api.request.RouteRequest;
import org.opentripplanner.service.vehiclerental.GeofencingZoneService;
import org.opentripplanner.service.vehiclerental.model.GeofencingZone;
import org.opentripplanner.street.model.StreetMode;
import org.opentripplanner.street.model.vertex.Vertex;

/// Rules for street searches with a rental vehicle. They are kept in one place, so every search
/// that computes rental street legs uses the vehicle the same way.
public final class RentalStreetSearchRules {

  private RentalStreetSearchRules() {}

  /// The request for an access search. An access ends at a boarding stop, where a rented vehicle
  /// has to be dropped off, so the access never keeps it, whatever the destination policy says.
  public static RouteRequest accessRequest(RouteRequest request) {
    return request
      .copyOf()
      .withPreferences(preferences ->
        preferences
          .withBike(b -> b.withRental(r -> r.withAllowArrivingInRentedVehicleAtDestination(false)))
          .withCar(c -> c.withRental(r -> r.withAllowArrivingInRentedVehicleAtDestination(false)))
          .withScooter(s ->
            s.withRental(r -> r.withAllowArrivingInRentedVehicleAtDestination(false))
          )
      )
      .buildRequest();
  }

  /// The geofencing zones at the destination of an arrive-by search with a rental vehicle. The
  /// search starts at its destination, so without them it could drop off a free-floating vehicle
  /// where that is not allowed. Empty for any other search.
  public static Set<GeofencingZone> arriveByDestinationZones(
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
