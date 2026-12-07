package org.opentripplanner.street.path;

import java.time.Duration;
import java.util.Objects;
import org.opentripplanner.core.model.basic.Cost;
import org.opentripplanner.street.api.path.StreetPath;
import org.opentripplanner.street.api.path.VertexArrival;
import org.opentripplanner.street.search.state.State;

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
}
