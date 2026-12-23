package org.opentripplanner.street.api.path;

import java.time.Duration;
import java.time.Instant;
import org.opentripplanner.core.model.basic.Cost;
import org.opentripplanner.street.path.DefaultVertexArrival;
import org.opentripplanner.street.path.StraightLineStreetPath;
import org.opentripplanner.street.path.StreetPathVertexArrival;

/// The arrival of a street search at a vertex, like at a stop found by an access or egress search.
/// The name is borrowed from RAPTOR. The A* scientific papers use different terms for this:
///
/// - Russell & Norvig (Artificial Intelligence: A Modern Approach): "node".
/// - Multi-criteria label-setting (Martins and others): "label"
///
/// Both of these are very generic and not deemed unique enough for an API type. Therefore, we use
/// a mixture of A* and RAPTOR terms.
///
/// Everything except [#toPath()] is cheap, because it is known as soon as the search arrives at
/// the vertex. Use this type for the many arrivals a search produces, like the access and egress
/// candidates of a transit search, and call [#toPath()] only for the ones which are actually used,
/// like when mapping the legs of an itinerary.
///
/// An arriveBy search runs backward in time, so the vertex it arrives at is where the path starts.
///
/// There are two kinds of arrivals:
///
/// - [DefaultVertexArrival] wraps the state in which a street search arrived at the vertex.
///   Building its path reverses the state chain for arriveBy searches, which is expensive.
/// - [StreetPathVertexArrival] adapts a path which is already built, like a path combining a walk and a
///   ride on a flexible trip, or a [straight line][StraightLineStreetPath]. Created with [StreetPath#toVertexArrival()], and its [#toPath()]
///   returns the path itself.
public interface VertexArrival {
  /// The arrival at the place where the search starts, like at a stop which is itself the origin.
  /// Its path is [StreetPath#EMPTY].
  VertexArrival EMPTY = StreetPath.EMPTY.toVertexArrival();

  /// The generalized cost (weight) of the way to the vertex.
  Cost generalizedCost();

  /// The time it takes to get between the vertex where the search started and this vertex, rounded
  /// up to whole seconds.
  Duration duration();

  /// The time the path starts, in whole seconds.
  Instant startTime();

  /// The time the path ends, in whole seconds.
  Instant endTime();

  /// The distance traversed along the path in meters.
  double traversalDistance();

  /// True if any part of the way to the vertex is traversed by car.
  boolean containsModeCar();

  /// True if all edges on the way to the vertex are traversed on foot.
  boolean containsOnlyWalkMode();

  /// The chronological path between the vertex where the search started and this vertex. This may
  /// be expensive, see the class documentation.
  StreetPath toPath();

  /// The edges of the chronological path, without the states of the search. Unlike [#toPath()]
  /// this is cheap, it never reverses the states. Use it for paths which are kept for a long time,
  /// like transfers, so that the search states can be garbage collected. Use
  /// [SerializableStreetPath#reTraverse] to get the full path again.
  SerializableStreetPath toSerializable();
}
