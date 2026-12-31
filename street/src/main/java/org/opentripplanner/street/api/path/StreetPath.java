package org.opentripplanner.street.api.path;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.locationtech.jts.geom.LineString;
import org.opentripplanner.core.model.basic.Cost;
import org.opentripplanner.street.model.vertex.Vertex;
import org.opentripplanner.street.path.CompositeStreetPath;
import org.opentripplanner.street.service.streetdetails.StreetDetailsService;

/// A chronological path within the street network.
///
/// The states of the search are deliberately not exposed. To get the details of the path, split
/// it into [StreetLeg]s using [#computeLegs(double, StreetDetailsService)].
///
/// Use [#toVertexArrival()] where a path is needed as an arrival, like for a flex access
/// or egress.
public interface StreetPath {
  /// Combine arrivals which follow each other in time into a single path, for example a walk, a
  /// ride on a flexible trip and another walk. Each part must start where the previous one ends,
  /// and at the same time or later. A gap between the parts is spent waiting at that place, like
  /// at a via location.
  static StreetPath concat(VertexArrival... parts) {
    return new CompositeStreetPath(List.of(parts));
  }

  /// An arrival at the end of this path, like for a flex access or egress. Its
  /// [VertexArrival#toPath()] returns this path.
  VertexArrival toVertexArrival();

  /// The generalized cost (weight) of traversing the path.
  Cost generalizedCost();

  /// The time between the start and the end of the path, rounded up to whole seconds. For a path
  /// made of parts, see [#concat(VertexArrival...)], this includes any waiting between the parts.
  Duration duration();

  /// The time the path starts, in whole seconds.
  Instant startTime();

  /// The time the path ends, in whole seconds.
  Instant endTime();

  /// The distance traversed along the path in meters.
  double traversalDistance();

  /// True if any part of the path is traversed by car.
  boolean containsModeCar();

  /// True if all edges are traversed on foot.
  boolean containsOnlyWalkMode();

  /// The total elevation gained and lost along the path.
  ElevationChange elevationChange();

  /// Whether the path ends while still renting a vehicle picked up at a rental station.
  boolean arrivesWithRentedVehicleFromStation();

  /// Split this path into legs. Each change of street mode, like picking up a rental vehicle or
  /// parking a car, starts a new leg. Walking a bike does not.
  ///
  /// The expensive parts of each leg, like the turn-by-turn directions, are computed lazily when
  /// accessed.
  ///
  /// @param ellipsoidToGeoidDifference The difference between the ellipsoid and the geoid
  ///                                   elevation of the graph, applied to the elevations of the
  ///                                   legs if requested.
  /// @param streetDetailsService       Used to look up the levels of elevators, escalators and
  ///                                   stairs in the turn-by-turn directions.
  List<StreetLeg> computeLegs(
    double ellipsoidToGeoidDifference,
    StreetDetailsService streetDetailsService
  );

  /// The vertex where the path starts, in chronological order.
  Vertex fromVertex();

  /// The vertex where the path ends, in chronological order.
  Vertex toVertex();

  /// True if the path has no edges, so it starts and ends at the same vertex.
  boolean isEmpty();

  /// The geometry of the path.
  LineString geometry();
}
