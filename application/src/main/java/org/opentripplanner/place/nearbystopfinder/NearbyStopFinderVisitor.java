package org.opentripplanner.place.nearbystopfinder;

import static java.util.Objects.requireNonNull;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import org.jspecify.annotations.Nullable;
import org.opentripplanner.astar.spi.TraverseVisitor;
import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.framework.application.OTPFeature;
import org.opentripplanner.place.api.NearbyStop;
import org.opentripplanner.street.model.StreetMode;
import org.opentripplanner.street.model.edge.Edge;
import org.opentripplanner.street.model.edge.StreetEdge;
import org.opentripplanner.street.model.vertex.StreetVertex;
import org.opentripplanner.street.model.vertex.TransitStopVertex;
import org.opentripplanner.street.model.vertex.Vertex;
import org.opentripplanner.street.search.TraverseMode;
import org.opentripplanner.street.search.state.State;
import org.opentripplanner.utils.collection.MinMap;

/**
 * A {@link TraverseVisitor} that collects transit stops and flex area stops during an A* search,
 * replacing the post-search scan of all SPT states in {@link StreetNearbyStopFinder}.
 * <p>
 * With {@code MinimumWeight} dominance and a trivial heuristic (Dijkstra), states are visited in
 * order of increasing weight. A vertex can still be visited more than once, because states on
 * different "planes" (e.g. inside/outside a no-thru-traffic area, or with a different rental
 * state) do not dominate each other.
 * <p>
 * If the street mode does not include renting or pickup, the final states at a stop can only
 * differ in planes internal to the street search (e.g. the no-thru-traffic flag). Parking does not
 * split final states, since a state is only final if the vehicle is parked. The paths are then
 * equivalent for transit routing, and only the first, lowest-weight, final state is kept for each
 * transit stop. Otherwise, all final states are kept, since e.g. a walk-only and a rental path to
 * the same stop are different options for transit routing.
 */
class NearbyStopFinderVisitor implements TraverseVisitor<State, Edge> {

  private static final Predicate<Edge> CAN_BOARD_FLEX_PREDICATE = e ->
    e instanceof StreetEdge se && se.getPermission().allows(TraverseMode.CAR);

  private final Set<Vertex> originVertices;
  private final Set<FeedScopedId> ignoreStops;
  private final boolean reverseDirection;

  private final List<NearbyStop> transitStopsFound = new ArrayList<>();

  /** The ids of the transit stops found, or {@code null} if each stop may be found more than once. */
  @Nullable
  private final Set<FeedScopedId> transitStopIdsFound;

  private final MinMap<FeedScopedId, State> statesForAreaStopIds = new MinMap<>(
    Comparator.comparingDouble(State::getWeight)
  );

  NearbyStopFinderVisitor(
    Set<Vertex> originVertices,
    Set<FeedScopedId> ignoreStops,
    boolean reverseDirection,
    StreetMode streetMode
  ) {
    this.originVertices = requireNonNull(originVertices);
    this.ignoreStops = requireNonNull(ignoreStops);
    this.reverseDirection = reverseDirection;
    this.transitStopIdsFound = isOneStatePerStopEnough(streetMode) ? new HashSet<>() : null;
  }

  @Override
  public void visitVertex(State state) {
    Vertex vertex = state.getVertex();

    if (originVertices.contains(vertex)) {
      return;
    }

    if (vertex instanceof TransitStopVertex tsv && state.isFinal()) {
      var stopId = tsv.getId();
      if (!ignoreStops.contains(stopId) && isFirstVisit(stopId)) {
        transitStopsFound.add(NearbyStop.nearbyStopForState(state, stopId));
      }
    } else if (
      OTPFeature.FlexRouting.isOn() &&
      vertex instanceof StreetVertex streetVertex &&
      !streetVertex.areaStops().isEmpty()
    ) {
      for (FeedScopedId id : streetVertex.areaStops()) {
        if (canBoardFlex(state) && !ignoreStops.contains(id)) {
          statesForAreaStopIds.putMin(id, state);
        }
      }
    }
  }

  @Override
  public void visitEdge(Edge edge) {}

  @Override
  public void visitEnqueue() {}

  List<NearbyStop> transitStopsFound() {
    return transitStopsFound;
  }

  Collection<Map.Entry<FeedScopedId, State>> statesForAreaStopIds() {
    return statesForAreaStopIds.entries();
  }

  private static boolean isOneStatePerStopEnough(StreetMode streetMode) {
    return !streetMode.includesRenting() && !streetMode.includesPickup();
  }

  private boolean isFirstVisit(FeedScopedId stopId) {
    return transitStopIdsFound == null || transitStopIdsFound.add(stopId);
  }

  private boolean canBoardFlex(State state) {
    return reverseDirection
      ? state.getVertex().hasAnyIncomingMatching(CAN_BOARD_FLEX_PREDICATE)
      : state.getVertex().hasAnyOutgoingMatching(CAN_BOARD_FLEX_PREDICATE);
  }
}
