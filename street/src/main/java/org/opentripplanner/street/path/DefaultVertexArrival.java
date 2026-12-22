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

  @Override
  public String toString() {
    return "DefaultVertexArrival{" + state + "}";
  }
}
