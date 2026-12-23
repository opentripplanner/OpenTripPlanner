package org.opentripplanner.street.api.path;

import java.io.Serializable;
import java.util.Optional;
import java.util.Set;
import org.locationtech.jts.geom.LineString;
import org.opentripplanner.street.api.request.StreetSearchRequest;
import org.opentripplanner.street.model.vertex.Vertex;
import org.opentripplanner.street.path.SerializableStraightLinePath;

/// A street path which can be stored, like a transfer in the graph.
///
/// The materialised times and costs of the path depend on the preferences of a search: use
/// [#reTraverse(StreetSearchRequest)] to get the full [StreetPath] for a specific request.
public interface SerializableStreetPath extends Serializable {
  /// A path along a straight line of the given length, like a transfer found by a straight-line
  /// search in a graph without streets. It does not follow the street network.
  static SerializableStreetPath straightLine(double distanceMeters) {
    return new SerializableStraightLinePath(distanceMeters);
  }

  /// Traverse the path again, starting at the same vertex, using the given request, to get the
  /// full path with the times and costs of the request.
  ///
  /// @return Empty if the path can't be traversed using the given request, [StreetPath#EMPTY]
  ///         if this path [is empty][#isEmpty()]
  Optional<StreetPath> reTraverse(StreetSearchRequest request);

  /// The vertex where the path starts. Not supported if the path [is empty][#isEmpty()].
  @Deprecated
  Vertex fromVertex();

  /// The vertex where the path ends. Not supported if the path [is empty][#isEmpty()].
  @Deprecated
  Vertex toVertex();

  /// True if the path does not follow the street network, like a straight-line path.
  boolean isEmpty();

  /// The length of the path in meters, also for a straight-line path.
  double distance();

  /// The geometry of the path through the street network, empty if the path
  /// [is empty][#isEmpty()].
  LineString geometry();

  /// The ids of the facilities on the path that can be closed, like elevators with an id.
  /// An elevator without an id can not be reported out of service, so it cannot be avoided.
  /// Empty if there are no closable facilities on the path.
  Set<String> closableFacilities();
}
