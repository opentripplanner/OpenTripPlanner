package org.opentripplanner.place.nearbystopfinder;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Function;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.Envelope;
import org.opentripplanner.place.NearbyStopFinder;
import org.opentripplanner.place.api.NearbyStop;
import org.opentripplanner.routing.api.request.RouteRequest;
import org.opentripplanner.routing.api.request.preference.WalkPreferences;
import org.opentripplanner.street.geometry.SphericalDistanceLibrary;
import org.opentripplanner.street.model.StreetMode;
import org.opentripplanner.street.model.vertex.Vertex;
import org.opentripplanner.street.path.StraightLineStreetPath;
import org.opentripplanner.transit.model.site.RegularStop;

public class StraightLineNearbyStopFinder implements NearbyStopFinder {

  /**
   * The finder always walks with the default preferences, both for the search limit and the paths.
   */
  // TODO Why do we use the default preferences here, and not the ones of the request?
  private static final WalkPreferences WALK = WalkPreferences.DEFAULT;

  private final Function<Envelope, Collection<RegularStop>> queryNearbyStops;

  public StraightLineNearbyStopFinder(
    Function<Envelope, Collection<RegularStop>> queryNearbyStops
  ) {
    this.queryNearbyStops = queryNearbyStops;
  }

  /**
   * Return all stops within a certain radius of the given vertex, using straight-line distance
   * independent of streets. If the origin vertex is a StopVertex, the result will include it.
   */
  @Override
  public List<NearbyStop> findNearbyStops(Coordinate coordinate, double radiusMeters) {
    return findNearbyStops(coordinate, radiusMeters, RouteRequest.normalizeNow(), false);
  }

  /**
   * @param time             The start time of the paths, or the end time if
   *                         {@code reverseDirection} is true.
   * @param reverseDirection If true the paths start at the stops and end at the coordinate.
   */
  private List<NearbyStop> findNearbyStops(
    Coordinate coordinate,
    double radiusMeters,
    Instant time,
    boolean reverseDirection
  ) {
    List<NearbyStop> stopsFound = new ArrayList<>();
    Envelope envelope = new Envelope(coordinate);
    envelope.expandBy(
      SphericalDistanceLibrary.metersToLonDegrees(radiusMeters, coordinate.y),
      SphericalDistanceLibrary.metersToDegrees(radiusMeters)
    );
    for (RegularStop it : queryNearbyStops.apply(envelope)) {
      var stopCoordinate = it.getCoordinate().asJtsCoordinate();
      double distance = Math.round(SphericalDistanceLibrary.distance(coordinate, stopCoordinate));
      if (distance < radiusMeters) {
        var path = reverseDirection
          ? StraightLineStreetPath.arriveBy(
              time,
              stopCoordinate,
              coordinate,
              distance,
              WALK.speed(),
              WALK.reluctance()
            )
          : StraightLineStreetPath.departAt(
              time,
              coordinate,
              stopCoordinate,
              distance,
              WALK.speed(),
              WALK.reluctance()
            );
        stopsFound.add(new NearbyStop(it.getId(), distance, path.toVertexArrival()));
      }
    }

    stopsFound.sort(NearbyStop::compareTo);

    return stopsFound;
  }

  /**
   * Find nearby stops using straight line distance.
   */
  @Override
  public List<NearbyStop> findNearbyStops(
    Vertex vertex,
    RouteRequest routingRequest,
    StreetMode streetMode,
    boolean reverseDirection,
    Duration durationLimit,
    int maxStopCount
  ) {
    var time =
      routingRequest.dateTime() == null ? RouteRequest.normalizeNow() : routingRequest.dateTime();
    return findNearbyStopsViaDirectTransfers(
      vertex,
      time,
      reverseDirection,
      durationLimit,
      maxStopCount
    );
  }

  private List<NearbyStop> findNearbyStopsViaDirectTransfers(
    Vertex vertex,
    Instant time,
    boolean reverseDirection,
    Duration durationLimit,
    int maxStopCount
  ) {
    double limitMeters = durationLimit.toSeconds() * WALK.speed();
    Coordinate c0 = vertex.getCoordinate();
    List<NearbyStop> stopsFound = findNearbyStops(c0, limitMeters, time, reverseDirection);

    if (maxStopCount > 0 && stopsFound.size() > maxStopCount) {
      return List.copyOf(stopsFound.subList(0, maxStopCount));
    }

    return stopsFound;
  }
}
