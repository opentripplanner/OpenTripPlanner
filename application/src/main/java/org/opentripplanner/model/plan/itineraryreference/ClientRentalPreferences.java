package org.opentripplanner.model.plan.itineraryreference;

import org.opentripplanner.routing.api.request.preference.BikePreferences;
import org.opentripplanner.routing.api.request.preference.CarPreferences;
import org.opentripplanner.routing.api.request.preference.ScooterPreferences;
import org.opentripplanner.routing.api.request.preference.TimeSlopeSafetyTriangle;
import org.opentripplanner.routing.api.request.preference.VehicleRentalPreferences;
import org.opentripplanner.routing.api.request.preference.VehicleWalkingPreferences;

/**
 * The bike, car and scooter preferences a client can set when it plans a trip with a rental access
 * or egress. An {@link ItineraryReference} keeps them, so a refetch routes the rental vehicle the
 * same way. The others, like the rental pickup time, are set by the server, so a refetch uses the
 * server's current values.
 * <p>
 * {@link RentalPreferencesSerializer} writes the same preferences to the token.
 */
public final class ClientRentalPreferences {

  private ClientRentalPreferences() {}

  /** {@code onto} with the client bike preferences of {@code from}. */
  public static BikePreferences copyBike(BikePreferences from, BikePreferences onto) {
    return onto
      .copyOf()
      .withSpeed(from.speed())
      .withReluctance(from.reluctance())
      .withOptimizeType(from.optimizeType())
      .withOptimizeTriangle(triangle -> copyTriangle(from.optimizeTriangle(), triangle))
      .withWalking(walking -> copyWalking(from.walking(), walking))
      .withRental(rental -> {
        copyNetworks(from.rental(), rental);
        copyDestinationPolicy(from.rental(), rental);
      })
      .build();
  }

  /** {@code onto} with the client car preferences of {@code from}. */
  public static CarPreferences copyCar(CarPreferences from, CarPreferences onto) {
    return onto
      .copyOf()
      .withReluctance(from.reluctance())
      .withRental(rental -> copyNetworks(from.rental(), rental))
      .build();
  }

  /** {@code onto} with the client scooter preferences of {@code from}. */
  public static ScooterPreferences copyScooter(ScooterPreferences from, ScooterPreferences onto) {
    return onto
      .copyOf()
      .withSpeed(from.speed())
      .withReluctance(from.reluctance())
      .withOptimizeType(from.optimizeType())
      .withOptimizeTriangle(triangle -> copyTriangle(from.optimizeTriangle(), triangle))
      .withRental(rental -> {
        copyNetworks(from.rental(), rental);
        copyDestinationPolicy(from.rental(), rental);
      })
      .build();
  }

  /** The client preferences of {@code bike}, with default values for all others. */
  static BikePreferences clientPartOf(BikePreferences bike) {
    return copyBike(bike, BikePreferences.DEFAULT);
  }

  /** The client preferences of {@code car}, with default values for all others. */
  static CarPreferences clientPartOf(CarPreferences car) {
    return copyCar(car, CarPreferences.DEFAULT);
  }

  /** The client preferences of {@code scooter}, with default values for all others. */
  static ScooterPreferences clientPartOf(ScooterPreferences scooter) {
    return copyScooter(scooter, ScooterPreferences.DEFAULT);
  }

  /** The builder starts empty, so all three values are set at once. */
  private static void copyTriangle(
    TimeSlopeSafetyTriangle from,
    TimeSlopeSafetyTriangle.Builder to
  ) {
    to.withTime(from.time()).withSlope(from.slope()).withSafety(from.safety());
  }

  private static void copyWalking(
    VehicleWalkingPreferences from,
    VehicleWalkingPreferences.Builder to
  ) {
    to.withSpeed(from.speed())
      .withReluctance(from.reluctance())
      .withMountDismountTime(from.mountDismountTime())
      .withMountDismountCost(from.mountDismountCost().toSeconds());
  }

  private static void copyNetworks(
    VehicleRentalPreferences from,
    VehicleRentalPreferences.Builder to
  ) {
    to.withAllowedNetworks(from.allowedNetworks()).withBannedNetworks(from.bannedNetworks());
  }

  /** Whether the rented vehicle may be kept at the destination, and at what cost. */
  private static void copyDestinationPolicy(
    VehicleRentalPreferences from,
    VehicleRentalPreferences.Builder to
  ) {
    to.withAllowArrivingInRentedVehicleAtDestination(
      from.allowArrivingInRentedVehicleAtDestination()
    ).withArrivingInRentalVehicleAtDestinationCost(
      from.arrivingInRentalVehicleAtDestinationCost().toSeconds()
    );
  }
}
