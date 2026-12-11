package org.opentripplanner.model.plan.itineraryreference;

import static org.opentripplanner.model.plan.itineraryreference.ItineraryReferenceSerializer.finiteDouble;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.opentripplanner.core.model.basic.Cost;
import org.opentripplanner.framework.token.Token;
import org.opentripplanner.framework.token.TokenBuilder;
import org.opentripplanner.framework.token.TokenSchema;
import org.opentripplanner.model.plan.itineraryreference.ClientRentalPreferences.Bike;
import org.opentripplanner.model.plan.itineraryreference.ClientRentalPreferences.Car;
import org.opentripplanner.model.plan.itineraryreference.ClientRentalPreferences.Scooter;
import org.opentripplanner.routing.api.request.preference.TimeSlopeSafetyTriangle;
import org.opentripplanner.street.model.VehicleRoutingOptimizeType;
import org.opentripplanner.utils.text.CharacterEscapeFormatter;

/**
 * Converts the {@link ClientRentalPreferences} of an {@link ItineraryReference} to and from tokens
 * of their own, with every value they hold. The itinerary reference token holds each of them in
 * one field, so a reference without rental preferences only grows by three empty fields.
 */
final class RentalPreferencesSerializer {

  private static final String SPEED = "speed";
  private static final String RELUCTANCE = "reluctance";
  private static final String OPTIMIZE_TYPE = "optimizeType";
  private static final String TRIANGLE_TIME = "triangleTime";
  private static final String TRIANGLE_SLOPE = "triangleSlope";
  private static final String TRIANGLE_SAFETY = "triangleSafety";
  private static final String WALKING_SPEED = "walkingSpeed";
  private static final String WALKING_RELUCTANCE = "walkingReluctance";
  private static final String MOUNT_DISMOUNT_TIME = "mountDismountTime";
  private static final String MOUNT_DISMOUNT_COST = "mountDismountCost";
  private static final String ALLOWED_NETWORKS = "allowedNetworks";
  private static final String BANNED_NETWORKS = "bannedNetworks";
  private static final String ALLOW_KEEPING = "allowKeeping";
  private static final String KEEPING_COST = "keepingCost";

  private static final TokenSchema BIKE_SCHEMA = TokenSchema.ofVersion(1)
    .addString(SPEED)
    .addString(RELUCTANCE)
    .addString(OPTIMIZE_TYPE)
    .addString(TRIANGLE_TIME)
    .addString(TRIANGLE_SLOPE)
    .addString(TRIANGLE_SAFETY)
    .addString(WALKING_SPEED)
    .addString(WALKING_RELUCTANCE)
    .addDuration(MOUNT_DISMOUNT_TIME)
    .addInt(MOUNT_DISMOUNT_COST)
    .addString(ALLOWED_NETWORKS)
    .addString(BANNED_NETWORKS)
    .addBoolean(ALLOW_KEEPING)
    .addInt(KEEPING_COST)
    .build();

  private static final TokenSchema CAR_SCHEMA = TokenSchema.ofVersion(1)
    .addString(RELUCTANCE)
    .addString(ALLOWED_NETWORKS)
    .addString(BANNED_NETWORKS)
    .addBoolean(ALLOW_KEEPING)
    .addInt(KEEPING_COST)
    .build();

  private static final TokenSchema SCOOTER_SCHEMA = TokenSchema.ofVersion(1)
    .addString(SPEED)
    .addString(RELUCTANCE)
    .addString(OPTIMIZE_TYPE)
    .addString(TRIANGLE_TIME)
    .addString(TRIANGLE_SLOPE)
    .addString(TRIANGLE_SAFETY)
    .addString(ALLOWED_NETWORKS)
    .addString(BANNED_NETWORKS)
    .addBoolean(ALLOW_KEEPING)
    .addInt(KEEPING_COST)
    .build();

  /**
   * Network names are joined into one field. Each name ends with a terminator, so an empty set and
   * a set with one empty name are encoded differently.
   */
  private static final char NETWORK_TERMINATOR = ',';
  private static final CharacterEscapeFormatter NETWORK_FORMATTER = new CharacterEscapeFormatter(
    '\\',
    NETWORK_TERMINATOR,
    '+'
  );

  private RentalPreferencesSerializer() {}

  @Nullable
  static String encodeBike(@Nullable Bike bike) {
    if (bike == null) {
      return null;
    }
    var builder = BIKE_SCHEMA.encode();
    withRiding(
      builder,
      bike.speed(),
      bike.reluctance(),
      bike.optimizeType(),
      bike.optimizeTriangle()
    );
    withWalking(builder, bike.walking());
    withRental(builder, bike.rental());
    return builder.build();
  }

  static Bike decodeBike(String value) {
    var token = BIKE_SCHEMA.decode(value);
    return new Bike(
      number(token, SPEED),
      number(token, RELUCTANCE),
      optimizeType(token),
      triangle(token),
      walking(token),
      rental(token)
    );
  }

  @Nullable
  static String encodeCar(@Nullable Car car) {
    if (car == null) {
      return null;
    }
    var builder = CAR_SCHEMA.encode().withString(RELUCTANCE, Double.toString(car.reluctance()));
    withRental(builder, car.rental());
    return builder.build();
  }

  static Car decodeCar(String value) {
    var token = CAR_SCHEMA.decode(value);
    return new Car(number(token, RELUCTANCE), rental(token));
  }

  @Nullable
  static String encodeScooter(@Nullable Scooter scooter) {
    if (scooter == null) {
      return null;
    }
    var builder = SCOOTER_SCHEMA.encode();
    withRiding(
      builder,
      scooter.speed(),
      scooter.reluctance(),
      scooter.optimizeType(),
      scooter.optimizeTriangle()
    );
    withRental(builder, scooter.rental());
    return builder.build();
  }

  static Scooter decodeScooter(String value) {
    var token = SCOOTER_SCHEMA.decode(value);
    return new Scooter(
      number(token, SPEED),
      number(token, RELUCTANCE),
      optimizeType(token),
      triangle(token),
      rental(token)
    );
  }

  /**
   * The optimization type is stored as a plain string, not with {@code addEnum()}. See
   * {@link Token#getEnum} for why.
   */
  private static void withRiding(
    TokenBuilder builder,
    double speed,
    double reluctance,
    VehicleRoutingOptimizeType optimizeType,
    TimeSlopeSafetyTriangle triangle
  ) {
    builder
      .withString(SPEED, Double.toString(speed))
      .withString(RELUCTANCE, Double.toString(reluctance))
      .withString(OPTIMIZE_TYPE, optimizeType.name())
      .withString(TRIANGLE_TIME, Double.toString(triangle.time()))
      .withString(TRIANGLE_SLOPE, Double.toString(triangle.slope()))
      .withString(TRIANGLE_SAFETY, Double.toString(triangle.safety()));
  }

  private static VehicleRoutingOptimizeType optimizeType(Token token) {
    return VehicleRoutingOptimizeType.valueOf(token.getString(OPTIMIZE_TYPE).orElseThrow());
  }

  /** Built like in the request preferences, which normalize the values. */
  private static TimeSlopeSafetyTriangle triangle(Token token) {
    return TimeSlopeSafetyTriangle.of()
      .withTime(number(token, TRIANGLE_TIME))
      .withSlope(number(token, TRIANGLE_SLOPE))
      .withSafety(number(token, TRIANGLE_SAFETY))
      .build();
  }

  private static void withWalking(
    TokenBuilder builder,
    ClientRentalPreferences.VehicleWalking walking
  ) {
    builder
      .withString(WALKING_SPEED, Double.toString(walking.speed()))
      .withString(WALKING_RELUCTANCE, Double.toString(walking.reluctance()))
      .withDuration(MOUNT_DISMOUNT_TIME, walking.mountDismountTime())
      .withInt(MOUNT_DISMOUNT_COST, walking.mountDismountCost().toSeconds());
  }

  private static ClientRentalPreferences.VehicleWalking walking(Token token) {
    return new ClientRentalPreferences.VehicleWalking(
      number(token, WALKING_SPEED),
      number(token, WALKING_RELUCTANCE),
      token.getDuration(MOUNT_DISMOUNT_TIME).orElseThrow(),
      Cost.costOfSeconds(token.getInt(MOUNT_DISMOUNT_COST).orElseThrow())
    );
  }

  private static void withRental(
    TokenBuilder builder,
    ClientRentalPreferences.VehicleRental rental
  ) {
    builder
      .withString(ALLOWED_NETWORKS, encodeNetworkNames(rental.allowedNetworks()))
      .withString(BANNED_NETWORKS, encodeNetworkNames(rental.bannedNetworks()))
      .withBoolean(ALLOW_KEEPING, rental.allowArrivingInRentedVehicleAtDestination())
      .withInt(KEEPING_COST, rental.arrivingInRentalVehicleAtDestinationCost().toSeconds());
  }

  private static ClientRentalPreferences.VehicleRental rental(Token token) {
    return new ClientRentalPreferences.VehicleRental(
      decodeNetworkNames(token, ALLOWED_NETWORKS),
      decodeNetworkNames(token, BANNED_NETWORKS),
      token.getBoolean(ALLOW_KEEPING).orElseThrow(),
      Cost.costOfSeconds(token.getInt(KEEPING_COST).orElseThrow())
    );
  }

  /** Sorted, so the same networks always give the same id. */
  @Nullable
  private static String encodeNetworkNames(Set<String> networks) {
    if (networks.isEmpty()) {
      return null;
    }
    return networks
      .stream()
      .sorted()
      .map(network -> NETWORK_FORMATTER.encode(network) + NETWORK_TERMINATOR)
      .collect(Collectors.joining());
  }

  private static Set<String> decodeNetworkNames(Token token, String field) {
    var value = token.getString(field).orElse(null);
    if (value == null) {
      return Set.of();
    }
    if (value.charAt(value.length() - 1) != NETWORK_TERMINATOR) {
      throw new IllegalArgumentException("Network names must end with a terminator: " + value);
    }
    return Arrays.stream(
      value.substring(0, value.length() - 1).split(String.valueOf(NETWORK_TERMINATOR), -1)
    )
      .map(NETWORK_FORMATTER::decode)
      .collect(Collectors.toUnmodifiableSet());
  }

  private static double number(Token token, String field) {
    return finiteDouble(token.getString(field).orElseThrow());
  }
}
