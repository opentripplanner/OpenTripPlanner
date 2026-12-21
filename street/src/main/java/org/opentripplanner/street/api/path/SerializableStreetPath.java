package org.opentripplanner.street.api.path;

import java.io.Serializable;
import java.util.Optional;
import java.util.Set;
import org.locationtech.jts.geom.LineString;
import org.opentripplanner.street.api.request.StreetSearchRequest;
import org.opentripplanner.street.model.vertex.Vertex;
import org.opentripplanner.street.path.StraightLineStreetPath;

/// A street path which can be stored, like a transfer in the graph.
///
/// It holds no states of a street search, only its edges, so it can be serialized and does not keep
/// a search in memory. The times and costs of the path depend on the preferences of a search: use
/// [#reTraverse(StreetSearchRequest)] to get the full [StreetPath] for a specific request.
///
/// Create one with [VertexArrival#toSerializable()], or with [#straightLine(double)] if there is
/// no path through the street network.
public interface SerializableStreetPath extends Serializable {
  /// A path with no edges along a straight line of the given length, like a transfer found by a
  /// straight-line search in a graph without streets.
  static SerializableStreetPath straightLine(double distanceMeters) {
    return new StraightLineStreetPath(distanceMeters);
  }

  /// Traverse the edges again, starting at the same vertex, using the given request, to get the
  /// full path with the times and costs of the request.
  ///
  /// @return Empty if the edges can't be traversed using the given request, [StreetPath#EMPTY]
  ///         if the path has no edges
  Optional<StreetPath> reTraverse(StreetSearchRequest request);

  /// The vertex where the path starts. Not supported by a path without edges.
  @Deprecated
  Vertex fromVertex();

  /// The vertex where the path ends. Not supported by a path without edges.
  @Deprecated
  Vertex toVertex();

  /// True if the path has no edges, like a straight-line path.
  boolean isEmpty();

  /// The length of the path in meters: the sum of the lengths of the edges, or the length of the
  /// straight line.
  double distance();

  /// The geometry of the edges, empty if there are no edges.
  LineString geometry();

  /// The ids of the facilities on the path that can be closed, like elevators with an id.
  /// An elevator without an id can not be reported out of service, so it can not be avoided.
  /// Empty if the path has no edges or no closable facilities.
  Set<String> closableFacilities();
}
