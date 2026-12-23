package org.opentripplanner.street.path;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.LineString;
import org.opentripplanner.core.model.basic.Cost;
import org.opentripplanner.street.api.path.ElevationChange;
import org.opentripplanner.street.api.path.SerializableStreetPath;
import org.opentripplanner.street.api.path.StreetLeg;
import org.opentripplanner.street.api.path.StreetPath;
import org.opentripplanner.street.api.path.VertexArrival;
import org.opentripplanner.street.geometry.GeometryUtils;
import org.opentripplanner.street.model.vertex.Vertex;
import org.opentripplanner.street.service.streetdetails.StreetDetailsService;

/// A walk along the straight line between two coordinates, like to a stop found by a straight-line
/// search in a graph without streets.
///
/// It has a distance, duration, cost and geometry, but it does not follow the street network, so it
/// [is empty][#isEmpty()]: it has no edges, vertices or legs.
public final class StraightLineStreetPath implements StreetPath {

  private static final String NO_VERTICES_MESSAGE = "A straight-line path has no vertices.";

  private final Coordinate from;
  private final Coordinate to;
  private final double distance;
  private final Instant startTime;
  private final Duration duration;
  private final Cost generalizedCost;

  private StraightLineStreetPath(
    Coordinate from,
    Coordinate to,
    double distance,
    Instant startTime,
    Duration duration,
    Cost generalizedCost
  ) {
    this.from = Objects.requireNonNull(from);
    this.to = Objects.requireNonNull(to);
    this.distance = distance;
    this.startTime = Objects.requireNonNull(startTime);
    this.duration = duration;
    this.generalizedCost = generalizedCost;
  }

  /// A path which starts at the given time.
  ///
  /// @param distance the length of the line in meters
  /// @param speed    in meters per second
  public static StraightLineStreetPath departAt(
    Instant startTime,
    Coordinate from,
    Coordinate to,
    double distance,
    double speed,
    double reluctance
  ) {
    return new StraightLineStreetPath(
      from,
      to,
      distance,
      startTime,
      duration(distance, speed),
      cost(distance, speed, reluctance)
    );
  }

  /// Like [#departAt], but the path ends at the given time.
  public static StraightLineStreetPath arriveBy(
    Instant endTime,
    Coordinate from,
    Coordinate to,
    double distance,
    double speed,
    double reluctance
  ) {
    var duration = duration(distance, speed);
    return new StraightLineStreetPath(
      from,
      to,
      distance,
      endTime.minus(duration),
      duration,
      cost(distance, speed, reluctance)
    );
  }

  @Override
  public VertexArrival toVertexArrival() {
    return new StreetPathVertexArrival(this);
  }

  @Override
  public Cost generalizedCost() {
    return generalizedCost;
  }

  @Override
  public Duration duration() {
    return duration;
  }

  @Override
  public Instant startTime() {
    return startTime;
  }

  @Override
  public Instant endTime() {
    return startTime.plus(duration);
  }

  @Override
  public double traversalDistance() {
    return distance;
  }

  @Override
  public boolean containsModeCar() {
    return false;
  }

  @Override
  public boolean containsOnlyWalkMode() {
    return true;
  }

  /// Only the distance is stored, see [SerializableStreetPath#straightLine(double)].
  @Override
  public SerializableStreetPath toSerializable() {
    return SerializableStreetPath.straightLine(distance);
  }

  @Override
  public ElevationChange elevationChange() {
    return new ElevationChange(0, 0);
  }

  @Override
  public boolean arrivesWithRentedVehicleFromStation() {
    return false;
  }

  /// Always empty, because a leg starts and ends at a vertex.
  @Override
  public List<StreetLeg> computeLegs(
    double ellipsoidToGeoidDifference,
    StreetDetailsService streetDetailsService
  ) {
    return List.of();
  }

  @Override
  public Vertex fromVertex() {
    throw new UnsupportedOperationException(NO_VERTICES_MESSAGE);
  }

  @Override
  public Vertex toVertex() {
    throw new UnsupportedOperationException(NO_VERTICES_MESSAGE);
  }

  @Override
  public boolean isEmpty() {
    return true;
  }

  /// The line between the two coordinates.
  @Override
  public LineString geometry() {
    return GeometryUtils.makeLineString(from, to);
  }

  @Override
  public boolean equals(Object o) {
    return (
      o instanceof StraightLineStreetPath other &&
      Double.compare(distance, other.distance) == 0 &&
      from.equals(other.from) &&
      to.equals(other.to) &&
      startTime.equals(other.startTime) &&
      duration.equals(other.duration) &&
      generalizedCost.equals(other.generalizedCost)
    );
  }

  @Override
  public int hashCode() {
    return Objects.hash(from, to, distance, startTime, duration, generalizedCost);
  }

  @Override
  public String toString() {
    return "StraightLineStreetPath{" + distance + "m, " + duration + "}";
  }

  private static Duration duration(double distance, double speed) {
    return Duration.ofSeconds((long) Math.ceil(distance / speed));
  }

  private static Cost cost(double distance, double speed, double reluctance) {
    return Cost.costOfSeconds((distance / speed) * reluctance);
  }
}
