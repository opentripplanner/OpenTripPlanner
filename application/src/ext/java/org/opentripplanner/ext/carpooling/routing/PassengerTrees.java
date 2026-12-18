package org.opentripplanner.ext.carpooling.routing;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.opentripplanner.ext.carpooling.corridor.DetourBound;
import org.opentripplanner.ext.carpooling.corridor.RoutableCarpoolTrip;
import org.opentripplanner.ext.carpooling.street.CarpoolTreeStreetRouter;
import org.opentripplanner.ext.carpooling.street.CarpoolTreeStreetRouter.Direction;
import org.opentripplanner.routing.algorithm.raptoradapter.router.street.AccessEgressType;
import org.opentripplanner.street.model.vertex.Vertex;

/**
 * The car search trees around the passenger: from and to the pickup and the dropoff, or the point
 * of an access/egress passenger.
 * <p>
 * A tree only searches as far as some trip could still make the detour via the point within its
 * deviation budget, see {@link DetourBound}. The tree for the passenger's own ride searches
 * further, because that ride can pass other stops.
 */
public final class PassengerTrees {

  private final List<RoutableCarpoolTrip> trips;
  private final Duration maxTree;

  PassengerTrees(List<RoutableCarpoolTrip> trips, Duration maxTree) {
    this.trips = trips;
    this.maxTree = maxTree;
  }

  /**
   * A router with trees outward from and inward to both the pickup and the dropoff. The pickup's
   * outward tree also has to reach the dropoff, for the passenger's ride.
   */
  public static CarpoolTreeStreetRouter directRouter(
    Vertex pickup,
    Vertex dropoff,
    List<RoutableCarpoolTrip> trips,
    Duration maxTree
  ) {
    var trees = new PassengerTrees(trips, maxTree);
    var router = new CarpoolTreeStreetRouter();

    var pickupOutwardTargets = trees.waypointReach(pickup, Direction.FROM, true);
    pickupOutwardTargets.put(dropoff, maxTree);
    router.addVertex(pickup, Direction.FROM, maxTree, pickupOutwardTargets);

    trees.addTree(router, pickup, Direction.TO, true);
    trees.addTree(router, dropoff, Direction.FROM, false);
    trees.addTree(router, dropoff, Direction.TO, false);
    return router;
  }

  /**
   * A router with trees outward from and inward to the passenger of an access/egress request. An
   * access passenger is picked up: the driver comes in to the passenger, who then rides out. An
   * egress passenger is dropped off: the passenger rides in, and the driver goes on out. Only the
   * tree on the driver's side stops once it has reached the trips' waypoints.
   *
   * @param maxRide the longest ride the request allows
   */
  public static CarpoolTreeStreetRouter accessEgressRouter(
    Vertex passenger,
    List<RoutableCarpoolTrip> trips,
    AccessEgressType accessOrEgress,
    Duration maxTree,
    Duration maxRide
  ) {
    boolean access = accessOrEgress.isAccess();
    var trees = new PassengerTrees(trips, maxTree);
    var router = new CarpoolTreeStreetRouter();

    var driverSide = access ? Direction.TO : Direction.FROM;
    trees.addTree(router, passenger, driverSide, access);

    var rideSide = access ? Direction.FROM : Direction.TO;
    router.addVertex(passenger, rideSide, min(maxRide, maxTree));
    return router;
  }

  private void addTree(
    CarpoolTreeStreetRouter router,
    Vertex point,
    Direction direction,
    boolean pickup
  ) {
    var limit = limit(point, direction);
    router.addVertex(point, direction, limit, waypointReach(point, direction, pickup));
  }

  /**
   * How far the point's tree has to reach: the most any leg of the trips allows, never negative and
   * at most the longest tree. Package-private for testing.
   */
  Duration limit(Vertex point, Direction direction) {
    var limit = Duration.ZERO;
    for (var trip : trips) {
      for (int leg = 0; leg < trip.corridor().legCount(); leg++) {
        limit = max(limit, legReach(trip, leg, point, direction));
      }
    }
    return min(limit, maxTree);
  }

  /**
   * How far the point's tree has to reach for each waypoint on the far side of the point, the leg's
   * end outward and its start inward: the reach of that leg. A pickup never needs the trip's last
   * stop, nor a dropoff its first: the passenger rides from the pickup to the dropoff.
   * Package-private for testing.
   *
   * @param pickup whether the point is a pickup, else a dropoff
   */
  Map<Vertex, Duration> waypointReach(Vertex point, Direction direction, boolean pickup) {
    var reach = new HashMap<Vertex, Duration>();
    for (var trip : trips) {
      var stops = trip.waypoints();
      int stopNeverNeeded = pickup ? stops.size() - 1 : 0;
      for (int leg = 0; leg < trip.corridor().legCount(); leg++) {
        int farStop = direction == Direction.FROM ? leg + 1 : leg;
        var legReach = legReach(trip, leg, point, direction);
        if (farStop != stopNeverNeeded && !legReach.isNegative()) {
          reach.merge(stops.get(farStop), legReach, PassengerTrees::max);
        }
      }
    }
    return reach;
  }

  /** The most the leg may take from the point on (outward) or up to it (inward). */
  private Duration legReach(RoutableCarpoolTrip trip, int leg, Vertex point, Direction direction) {
    var bound = trip.corridor().legBound(leg);
    return direction == Direction.FROM ? bound.limitFrom(point) : bound.limitTo(point);
  }

  private static Duration min(Duration a, Duration b) {
    return a.compareTo(b) <= 0 ? a : b;
  }

  private static Duration max(Duration a, Duration b) {
    return a.compareTo(b) >= 0 ? a : b;
  }
}
