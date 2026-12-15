package org.opentripplanner.street.path;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.opentripplanner.core.model.basic.Cost;
import org.opentripplanner.street.api.path.SerializableStreetPath;
import org.opentripplanner.street.api.path.StreetPath;
import org.opentripplanner.street.api.path.VertexArrival;
import org.opentripplanner.street.api.request.StreetSearchRequest;
import org.opentripplanner.street.model.edge.Edge;
import org.opentripplanner.street.model.vertex.Vertex;
import org.opentripplanner.street.search.state.EdgeTraverser;
import org.opentripplanner.street.search.state.State;
import org.opentripplanner.street.search.state.StateEditor;

/// A [VertexArrival] backed by the state in which a street search arrived at the vertex.
///
/// Everything except [#toPath()] is cheap, because it is read from the state or found by walking
/// the back-state chain once. The back-state chain of the state runs in search order, which for
/// arriveBy searches is backward along the path, so building the chronological path means
/// reversing it, which re-traverses every edge. [#toPath()] is the only place that does so.
///
/// It holds the search states and is deliberately not serializable.
public final class DefaultVertexArrival implements VertexArrival {

  private final State state;

  private DefaultVertexArrival(State state) {
    this.state = Objects.requireNonNull(state);
  }

  /// The arrival of a street search at the vertex of the given state.
  public static DefaultVertexArrival of(State state) {
    return new DefaultVertexArrival(state);
  }

  /// The generalized cost, capped so that it fits into a [Cost], see [WeightMapper#MAX_WEIGHT].
  @Override
  public Cost generalizedCost() {
    return WeightMapper.toCost(state.getWeight());
  }

  @Override
  public Duration duration() {
    return Duration.ofSeconds(state.getElapsedTimeSeconds());
  }

  /// The start of the path. For arriveBy searches this is the time of the state, otherwise the
  /// start time of the search.
  @Override
  public Instant startTime() {
    return isArriveBy() ? timeOf(state) : searchStartTime();
  }

  /// The end of the path. For arriveBy searches this is the start time of the search, otherwise
  /// the time of the state.
  @Override
  public Instant endTime() {
    return isArriveBy() ? searchStartTime() : timeOf(state);
  }

  @Override
  public double traversalDistance() {
    return state.getTraversalDistanceMeters();
  }

  @Override
  public boolean containsModeCar() {
    return state.containsModeCar();
  }

  @Override
  public boolean containsOnlyWalkMode() {
    return state.containsOnlyWalkMode();
  }

  /// Continue the street search along the edges of `other`, after a gap which is not part of the
  /// street network, like a ride on a flexible trip. The search is restarted with the same request
  /// at the start of `other`, `gap` after this arrival ends. For arriveBy searches it is restarted
  /// at the end of `other`, `gap` before this arrival starts. Since a search starts at a whole
  /// second, the time of the state is rounded in the direction of the search first.
  ///
  /// The returned arrival contains only the edges of `other`. Use
  /// [StreetPath#concat(VertexArrival...)] to combine it with this arrival and the gap.
  ///
  /// @param other a path with at least one edge
  /// @return Empty if the edges can't be traversed
  public Optional<VertexArrival> continueSearchAfter(Duration gap, SerializableStreetPath other) {
    if (!(other instanceof DefaultSerializableStreetPath path)) {
      throw new IllegalArgumentException("A search can't continue along " + other);
    }
    if (path.isEmpty()) {
      throw new IllegalArgumentException("A search can't continue along no edges");
    }
    return continueSearchAfter(gap, new Segment(path.fromVertex(), path.toVertex(), path.edges()));
  }

  /// Like [#continueSearchAfter(Duration, SerializableStreetPath)], but along the edges of another
  /// arrival. Its states are not reversed, only its edges are used.
  ///
  /// @return Empty if the edges can't be traversed
  public Optional<VertexArrival> continueSearchAfter(Duration gap, VertexArrival other) {
    return switch (other) {
      case DefaultVertexArrival arrival -> continueSearchAfter(gap, arrival.segment());
      default -> continueSearchAfter(gap, other.toSerializable());
    };
  }

  private Optional<VertexArrival> continueSearchAfter(Duration gap, Segment segment) {
    boolean arriveBy = isArriveBy();
    var restartTime = arriveBy ? state.getTime().minus(gap) : state.getTime().plus(gap);
    var request = StreetSearchRequest.copyOf(state.getRequest()).withStartTime(restartTime).build();
    var startState = new StateEditor(arriveBy ? segment.to() : segment.from(), request).makeState();
    var edgesInSearchOrder = arriveBy ? segment.edges().reversed() : segment.edges();
    return EdgeTraverser.traverseEdges(startState, edgesInSearchOrder).map(
      DefaultVertexArrival::of
    );
  }

  /// Build the chronological path. For arriveBy searches this reverses the state chain, which is
  /// expensive, so only call it for arrivals which are actually used, like when mapping the legs
  /// of an itinerary. Every call builds a new path.
  @Override
  public StreetPath toPath() {
    var chronologicalState = isArriveBy() ? state.reverse() : state;
    var states = new ArrayList<State>();
    for (State s : chronologicalState.listBackStates()) {
      states.add(s);
    }
    Collections.reverse(states);
    var edges = new ArrayList<Edge>(states.size() - 1);
    for (int i = 1; i < states.size(); i++) {
      edges.add(states.get(i).getBackEdge());
    }
    return new DefaultStreetPath(states, edges);
  }

  /// The chronological edges, found by walking the back-state chain once without reversing it.
  @Override
  public SerializableStreetPath toSerializable() {
    return new DefaultSerializableStreetPath(segment().edges());
  }

  /// Two arrivals are equal if they wrap the same state of a search.
  @Override
  public boolean equals(Object o) {
    return o instanceof DefaultVertexArrival other && state == other.state;
  }

  @Override
  public int hashCode() {
    return System.identityHashCode(state);
  }

  @Override
  public String toString() {
    return "DefaultVertexArrival{" + state + "}";
  }

  private boolean isArriveBy() {
    return state.getRequest().arriveBy();
  }

  /// The start time of the search in whole seconds, like the time of a state.
  private Instant searchStartTime() {
    return Instant.ofEpochSecond(state.getRequest().startTime().getEpochSecond());
  }

  private static Instant timeOf(State state) {
    return state.getTime();
  }

  /// The edges of this arrival in chronological order, with the vertices where it starts and ends,
  /// found by walking the back-state chain once without reversing it.
  private Segment segment() {
    var edges = new ArrayList<Edge>();
    var origin = state;
    while (origin.getBackState() != null) {
      edges.add(origin.getBackEdge());
      origin = origin.getBackState();
    }
    if (isArriveBy()) {
      // The back-state chain of an arriveBy search already runs forward in time
      return new Segment(state.getVertex(), origin.getVertex(), edges);
    }
    Collections.reverse(edges);
    return new Segment(origin.getVertex(), state.getVertex(), edges);
  }

  /// Chronological edges and the vertices where they start and end.
  private record Segment(Vertex from, Vertex to, List<Edge> edges) {}
}
