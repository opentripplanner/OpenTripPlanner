package org.opentripplanner.routing.algorithm.raptoradapter.router.street;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.locationtech.jts.geom.Coordinate;
import org.opentripplanner._support.geometry.Polygons;
import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.model.GenericLocation;
import org.opentripplanner.routing.api.request.RouteRequest;
import org.opentripplanner.service.vehiclerental.GeofencingZoneService;
import org.opentripplanner.service.vehiclerental.model.GeofencingZone;
import org.opentripplanner.street.model.StreetMode;
import org.opentripplanner.street.model.StreetModelForTest;
import org.opentripplanner.street.model.vertex.Vertex;

class RentalStreetSearchRulesTest {

  private static final Vertex IN_ZONE = StreetModelForTest.intersectionVertex(59.9, 10.7);
  private static final Vertex OUTSIDE = StreetModelForTest.intersectionVertex(60.1, 10.9);
  private static final GeofencingZone ZONE = new GeofencingZone(
    new FeedScopedId("network", "no-drop-off"),
    null,
    Polygons.OSLO,
    true,
    false,
    null,
    false,
    null,
    null,
    0
  );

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

  /// Only an arrive-by search with a rental vehicle starts at its destination, so only it needs
  /// the zones there.
  @ParameterizedTest
  @CsvSource({ "true, BIKE_RENTAL, true", "false, BIKE_RENTAL, false", "true, WALK, false" })
  void arriveByDestinationZones(boolean arriveBy, StreetMode mode, boolean expectZone) {
    var zones = RentalStreetSearchRules.arriveByDestinationZones(
      new ZoneAt(IN_ZONE.getCoordinate()),
      arriveBy,
      mode,
      Set.of(IN_ZONE, OUTSIDE)
    );

    assertEquals(expectZone ? Set.of(ZONE) : Set.of(), zones);
  }

  /// {@link #ZONE} at the given coordinate, and no zones anywhere else.
  private record ZoneAt(Coordinate coordinate) implements GeofencingZoneService {
    @Override
    public Set<GeofencingZone> findZonesContaining(Coordinate coord) {
      return coordinate.equals2D(coord) ? Set.of(ZONE) : Set.of();
    }

    @Override
    public Set<GeofencingZone> findZonesContaining(Coordinate coord, String network) {
      return findZonesContaining(coord);
    }

    @Override
    public boolean hasIndexedZones() {
      return true;
    }

    @Override
    public Set<GeofencingZone> listZones() {
      return Set.of(ZONE);
    }
  }
}
