package org.opentripplanner.street.path;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.locationtech.jts.geom.LineString;
import org.opentripplanner.street.api.path.SerializableStreetPath;
import org.opentripplanner.street.api.path.StreetPath;
import org.opentripplanner.street.api.request.StreetSearchRequest;
import org.opentripplanner.street.geometry.GeometryUtils;
import org.opentripplanner.street.model.edge.Edge;
import org.opentripplanner.street.model.edge.ElevatorHopEdge;
import org.opentripplanner.street.model.vertex.Vertex;
import org.opentripplanner.street.search.state.EdgeTraverser;

/// A [SerializableStreetPath] which stores only its edges, in chronological order. Everything else
/// is computed from the edges, and [#reTraverse(StreetSearchRequest)] traverses them again to
/// re-constitute the full path with its states.
public final class DefaultSerializableStreetPath implements SerializableStreetPath {

  private static final String NO_EDGES_MESSAGE = "The path has no edges.";

  private final List<Edge> edges;

  public DefaultSerializableStreetPath(List<Edge> edges) {
    this.edges = List.copyOf(edges);
  }

  @Override
  public Optional<StreetPath> reTraverse(StreetSearchRequest request) {
    if (edges.isEmpty()) {
      return Optional.of(StreetPath.EMPTY);
    }
    return EdgeTraverser.createPath(fromVertex(), edges, request);
  }

  @Override
  public Vertex fromVertex() {
    requireEdges();
    return edges.getFirst().getFromVertex();
  }

  @Override
  public Vertex toVertex() {
    requireEdges();
    return edges.getLast().getToVertex();
  }

  @Override
  public boolean isEmpty() {
    return edges.isEmpty();
  }

  @Override
  public double distance() {
    return edges.stream().mapToDouble(Edge::getDistanceMeters).sum();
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
  public Set<String> closableFacilities() {
    return edges
      .stream()
      .filter(ElevatorHopEdge.class::isInstance)
      .map(ElevatorHopEdge.class::cast)
      .flatMap(edge -> edge.id().stream())
      .collect(Collectors.toUnmodifiableSet());
  }

  /// The edges in chronological order.
  List<Edge> edges() {
    return edges;
  }

  /// Two paths are equal if they have the same edges.
  @Override
  public boolean equals(Object o) {
    return o instanceof DefaultSerializableStreetPath other && edges.equals(other.edges);
  }

  @Override
  public int hashCode() {
    return edges.hashCode();
  }

  @Override
  public String toString() {
    return isEmpty()
      ? "DefaultSerializableStreetPath{no edges}"
      : "DefaultSerializableStreetPath{" + fromVertex() + " -> " + toVertex() + "}";
  }

  private void requireEdges() {
    if (edges.isEmpty()) {
      throw new UnsupportedOperationException(NO_EDGES_MESSAGE);
    }
  }
}
