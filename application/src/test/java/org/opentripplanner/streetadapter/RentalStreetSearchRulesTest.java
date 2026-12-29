package org.opentripplanner.streetadapter;

import static org.junit.jupiter.api.Assertions.assertFalse;

import org.junit.jupiter.api.Test;
import org.opentripplanner.model.GenericLocation;
import org.opentripplanner.routing.api.request.RouteRequest;

class RentalStreetSearchRulesTest {

  @Test
  void accessNeverKeepsTheRentedVehicle() {
    var request = RouteRequest.of()
      .withFrom(GenericLocation.fromCoordinate(59.9, 10.7))
      .withTo(GenericLocation.fromCoordinate(59.91, 10.71))
      .withPreferences(p ->
        p
          .withBike(b -> b.withRental(r -> r.withAllowArrivingInRentedVehicleAtDestination(true)))
          .withCar(c -> c.withRental(r -> r.withAllowArrivingInRentedVehicleAtDestination(true)))
          .withScooter(s ->
            s.withRental(r -> r.withAllowArrivingInRentedVehicleAtDestination(true))
          )
      )
      .buildRequest();

    var preferences = RentalStreetSearchRules.accessRequest(request).preferences();

    assertFalse(preferences.bike().rental().allowArrivingInRentedVehicleAtDestination());
    assertFalse(preferences.car().rental().allowArrivingInRentedVehicleAtDestination());
    assertFalse(preferences.scooter().rental().allowArrivingInRentedVehicleAtDestination());
  }
}
