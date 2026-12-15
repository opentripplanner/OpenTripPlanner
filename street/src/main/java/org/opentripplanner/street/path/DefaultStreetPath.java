package org.opentripplanner.street.path;

import static org.opentripplanner.street.path.ElevationProfileEncoder.encodeElevationProfileWithNaN;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import org.locationtech.jts.geom.LineString;
import org.locationtech.jts.geom.impl.PackedCoordinateSequence;
import org.opentripplanner.core.model.basic.Cost;
import org.opentripplanner.street.api.path.ElevationChange;
import org.opentripplanner.street.api.path.SerializableStreetPath;
import org.opentripplanner.street.api.path.StreetLeg;
import org.opentripplanner.street.api.path.StreetPath;
import org.opentripplanner.street.api.path.VertexArrival;
import org.opentripplanner.street.geometry.GeometryUtils;
import org.opentripplanner.street.model.edge.Edge;
import org.opentripplanner.street.model.edge.StreetEdge;
import org.opentripplanner.street.model.elevation.ElevationProfile;
import org.opentripplanner.street.model.vertex.Vertex;
import org.opentripplanner.street.search.state.State;
import org.opentripplanner.street.service.streetdetails.StreetDetailsService;

/// A [StreetPath] backed by the states of a street search, in chronological order.
///
/// The path is always chronological: the states of an arriveBy search are reversed before the path
/// is created, see [DefaultVertexArrival#toPath()].
///
/// The path holds the states of the search and is not serializable. Use [#toSerializable()] to
/// store it, for example as part of a transfer.
public final class DefaultStreetPath implements StreetPath {

  /// The states in chronological order.
  private final List<State> states;

  /// The edges in chronological order.
  private final List<Edge> edges;

  /// Create a path from chronologically ordered states and edges, which run forward in time.
  public DefaultStreetPath(List<State> states, List<Edge> edges) {
    validate(states, edges);
    this.states = states;
    this.edges = edges;
  }

  private static void validate(List<State> states, List<Edge> edges) {
    if (states.isEmpty()) {
      throw new IllegalArgumentException("A path needs at least one state");
    }
    if (edges.size() != states.size() - 1) {
      throw new IllegalArgumentException("A path needs an edge between each state");
    }
  }

  /// The generalized cost, capped so that it fits into a [Cost], see [WeightMapper#MAX_WEIGHT].
  @Override
  public Cost generalizedCost() {
    return WeightMapper.toCost(weight());
  }

  /// The duration is computed from the millisecond precision times of the first and last state
  /// and rounded up, the same way as [State#getElapsedTimeSeconds()].
  @Override
  public Duration duration() {
    long millis = Math.abs(
      states.getLast().getTimeMilliseconds() - states.getFirst().getTimeMilliseconds()
    );
    return Duration.ofSeconds((millis + 999L) / 1000L);
  }

  /// The start of the path in whole seconds, see [State#getTime()].
  @Override
  public Instant startTime() {
    return states.getFirst().getTime();
  }

  /// The end of the path in whole seconds, see [State#getTime()].
  @Override
  public Instant endTime() {
    return states.getLast().getTime();
  }

  @Override
  public double traversalDistance() {
    return (
      states.getLast().getTraversalDistanceMeters() - states.getFirst().getTraversalDistanceMeters()
    );
  }

  @Override
  public ElevationChange elevationChange() {
    return calculateElevations();
  }

  @Override
  public boolean arrivesWithRentedVehicleFromStation() {
    return lastState().isRentingVehicleFromStation();
  }

  @Override
  public List<StreetLeg> computeLegs(
    double ellipsoidToGeoidDifference,
    StreetDetailsService streetDetailsService
  ) {
    return new StreetPathToLegsMapper(ellipsoidToGeoidDifference, streetDetailsService).map(this);
  }

  @Override
  public VertexArrival toVertexArrival() {
    return new StreetPathVertexArrival(this);
  }

  @Override
  public SerializableStreetPath toSerializable() {
    return new DefaultSerializableStreetPath(edges);
  }

  @Override
  public Vertex fromVertex() {
    return states.getFirst().getVertex();
  }

  @Override
  public Vertex toVertex() {
    return states.getLast().getVertex();
  }

  @Override
  public boolean isEmpty() {
    return edges.isEmpty();
  }

  @Override
  public LineString geometry() {
    var geometries = edges
      .stream()
      .filter(Edge::includeGeometryInPath)
      .map(Edge::getGeometry)
      .filter(Objects::nonNull);

    return GeometryUtils.concatenateLineStrings(geometries::iterator);
  }

  @Override
  public boolean containsOnlyWalkMode() {
    return lastState().containsOnlyWalkMode();
  }

  @Override
  public boolean containsModeCar() {
    return lastState().containsModeCar();
  }

  /// Two paths are equal if they traverse the same edges.
  @Override
  public boolean equals(Object o) {
    return o instanceof DefaultStreetPath other && edges.equals(other.edges);
  }

  @Override
  public int hashCode() {
    return edges.hashCode();
  }

  @Override
  public String toString() {
    return "DefaultStreetPath{" + fromVertex() + " -> " + toVertex() + ", " + duration() + "}";
  }

  double weight() {
    return states.getLast().weight - states.getFirst().weight;
  }

  double distanceMeters() {
    return edges.stream().mapToDouble(Edge::getDistanceMeters).sum();
  }

  /// Get all the states of this path in chronological order
  @Deprecated
  public List<State> states() {
    return states;
  }

  /// Get all the edges of this path in chronological order
  List<Edge> edges() {
    return edges;
  }

  /// Get the last state in the path
  @Deprecated
  State lastState() {
    return states().getLast();
  }

  ElevationProfile elevation(boolean geoidElevation, double ellipsoidToGeoidDifference) {
    var builder = ElevationProfile.of();

    double heightOffset = geoidElevation ? ellipsoidToGeoidDifference : 0;

    double distanceOffset = 0;
    for (final Edge edge : edges) {
      if (edge.getDistanceMeters() > 0) {
        builder.add(encodeElevationProfileWithNaN(edge, distanceOffset, heightOffset));
        distanceOffset += edge.getDistanceMeters();
      }
    }

    var p = builder.build();

    return p.isAllYUnknown() ? null : p;
  }

  /// Calculate the elevationGained and elevationLost
  ElevationChange calculateElevations() {
    double elevationGained_m = 0.0;
    double elevationLost_m = 0.0;
    for (Edge edge : edges) {
      if (!(edge instanceof StreetEdge edgeWithElevation)) {
        continue;
      }
      PackedCoordinateSequence coordinates = edgeWithElevation.getElevationProfile();

      if (coordinates == null) {
        continue;
      }
      // TODO Check the test below, AFAIU current elevation profile has 3 dimensions.
      if (coordinates.getDimension() != 2) {
        continue;
      }

      for (int i = 0; i < coordinates.size() - 1; i++) {
        double change_m = coordinates.getOrdinate(i + 1, 1) - coordinates.getOrdinate(i, 1);
        if (change_m > 0.0) {
          elevationGained_m += change_m;
        } else {
          elevationLost_m -= change_m;
        }
      }
    }
    return new ElevationChange(elevationGained_m, elevationLost_m);
  }

  /// Get a specific section of this path as a new path.
  ///
  /// @param startIdx the first state index (inclusive)
  /// @param endIdx the end state index (exclusive)
  DefaultStreetPath subPath(int startIdx, int endIdx) {
    var subStates = states().subList(startIdx, endIdx);
    var subEdges = edges.subList(startIdx, endIdx - 1);
    return new DefaultStreetPath(subStates, subEdges);
  }
}
