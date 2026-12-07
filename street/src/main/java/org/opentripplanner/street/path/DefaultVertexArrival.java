package org.opentripplanner.street.path;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.opentripplanner.core.model.basic.Cost;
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
/// Everything except [#toPath()] is cheap, because it is read from the state. The back-state chain
/// of the state runs in search order, which for arriveBy searches is backward along the path, so
/// building the chronological path means reversing it, which re-traverses every edge.
/// [#toPath()] is the only place that does so.
///
/// It holds the search states and is deliberately not serializable.
public final class DefaultVertexArrival implements VertexArrival {

  /// The largest weight which fits into a [Cost]. Larger weights are far beyond any sensible cost
  /// and are capped to it.
  private static final double MAX_WEIGHT = Integer.MAX_VALUE / 100.0;

  private final State state;

  private DefaultVertexArrival(State state) {
    this.state = Objects.requireNonNull(state);
  }

  /// The arrival of a street search at the vertex of the given state.
  public static DefaultVertexArrival of(State state) {
    return new DefaultVertexArrival(state);
  }

  /// Whether the search ran backward in time, so the vertex is where the path starts.
  public boolean isArriveBy() {
    return state.getRequest().arriveBy();
  }

  /// The generalized cost, capped so that it fits into a [Cost], see [#MAX_WEIGHT].
  @Override
  public Cost generalizedCost() {
    return Cost.costOfSeconds(Math.min(state.getWeight(), MAX_WEIGHT));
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

  @Override
  public boolean isRentingVehicleFromStation() {
    return state.isRentingVehicleFromStation();
  }

  /// Build the chronological path. For arriveBy searches this reverses the state chain, which is
  /// expensive, so only call it for arrivals which are actually used, like when mapping the legs
  /// of an itinerary. Every call builds a new path.
  @Override
  public StreetPath toPath() {
    return new DefaultStreetPath(state);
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
  /// @param other another [DefaultVertexArrival]; its states are not reversed, only its edges are
  ///              used
  /// @return Empty if the edges can't be traversed
  public Optional<VertexArrival> continueSearchAfter(Duration gap, VertexArrival other) {
    if (other instanceof DefaultVertexArrival arrival) {
      return continueSearchAfter(gap, arrival.segment());
    }
    throw new IllegalArgumentException("A search can't continue along " + other);
  }

  /// Continue the street search along the given edges, like the edges of a transfer, see
  /// [#continueSearchAfter(Duration, VertexArrival)].
  ///
  /// @param edges at least one edge, in chronological order
  /// @return Empty if the edges can't be traversed
  public Optional<VertexArrival> continueSearchAfter(Duration gap, List<Edge> edges) {
    if (edges.isEmpty()) {
      throw new IllegalArgumentException("A search can't continue along no edges");
    }
    var segment = new Segment(
      edges.getFirst().getFromVertex(),
      edges.getLast().getToVertex(),
      edges
    );
    return continueSearchAfter(gap, segment);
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

  @Override
  public String toString() {
    return "DefaultVertexArrival{" + state + "}";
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

  /// The chronological edges of an arrival and the vertices where it starts and ends.
  private record Segment(Vertex from, Vertex to, List<Edge> edges) {}
}
