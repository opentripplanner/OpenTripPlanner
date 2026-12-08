package org.opentripplanner.model.plan.itineraryreference;

import java.time.Duration;
import java.util.Objects;
import java.util.Set;
import org.opentripplanner.core.model.basic.Cost;
import org.opentripplanner.routing.api.request.preference.BikePreferences;
import org.opentripplanner.routing.api.request.preference.CarPreferences;
import org.opentripplanner.routing.api.request.preference.ScooterPreferences;
import org.opentripplanner.routing.api.request.preference.TimeSlopeSafetyTriangle;
import org.opentripplanner.routing.api.request.preference.VehicleRentalPreferences;
import org.opentripplanner.routing.api.request.preference.VehicleWalkingPreferences;
import org.opentripplanner.street.model.VehicleRoutingOptimizeType;
import org.opentripplanner.utils.lang.Units;
import org.opentripplanner.utils.time.DurationUtils;

/**
 * The preferences a client set for the vehicle of a bike, car or scooter rental access or egress.
 * An {@link ItineraryReference} keeps them, so a refetch routes the rental vehicle the same way.
 * All other preferences of the rental mode, like the rental pickup time, are set by the server, so
 * a refetch uses the server's current values.
 * <p>
 * Each type holds exactly the preferences that are kept, and {@link RentalPreferencesSerializer}
 * writes all of them to the token. A preference that changes how a rented vehicle is routed and
 * that a client can set belongs here, or a refetch quietly uses the server's value instead.
 * <p>
 * The values are checked like in the request preferences, so a token holds only values a request
 * accepts.
 */
public sealed interface ClientRentalPreferences
  permits ClientRentalPreferences.Bike, ClientRentalPreferences.Car, ClientRentalPreferences.Scooter
{
  /** The client's choice of rental networks and whether it may keep the vehicle. */
  VehicleRental rental();

  /** The client's preferences for riding and walking a rented bike. */
  record Bike(
    double speed,
    double reluctance,
    VehicleRoutingOptimizeType optimizeType,
    TimeSlopeSafetyTriangle optimizeTriangle,
    VehicleWalking walking,
    VehicleRental rental
  ) implements ClientRentalPreferences {
    public Bike {
      speed = Units.speed(speed);
      reluctance = Units.reluctance(reluctance);
      Objects.requireNonNull(optimizeType);
      Objects.requireNonNull(optimizeTriangle);
      Objects.requireNonNull(walking);
      Objects.requireNonNull(rental);
    }

    /** The client's part of {@code bike}. */
    public static Bike of(BikePreferences bike) {
      return new Bike(
        bike.speed(),
        bike.reluctance(),
        bike.optimizeType(),
        bike.optimizeTriangle(),
        VehicleWalking.of(bike.walking()),
        VehicleRental.of(bike.rental())
      );
    }

    /** Sets these preferences, and keeps the others in {@code bike}. */
    public void applyTo(BikePreferences.Builder bike) {
      bike
        .withSpeed(speed)
        .withReluctance(reluctance)
        .withOptimizeType(optimizeType)
        .withOptimizeTriangle(triangle -> applyTriangle(optimizeTriangle, triangle))
        .withWalking(walking::applyTo)
        .withRental(rental::applyTo);
    }
  }

  /** The client's preferences for driving a rented car. */
  record Car(double reluctance, VehicleRental rental) implements ClientRentalPreferences {
    public Car {
      reluctance = Units.reluctance(reluctance);
      Objects.requireNonNull(rental);
    }

    /** The client's part of {@code car}. */
    public static Car of(CarPreferences car) {
      return new Car(car.reluctance(), VehicleRental.of(car.rental()));
    }

    /** Sets these preferences, and keeps the others in {@code car}. */
    public void applyTo(CarPreferences.Builder car) {
      car.withReluctance(reluctance).withRental(rental::applyTo);
    }
  }

  /** The client's preferences for riding a rented scooter. */
  record Scooter(
    double speed,
    double reluctance,
    VehicleRoutingOptimizeType optimizeType,
    TimeSlopeSafetyTriangle optimizeTriangle,
    VehicleRental rental
  ) implements ClientRentalPreferences {
    public Scooter {
      speed = Units.speed(speed);
      reluctance = Units.reluctance(reluctance);
      Objects.requireNonNull(optimizeType);
      Objects.requireNonNull(optimizeTriangle);
      Objects.requireNonNull(rental);
    }

    /** The client's part of {@code scooter}. */
    public static Scooter of(ScooterPreferences scooter) {
      return new Scooter(
        scooter.speed(),
        scooter.reluctance(),
        scooter.optimizeType(),
        scooter.optimizeTriangle(),
        VehicleRental.of(scooter.rental())
      );
    }

    /** Sets these preferences, and keeps the others in {@code scooter}. */
    public void applyTo(ScooterPreferences.Builder scooter) {
      scooter
        .withSpeed(speed)
        .withReluctance(reluctance)
        .withOptimizeType(optimizeType)
        .withOptimizeTriangle(triangle -> applyTriangle(optimizeTriangle, triangle))
        .withRental(rental::applyTo);
    }
  }

  /**
   * The client's rental networks, and whether it may keep the rented vehicle at the destination,
   * and at what cost. The part of {@link VehicleRentalPreferences} a client sets.
   */
  record VehicleRental(
    Set<String> allowedNetworks,
    Set<String> bannedNetworks,
    boolean allowArrivingInRentedVehicleAtDestination,
    Cost arrivingInRentalVehicleAtDestinationCost
  ) {
    public VehicleRental {
      allowedNetworks = Set.copyOf(allowedNetworks);
      bannedNetworks = Set.copyOf(bannedNetworks);
      Objects.requireNonNull(arrivingInRentalVehicleAtDestinationCost);
    }

    static VehicleRental of(VehicleRentalPreferences rental) {
      return new VehicleRental(
        rental.allowedNetworks(),
        rental.bannedNetworks(),
        rental.allowArrivingInRentedVehicleAtDestination(),
        rental.arrivingInRentalVehicleAtDestinationCost()
      );
    }

    void applyTo(VehicleRentalPreferences.Builder rental) {
      rental
        .withAllowedNetworks(allowedNetworks)
        .withBannedNetworks(bannedNetworks)
        .withAllowArrivingInRentedVehicleAtDestination(allowArrivingInRentedVehicleAtDestination)
        .withArrivingInRentalVehicleAtDestinationCost(
          arrivingInRentalVehicleAtDestinationCost.toSeconds()
        );
    }
  }

  /**
   * How the client walks a bike it does not ride, for example up stairs. The part of
   * {@link VehicleWalkingPreferences} a client sets.
   */
  record VehicleWalking(
    double speed,
    double reluctance,
    Duration mountDismountTime,
    Cost mountDismountCost
  ) {
    public VehicleWalking {
      speed = Units.speed(speed);
      reluctance = Units.reluctance(reluctance);
      DurationUtils.requireNonNegative(mountDismountTime, "mountDismountTime");
      Objects.requireNonNull(mountDismountCost);
    }

    static VehicleWalking of(VehicleWalkingPreferences walking) {
      return new VehicleWalking(
        walking.speed(),
        walking.reluctance(),
        walking.mountDismountTime(),
        walking.mountDismountCost()
      );
    }

    void applyTo(VehicleWalkingPreferences.Builder walking) {
      walking
        .withSpeed(speed)
        .withReluctance(reluctance)
        .withMountDismountTime(mountDismountTime)
        .withMountDismountCost(mountDismountCost.toSeconds());
    }
  }

  /** The builder starts empty, so all three values are set at once. */
  private static void applyTriangle(
    TimeSlopeSafetyTriangle from,
    TimeSlopeSafetyTriangle.Builder to
  ) {
    to.withTime(from.time()).withSlope(from.slope()).withSafety(from.safety());
  }
}
