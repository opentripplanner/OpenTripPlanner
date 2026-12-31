package org.opentripplanner.street.search.direct;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.Envelope;
import org.opentripplanner.astar.strategy.DurationSkipEdgeStrategy;
import org.opentripplanner.service.vehiclerental.GeofencingZoneService;
import org.opentripplanner.street.api.path.StreetPath;
import org.opentripplanner.street.api.path.VertexArrival;
import org.opentripplanner.street.api.request.RentalPeriod;
import org.opentripplanner.street.api.request.StreetSearchRequest;
import org.opentripplanner.street.api.search.DirectStreetSearch;
import org.opentripplanner.street.api.search.DirectStreetSearchRequest;
import org.opentripplanner.street.geometry.SphericalDistanceLibrary;
import org.opentripplanner.street.model.StreetMode;
import org.opentripplanner.street.model.vertex.Vertex;
import org.opentripplanner.street.search.ArriveByDestinationZones;
import org.opentripplanner.street.search.EuclideanRemainingWeightHeuristic;
import org.opentripplanner.street.search.StreetSearchBuilder;
import org.opentripplanner.street.search.strategy.DominanceFunctions;
import org.opentripplanner.street.service.StreetLimitationParametersService;

/// The default [DirectStreetSearch].
///
/// With via locations, there is one search for each part between two consecutive locations. A
/// departure search runs forward from the origin, and each part starts the minimum wait time of
/// the via location after the previous part ends. An arriveBy search runs backward from the
/// destination, and each part ends the minimum wait time of the via location before the next part
/// starts. The parts are joined into a single path.
///
/// The time spent traveling, without the waiting, is limited by the maximum duration of the
/// request. Each part may only use what is left of it after the parts searched before it. The same
/// goes for the timeout of the request, which limits the time spent searching all the parts.
///
/// The search holds no state, so one instance can be shared by all requests.
public class DefaultDirectStreetSearch implements DirectStreetSearch {

  private final StreetLimitationParametersService streetLimitationParametersService;
  private final GeofencingZoneService geofencingZoneService;
  private final Runnable preStartHook;

  /// @param preStartHook called before each search starts, like for checking that the request has
  ///                     not timed out
  public DefaultDirectStreetSearch(
    StreetLimitationParametersService streetLimitationParametersService,
    GeofencingZoneService geofencingZoneService,
    Runnable preStartHook
  ) {
    this.streetLimitationParametersService = Objects.requireNonNull(
      streetLimitationParametersService
    );
    this.geofencingZoneService = Objects.requireNonNull(geofencingZoneService);
    this.preStartHook = Objects.requireNonNull(preStartHook);
  }

  @Override
  public Optional<StreetPath> findPath(DirectStreetSearchRequest request) {
    if (minimumTravelSeconds(request) >= request.maxDuration().toSeconds()) {
      return Optional.empty();
    }
    var locations = locations(request);
    if (request.vias().isEmpty()) {
      return search(request.request(), request.from(), request.to(), request.maxDuration());
    }
    return findParts(request, locations).map(parts -> StreetPath.concat(toArrivals(parts)));
  }

  /// The mode used after the first via location. A vehicle which is rented, parked or driven by
  /// someone else is only used between the origin and the first via location, since it can't be
  /// kept while visiting a via location. The rest of the way is walked.
  ///
  /// TODO We might want to continue with the vehicle if there is no wait time at a via location.
  static StreetMode modeAfterFirstVia(StreetMode mode) {
    if (mode.includesParking() || mode.includesRenting() || mode.includesPickup()) {
      return StreetMode.WALK;
    }
    return mode;
  }

  /// The mode of the part from location `i` to location `i + 1`.
  static StreetMode partMode(StreetMode mode, int i) {
    return i == 0 ? mode : modeAfterFirstVia(mode);
  }

  /// The maximum speed of the mode in meters per second, assuming that it can't travel faster than
  /// the speed in the request, or the maximum car speed for modes which include driving.
  double maxSpeed(StreetSearchRequest request, StreetMode mode) {
    if (mode.includesDriving()) {
      return streetLimitationParametersService.maxCarSpeed();
    }
    if (mode.includesBiking()) {
      return request.bike().speed();
    }
    if (mode.includesScooter()) {
      return request.scooter().speed();
    }
    if (mode.includesWalking()) {
      // For wheelchair searches, the walk speed is the wheelchair speed
      return request.walk().speed();
    }
    throw new IllegalStateException("Could not set max speed for StreetMode " + mode);
  }

  /// The shortest time it could take to travel through all the locations, going in a straight line
  /// at the maximum speed of the mode of each part. Each part may start at any vertex of its first
  /// location and end at any vertex of its last location, so the closest ones are used.
  double minimumTravelSeconds(DirectStreetSearchRequest request) {
    var locations = locations(request);
    var mode = request.request().mode();
    double seconds = 0;
    for (int i = 0; i < locations.size() - 1; i++) {
      double distance = shortestDistance(locations.get(i), locations.get(i + 1));
      seconds += distance / maxSpeed(request.request(), partMode(mode, i));
    }
    return seconds;
  }

  /// The area close to any of the vertices, see [StreetSearchRequest#closenessEnvelope(Coordinate)].
  static Envelope closenessEnvelope(Set<Vertex> vertices) {
    var envelope = new Envelope();
    for (var vertex : vertices) {
      envelope.expandToInclude(StreetSearchRequest.closenessEnvelope(vertex.getCoordinate()));
    }
    return envelope;
  }

  /// The shortest straight-line distance between any of the vertices in `from` and any of the
  /// vertices in `to`.
  private static double shortestDistance(Set<Vertex> from, Set<Vertex> to) {
    double shortest = Double.POSITIVE_INFINITY;
    for (var a : from) {
      for (var b : to) {
        shortest = Math.min(
          shortest,
          SphericalDistanceLibrary.distance(a.getCoordinate(), b.getCoordinate())
        );
      }
    }
    return shortest;
  }

  /// The origin, the via locations and the destination in the order they are visited.
  private static List<Set<Vertex>> locations(DirectStreetSearchRequest request) {
    var locations = new ArrayList<Set<Vertex>>();
    locations.add(request.from());
    request.vias().forEach(via -> locations.add(via.vertices()));
    locations.add(request.to());
    return locations;
  }

  /// Search the parts between the locations, forward in time from the origin, or backward in time
  /// from the destination for arriveBy searches.
  ///
  /// @return the parts in chronological order, or empty if any part can't be found within the
  ///         duration or the timeout left
  private Optional<List<StreetPath>> findParts(
    DirectStreetSearchRequest request,
    List<Set<Vertex>> locations
  ) {
    var vias = request.vias();
    boolean arriveBy = request.request().arriveBy();
    int numberOfParts = locations.size() - 1;
    var parts = new StreetPath[numberOfParts];
    var time = request.request().startTime();
    var durationLeft = request.maxDuration();
    long deadline = System.nanoTime() + request.request().timeout().toNanos();

    for (int n = 0; n < numberOfParts; n++) {
      int i = arriveBy ? numberOfParts - 1 - n : n;
      var timeoutLeft = Duration.ofNanos(deadline - System.nanoTime());
      if (!durationLeft.isPositive() || !timeoutLeft.isPositive()) {
        return Optional.empty();
      }
      var partRequest = partRequest(request, i, locations, time, timeoutLeft);
      var path = search(partRequest, locations.get(i), locations.get(i + 1), durationLeft);
      if (path.isEmpty()) {
        return Optional.empty();
      }
      var part = path.get();
      parts[i] = part;
      // Waiting doesn't slow down the search or inconvenience the traveler like traveling does
      durationLeft = durationLeft.minus(part.duration());
      if (arriveBy && i > 0) {
        time = part.startTime().minus(vias.get(i - 1).minimumWaitTime());
      } else if (!arriveBy && i < vias.size()) {
        time = part.endTime().plus(vias.get(i).minimumWaitTime());
      }
    }
    return Optional.of(List.of(parts));
  }

  /// The street request for the part from location `i` to location `i + 1`.
  ///
  /// @param startTime the departure time of the part, or the arrival time for arriveBy searches
  /// @param timeout   the time left for searching
  private static StreetSearchRequest partRequest(
    DirectStreetSearchRequest request,
    int i,
    List<Set<Vertex>> locations,
    Instant startTime,
    Duration timeout
  ) {
    var original = request.request();
    boolean isFirst = i == 0;
    boolean isLast = i == locations.size() - 2;
    var builder = StreetSearchRequest.copyOf(original)
      .withStartTime(startTime)
      .withTimeout(timeout)
      .withMode(partMode(original.mode(), i))
      .withFromEnvelope(isFirst ? original.fromEnvelope() : closenessEnvelope(locations.get(i)))
      .withToEnvelope(isLast ? original.toEnvelope() : closenessEnvelope(locations.get(i + 1)));

    var rentalPeriod = original.rentalPeriod();
    if (isFirst && rentalPeriod != null) {
      // Only the first part can rent a vehicle. For arriveBy searches, it ends at the first via
      // location instead of the destination, so the rental period is moved to end there.
      builder.withRentalPeriod(shift(rentalPeriod, original.startTime(), startTime));
    }
    if (!isLast) {
      // A rented vehicle must be dropped off before visiting a via location
      builder
        .withBike(b -> b.withRental(r -> r.withAllowArrivingInRentedVehicleAtDestination(false)))
        .withCar(c -> c.withRental(r -> r.withAllowArrivingInRentedVehicleAtDestination(false)))
        .withScooter(s ->
          s.withRental(r -> r.withAllowArrivingInRentedVehicleAtDestination(false))
        );
    }
    return builder.build();
  }

  /// A single A* search, which stops at the first path reaching the destination.
  private Optional<StreetPath> search(
    StreetSearchRequest request,
    Set<Vertex> from,
    Set<Vertex> to,
    Duration maxDuration
  ) {
    var searchRequest = StreetSearchRequest.copyOf(request)
      .withArriveByDestinationZones(
        ArriveByDestinationZones.find(geofencingZoneService, request.arriveBy(), request.mode(), to)
      )
      .build();
    return StreetSearchBuilder.of()
      .withPreStartHook(preStartHook)
      .withHeuristic(new EuclideanRemainingWeightHeuristic(streetLimitationParametersService))
      .withSkipEdgeStrategy(new DurationSkipEdgeStrategy<>(maxDuration))
      // FORCING the dominance function to weight only
      .withDominanceFunction(new DominanceFunctions.MinimumWeight())
      .withRequest(searchRequest)
      .withFrom(from)
      .withTo(to)
      .getPathsToTarget()
      .stream()
      .findFirst();
  }

  /// Move the rental period by the time between the start of the original search and the part.
  private static RentalPeriod shift(RentalPeriod period, Instant originalTime, Instant newTime) {
    var shift = Duration.between(originalTime, newTime);
    return new RentalPeriod(period.start().plus(shift), period.end().plus(shift));
  }

  private static VertexArrival[] toArrivals(List<StreetPath> parts) {
    return parts
      .stream()
      .map(StreetPath::toVertexArrival)
      .toArray(VertexArrival[]::new);
  }
}
