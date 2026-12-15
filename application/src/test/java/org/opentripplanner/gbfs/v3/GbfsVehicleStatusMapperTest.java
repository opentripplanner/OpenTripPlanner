package org.opentripplanner.gbfs.v3;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mobilitydata.gbfs.v3_0.vehicle_status.GBFSRentalUris;
import org.mobilitydata.gbfs.v3_0.vehicle_status.GBFSVehicle;
import org.opentripplanner.core.model.i18n.I18NString;
import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.service.vehiclerental.model.RentalVehicleType;
import org.opentripplanner.service.vehiclerental.model.VehicleRentalSystem;
import org.opentripplanner.street.model.RentalFormFactor;

class GbfsVehicleStatusMapperTest {

  public static final VehicleRentalSystem SYSTEM = new VehicleRentalSystem(
    "123",
    I18NString.of("123"),
    I18NString.of("123"),
    I18NString.of("123"),
    "https://example.com"
  );
  public static final GbfsVehicleStatusMapper MAPPER = new GbfsVehicleStatusMapper(
    SYSTEM,
    Map.of(
      "scooter",
      new RentalVehicleType(
        new FeedScopedId("1", "scooter"),
        I18NString.of("Scooter"),
        RentalFormFactor.SCOOTER,
        RentalVehicleType.PropulsionType.COMBUSTION,
        null
      )
    )
  );

  @Test
  void noType() {
    var vehicle = new GBFSVehicle();
    vehicle.setVehicleId("999999999");
    vehicle.setLat(1d);
    vehicle.setLon(1d);
    var mapped = MAPPER.mapVehicleStatus(vehicle);

    assertEquals("Default vehicle type", mapped.name().toString());
  }

  @Test
  void withDefaultType() {
    var vehicle = new GBFSVehicle();
    vehicle.setVehicleId("999999999");
    vehicle.setLat(1d);
    vehicle.setLon(1d);
    vehicle.setVehicleTypeId("bike");
    var mapped = MAPPER.mapVehicleStatus(vehicle);
    assertEquals("Default vehicle type", mapped.name().toString());
  }

  @Test
  void withType() {
    var vehicle = new GBFSVehicle();
    vehicle.setVehicleId("999999999");
    vehicle.setLat(1d);
    vehicle.setLon(1d);
    vehicle.setVehicleTypeId("scooter");
    vehicle.setCurrentRangeMeters(2000d);
    var mapped = MAPPER.mapVehicleStatus(vehicle);

    assertEquals("Scooter", mapped.name().toString());
  }

  @Test
  void withRentalUris() {
    var vehicle = freeFloatingVehicle();
    vehicle.setRentalUris(
      new GBFSRentalUris()
        .withAndroid("https://example.com/android")
        .withIos("https://example.com/ios")
        .withWeb("https://example.com/web")
    );
    var mapped = MAPPER.mapVehicleStatus(vehicle);

    var uris = mapped.rentalUris();
    assertNotNull(uris);
    assertEquals("https://example.com/android", uris.android());
    assertEquals("https://example.com/ios", uris.ios());
    assertEquals("https://example.com/web", uris.web());
  }

  @Test
  void withoutRentalUris() {
    var mapped = MAPPER.mapVehicleStatus(freeFloatingVehicle());

    assertNull(mapped.rentalUris());
  }

  @Test
  void withAvailableUntil() {
    var vehicle = freeFloatingVehicle();
    vehicle.setAvailableUntil("2026-12-10T15:00:00Z");
    var mapped = MAPPER.mapVehicleStatus(vehicle);

    assertEquals(Optional.of(Instant.parse("2026-12-10T15:00:00Z")), mapped.availableUntil());
  }

  @Test
  void withAvailableUntilWithOffset() {
    var vehicle = freeFloatingVehicle();
    vehicle.setAvailableUntil("2026-12-10T16:00:00+01:00");
    var mapped = MAPPER.mapVehicleStatus(vehicle);

    assertEquals(Optional.of(Instant.parse("2026-12-10T15:00:00Z")), mapped.availableUntil());
  }

  @Test
  void withInvalidAvailableUntil() {
    var vehicle = freeFloatingVehicle();
    vehicle.setAvailableUntil("not-a-timestamp");
    var mapped = MAPPER.mapVehicleStatus(vehicle);

    assertNotNull(mapped);
    assertEquals(Optional.empty(), mapped.availableUntil());
  }

  @Test
  void withoutAvailableUntil() {
    var mapped = MAPPER.mapVehicleStatus(freeFloatingVehicle());

    assertEquals(Optional.empty(), mapped.availableUntil());
  }

  private static GBFSVehicle freeFloatingVehicle() {
    var vehicle = new GBFSVehicle();
    vehicle.setVehicleId("999999999");
    vehicle.setLat(1d);
    vehicle.setLon(1d);
    return vehicle;
  }
}
