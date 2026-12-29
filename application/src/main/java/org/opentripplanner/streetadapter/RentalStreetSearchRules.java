package org.opentripplanner.streetadapter;

import org.opentripplanner.routing.api.request.RouteRequest;

/// Rules for street searches with a rental vehicle. They are kept in one place, so every search
/// that computes rental street legs uses the vehicle the same way. The rules which only depend on
/// the street search are in the street module, like
/// [org.opentripplanner.street.search.ArriveByDestinationZones].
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
}
