package org.opentripplanner.model.plan.itineraryreference;

import java.time.Duration;
import java.util.Set;
import org.opentripplanner.core.model.basic.Cost;
import org.opentripplanner.routing.api.request.preference.RoutingPreferencesBuilder;
import org.opentripplanner.routing.api.request.preference.TimeSlopeSafetyTriangle;
import org.opentripplanner.street.model.VehicleRoutingOptimizeType;

/// Rental preferences of a client, where every value differs from its default, so a test fails if
/// one of them is lost. They are built with the constructors, so a preference added to
/// {@link ClientRentalPreferences} needs a value here too. The bike network names include the
/// characters used to encode them, and an empty name.
public final class ClientRentalPreferencesTestData {

  public static final ClientRentalPreferences.Bike BIKE = new ClientRentalPreferences.Bike(
    7.5,
    3.5,
    VehicleRoutingOptimizeType.TRIANGLE,
    new TimeSlopeSafetyTriangle(0.2, 0.3, 0.5),
    new ClientRentalPreferences.VehicleWalking(
      1.2,
      4.0,
      Duration.ofSeconds(45),
      Cost.costOfSeconds(90)
    ),
    new ClientRentalPreferences.VehicleRental(
      Set.of("a,b", "c\\d", "e+f|g"),
      Set.of(""),
      true,
      Cost.costOfSeconds(120)
    )
  );

  public static final ClientRentalPreferences.Car CAR = new ClientRentalPreferences.Car(
    4.5,
    new ClientRentalPreferences.VehicleRental(
      Set.of("car-a"),
      Set.of("car-b"),
      true,
      Cost.costOfSeconds(30)
    )
  );

  public static final ClientRentalPreferences.Scooter SCOOTER = new ClientRentalPreferences.Scooter(
    6.5,
    2.5,
    VehicleRoutingOptimizeType.FLAT_STREETS,
    new TimeSlopeSafetyTriangle(0.6, 0.1, 0.3),
    new ClientRentalPreferences.VehicleRental(
      Set.of("scooter-a"),
      Set.of("scooter-b"),
      true,
      Cost.costOfSeconds(60)
    )
  );

  private ClientRentalPreferencesTestData() {}

  /// Sets the client's bike, car and scooter preferences on {@code preferences}.
  public static void set(RoutingPreferencesBuilder preferences) {
    preferences.withBike(BIKE::applyTo).withCar(CAR::applyTo).withScooter(SCOOTER::applyTo);
  }
}
