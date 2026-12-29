package org.opentripplanner.street.api.request;

import static java.util.Objects.requireNonNull;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.Envelope;
import org.opentripplanner.astar.spi.AStarRequest;
import org.opentripplanner.service.vehiclerental.model.GeofencingZone;
import org.opentripplanner.street.geometry.SphericalDistanceLibrary;
import org.opentripplanner.street.model.StreetMode;
import org.opentripplanner.street.model.edge.ExtensionRequestContext;
import org.opentripplanner.street.model.vertex.Vertex;
import org.opentripplanner.street.search.TraverseMode;
import org.opentripplanner.street.search.intersection_model.IntersectionTraversalCalculator;
import org.opentripplanner.street.search.state.State;
import org.opentripplanner.street.search.strategy.DominanceFunctions;
import org.opentripplanner.utils.time.TimeUtils;

/**
 * This class contains all information for an A* search
 */
public class StreetSearchRequest implements AStarRequest {

  public static final StreetSearchRequest DEFAULT = new StreetSearchRequest();

  /// How close you have to be to the start or end to be considered "close".
  private static final int MAX_CLOSENESS_METERS = 500;

  // the time at which the search started
  private final Instant startTime;
  private final StreetMode mode;
  private final boolean arriveBy;
  private final boolean wheelchair;

  private final Envelope fromEnvelope;
  private final Envelope toEnvelope;

  private final boolean geoidElevation;

  private final double turnReluctance;
  private final WalkRequest walk;
  private final BikeRequest bike;
  private final ScooterRequest scooter;
  private final CarRequest car;
  private final WheelchairRequest wheelchairRequest;
  private final ElevatorRequest elevator;
  private final IntersectionTraversalCalculator intersectionTraversalCalculator;
  private final List<ExtensionRequestContext> extensionRequestContexts;
  private final Duration timeout;

  /**
   * Geofencing zones containing the destination, precomputed for arriveBy searches. Used to
   * initialize zone state on initial renting states so restrictions are enforced during the
   * backward ride.
   */
  private final Set<GeofencingZone> arriveByDestinationZones;

  @Nullable
  private final RentalPeriod rentalPeriod;

  /**
   * Constructor only used for creating a default instance.
   */
  private StreetSearchRequest() {
    this.startTime = Instant.now().truncatedTo(ChronoUnit.SECONDS);
    this.mode = StreetMode.WALK;
    this.arriveBy = false;
    this.wheelchair = false;
    this.fromEnvelope = null;
    this.toEnvelope = null;
    this.geoidElevation = false;
    this.turnReluctance = 1.0;
    this.walk = WalkRequest.DEFAULT;
    this.bike = BikeRequest.DEFAULT;
    this.scooter = ScooterRequest.DEFAULT;
    this.car = CarRequest.DEFAULT;
    this.wheelchairRequest = WheelchairRequest.DEFAULT;
    this.elevator = ElevatorRequest.DEFAULT;
    this.rentalPeriod = null;
    this.intersectionTraversalCalculator = IntersectionTraversalCalculator.DEFAULT;
    this.extensionRequestContexts = List.of();
    this.timeout = Duration.ofSeconds(5);
    this.arriveByDestinationZones = Set.of();
  }

  StreetSearchRequest(StreetSearchRequestBuilder builder) {
    this.startTime = TimeUtils.truncateToSeconds(builder.startTimeOrNow());
    this.mode = builder.mode;
    this.arriveBy = builder.arriveBy;
    this.wheelchair = builder.wheelchairEnabled;
    this.fromEnvelope = builder.fromEnvelope;
    this.toEnvelope = builder.toEnvelope;
    this.geoidElevation = builder.geoidElevation;
    this.turnReluctance = builder.turnReluctance;
    this.walk = requireNonNull(builder.walk);
    this.bike = requireNonNull(builder.bike);
    this.scooter = requireNonNull(builder.scooter);
    this.car = requireNonNull(builder.car);
    this.wheelchairRequest = requireNonNull(builder.wheelchair);
    this.elevator = requireNonNull(builder.elevator);
    this.rentalPeriod = builder.rentalPeriod;
    this.intersectionTraversalCalculator = requireNonNull(builder.intersectionTraversalCalculator);
    this.extensionRequestContexts = List.copyOf(requireNonNull(builder.extensionRequestContexts));
    this.timeout = requireNonNull(builder.timeout);
    if (!arriveBy && !builder.arriveByDestinationZones.isEmpty()) {
      throw new IllegalArgumentException(
        "Unexpected non-empty arriveByDestinationZones when arriveBy is false"
      );
    }
    this.arriveByDestinationZones = Set.copyOf(builder.arriveByDestinationZones);
  }

  public static StreetSearchRequestBuilder of() {
    return new StreetSearchRequestBuilder(DEFAULT).withStartTime(Instant.now());
  }

  public static StreetSearchRequestBuilder copyOf(StreetSearchRequest original) {
    return new StreetSearchRequestBuilder(original);
  }

  /// The area around a coordinate in which vertices are considered close to it. Use it for the
  /// start and end of a search, see [#isCloseToStartOrEnd(Vertex)].
  public static Envelope closenessEnvelope(Coordinate coordinate) {
    double lat = SphericalDistanceLibrary.metersToDegrees(MAX_CLOSENESS_METERS);
    double lon = SphericalDistanceLibrary.metersToLonDegrees(MAX_CLOSENESS_METERS, coordinate.y);
    var envelope = new Envelope(coordinate);
    envelope.expandBy(lon, lat);
    return envelope;
  }

  public Instant startTime() {
    return startTime;
  }

  public boolean allowsArrivingInRentalAtDestination() {
    return Optional.ofNullable(rental(mode()))
      .map(RentalRequest::allowArrivingInRentedVehicleAtDestination)
      .orElse(false);
  }

  public WheelchairRequest wheelchair() {
    return wheelchairRequest;
  }

  public boolean geoidElevation() {
    return geoidElevation;
  }

  /**
   * The requested mode for the search. This contains information about all allowed transitions
   * between the different traverse modes, such as renting or parking a vehicle. Contrary to
   * currentMode, which can change when traversing edges, this is constant for a single search.
   */
  public StreetMode mode() {
    return mode;
  }

  /**
   * This is used to determine whether vertices are close to the beginning or end of the search.
   *
   * @see StreetSearchRequest#isCloseToStartOrEnd
   */
  public Envelope fromEnvelope() {
    return fromEnvelope;
  }

  /**
   * This is used to determine whether vertices are close to the beginning or end of the search.
   *
   * @see StreetSearchRequest#isCloseToStartOrEnd
   */
  public Envelope toEnvelope() {
    return toEnvelope;
  }

  public boolean arriveBy() {
    return arriveBy;
  }

  public boolean wheelchairEnabled() {
    return wheelchair;
  }

  /**
   * An assumed rental period of a car rental trip, to make sure the vehicle is available during
   * this period. The rentalPeriod only apply to free-floating vehicles in a direct search. Access
   * and egress is not supported.
   */
  @Nullable
  public RentalPeriod rentalPeriod() {
    return rentalPeriod;
  }

  public IntersectionTraversalCalculator intersectionTraversalCalculator() {
    return intersectionTraversalCalculator;
  }

  public List<ExtensionRequestContext> listExtensionRequestContexts() {
    return extensionRequestContexts;
  }

  public StreetSearchRequestBuilder copyOfReversed(Instant time) {
    return copyOf(this)
      .withStartTime(time)
      .withArriveBy(!arriveBy)
      .withArriveByDestinationZones(Set.of());
  }

  /**
   * Returns if the vertex is considered "close" to the start or end point of the request. This is
   * useful if you want to allow loops in car routes under certain conditions.
   * <p>
   * Note: If you are doing Raptor access/egress searches this method does not take the possible
   * intermediate points (stations) into account. This means that stations might be skipped because
   * a car route to it cannot be found and a suboptimal route to another station is returned
   * instead.
   * <p>
   * If you encounter a case of this, you can adjust this code to take this into account.
   *
   * @see DominanceFunctions#betterOrEqualAndComparable(State, State)
   */
  public boolean isCloseToStartOrEnd(Vertex vertex) {
    return (
      (fromEnvelope != null && fromEnvelope.intersects(vertex.getCoordinate())) ||
      (toEnvelope != null && toEnvelope.intersects(vertex.getCoordinate()))
    );
  }

  public WalkRequest walk() {
    return walk;
  }

  public BikeRequest bike() {
    return bike;
  }

  public CarRequest car() {
    return car;
  }

  public ScooterRequest scooter() {
    return scooter;
  }

  public double turnReluctance() {
    return turnReluctance;
  }

  public Duration timeout() {
    return timeout;
  }

  public Set<GeofencingZone> arriveByDestinationZones() {
    return arriveByDestinationZones;
  }

  public RentalRequest rental(TraverseMode traverseMode) {
    return switch (traverseMode) {
      case BICYCLE -> bike.rental();
      case SCOOTER -> scooter.rental();
      case CAR -> car.rental();
      case WALK, FLEX -> throw new IllegalArgumentException();
    };
  }

  public RentalRequest rental(StreetMode mode) {
    return switch (mode) {
      case BIKE_RENTAL -> bike.rental();
      case SCOOTER_RENTAL -> scooter.rental();
      case CAR_RENTAL -> car.rental();
      case
        NOT_SET,
        WALK,
        BIKE,
        BIKE_TO_PARK,
        CAR,
        CAR_TO_PARK,
        CAR_PICKUP,
        TAXI,
        CAR_HAILING,
        CARPOOL,
        FLEXIBLE -> null;
    };
  }

  public ElevatorRequest elevator() {
    return elevator;
  }

  /**
   * Get parking preferences for the traverse mode. Note, only car and bike are supported.
   */
  public ParkingRequest parking(TraverseMode mode) {
    return mode == TraverseMode.CAR ? car.parking() : bike.parking();
  }

  public double electricAssistSlopeSensitivity(TraverseMode mode) {
    return mode == TraverseMode.BICYCLE
      ? bike().rental().electricAssistSlopeSensitivity()
      : scooter().rental().electricAssistSlopeSensitivity();
  }
}
