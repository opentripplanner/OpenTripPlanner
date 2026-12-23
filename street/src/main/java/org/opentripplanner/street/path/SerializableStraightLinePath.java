package org.opentripplanner.street.path;

import java.util.Optional;
import java.util.Set;
import org.locationtech.jts.geom.LineString;
import org.opentripplanner.street.api.path.SerializableStreetPath;
import org.opentripplanner.street.api.path.StreetPath;
import org.opentripplanner.street.api.request.StreetSearchRequest;
import org.opentripplanner.street.geometry.GeometryUtils;
import org.opentripplanner.street.model.vertex.Vertex;

/// A [SerializableStreetPath] with no edges, only the length of a straight line, see
/// [SerializableStreetPath#straightLine(double)].
public final class SerializableStraightLinePath implements SerializableStreetPath {

  private static final String NO_EDGES_MESSAGE = "A straight-line path has no edges.";

  private final double distance;

  public SerializableStraightLinePath(double distance) {
    this.distance = distance;
  }

  /// A straight line has no edges to traverse, so this is always [StreetPath#EMPTY].
  @Override
  public Optional<StreetPath> reTraverse(StreetSearchRequest request) {
    return Optional.of(StreetPath.EMPTY);
  }

  @Override
  public Vertex fromVertex() {
    throw new UnsupportedOperationException(NO_EDGES_MESSAGE);
  }

  @Override
  public Vertex toVertex() {
    throw new UnsupportedOperationException(NO_EDGES_MESSAGE);
  }

  @Override
  public boolean isEmpty() {
    return true;
  }

  @Override
  public double distance() {
    return distance;
  }

  @Override
  public LineString geometry() {
    return GeometryUtils.getGeometryFactory().createLineString();
  }

  @Override
  public Set<String> closableFacilities() {
    return Set.of();
  }

  @Override
  public boolean equals(Object o) {
    return (
      o instanceof SerializableStraightLinePath other &&
      Double.compare(distance, other.distance) == 0
    );
  }

  @Override
  public int hashCode() {
    return Double.hashCode(distance);
  }

  @Override
  public String toString() {
    return "SerializableStraightLinePath{" + distance + "m}";
  }
}
