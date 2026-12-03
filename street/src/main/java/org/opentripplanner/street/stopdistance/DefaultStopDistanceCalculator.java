package org.opentripplanner.street.stopdistance;

import com.carrotsearch.hppc.ObjectDoubleHashMap;
import com.carrotsearch.hppc.ObjectDoubleMap;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.Envelope;
import org.opentripplanner.astar.spi.TraverseVisitor;
import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.street.api.stopdistance.StopDistance;
import org.opentripplanner.street.api.stopdistance.StopDistanceCalculator;
import org.opentripplanner.street.geometry.HashGridSpatialIndex;
import org.opentripplanner.street.geometry.SphericalDistanceLibrary;
import org.opentripplanner.street.graph.Graph;
import org.opentripplanner.street.model.edge.Edge;
import org.opentripplanner.street.model.vertex.TransitStopVertex;
import org.opentripplanner.street.search.StreetSearchBuilder;
import org.opentripplanner.street.search.request.StreetSearchRequest;
import org.opentripplanner.street.search.state.State;
import org.opentripplanner.street.search.strategy.DominanceFunctions;

/// Finds the nearby stops in a spatial index of all stop vertices, built once at construction, and
/// then runs a single walk search from the origin until all of them are reached or the maximum
/// street distance is exhausted.
///
/// After construction the calculator is only read, so it is thread-safe.
public class DefaultStopDistanceCalculator implements StopDistanceCalculator {

  private final Graph graph;
  private final HashGridSpatialIndex<TransitStopVertex> stopIndex = new HashGridSpatialIndex<>();
  private final double radiusMeters;
  private final double maxStreetDistanceMeters;

  /// @param graph                   the street graph containing the stop vertices
  /// @param radiusMeters            the straight-line radius in which destination stops are
  ///                                searched
  /// @param maxStreetDistanceMeters the maximum walking distance of the street search. Stops not
  ///                                reached within it are reported as not routed.
  public DefaultStopDistanceCalculator(
    Graph graph,
    double radiusMeters,
    double maxStreetDistanceMeters
  ) {
    this.graph = graph;
    this.radiusMeters = radiusMeters;
    this.maxStreetDistanceMeters = maxStreetDistanceMeters;
    for (var vertex : graph.findVertices(TransitStopVertex.class)) {
      stopIndex.insert(new Envelope(vertex.getCoordinate()), vertex);
    }
  }

  @Override
  public List<StopDistance> calculate(FeedScopedId originStopId) {
    TransitStopVertex origin = Objects.requireNonNull(
      graph.getStopVertex(originStopId),
      () -> "Unknown stop: " + originStopId
    );
    ObjectDoubleMap<TransitStopVertex> directDistances = findDirectDistances(origin);
    if (directDistances.isEmpty()) {
      return List.of();
    }

    ObjectDoubleMap<TransitStopVertex> streetDistances = findStreetDistances(
      origin,
      directDistances
    );

    var result = new ArrayList<StopDistance>(directDistances.size());
    for (var c : directDistances) {
      result.add(
        new StopDistance(
          originStopId,
          c.key.getId(),
          c.value,
          streetDistances.getOrDefault(c.key, -1d)
        )
      );
    }
    return result;
  }

  /// Find all stops within the straight-line radius of the origin, excluding the origin itself.
  private ObjectDoubleMap<TransitStopVertex> findDirectDistances(TransitStopVertex origin) {
    Coordinate c0 = origin.getCoordinate();
    Envelope envelope = SphericalDistanceLibrary.bounds(c0.y, c0.x, radiusMeters, radiusMeters);
    ObjectDoubleMap<TransitStopVertex> result = new ObjectDoubleHashMap<>();

    stopIndex.forEachCandidate(envelope, stop -> {
      if (stop != origin) {
        double distance = SphericalDistanceLibrary.distance(c0, stop.getCoordinate());
        if (distance < radiusMeters) {
          result.put(stop, distance);
        }
      }
    });
    return result;
  }

  /// Run a street search from the origin and record the traversal distance to each of the
  /// targets. The search stops as soon as all targets are reached, or when the maximum street
  /// distance is exhausted.
  private ObjectDoubleMap<TransitStopVertex> findStreetDistances(
    TransitStopVertex origin,
    ObjectDoubleMap<TransitStopVertex> targets
  ) {
    ObjectDoubleMap<TransitStopVertex> streetDistances = new ObjectDoubleHashMap<>(targets.size());
    Set<TransitStopVertex> remainingTargets = new HashSet<>(targets.size());
    for (var c : targets.keys()) {
      remainingTargets.add(c.value);
    }

    TraverseVisitor<State, Edge> visitor = new TraverseVisitor<>() {
      @Override
      public void visitEdge(Edge edge) {}

      @Override
      public void visitVertex(State state) {
        if (state.getVertex() instanceof TransitStopVertex stop && remainingTargets.remove(stop)) {
          streetDistances.put(stop, state.getTraversalDistanceMeters());
        }
      }

      @Override
      public void visitEnqueue() {}
    };

    StreetSearchBuilder.of()
      .withRequest(
        StreetSearchRequest.of()
          .withWalk(it -> it.withSpeed(1))
          .build()
      )
      // This is not a request with a timeout, so there is nothing to check before starting
      .withPreStartHook(() -> {})
      .withDominanceFunction(new DominanceFunctions.ShortestDistance())
      .withSkipEdgeStrategy(
        (current, _) -> current.getTraversalDistanceMeters() > maxStreetDistanceMeters
      )
      .withTraverseVisitor(visitor)
      .withTerminationStrategy(_ -> remainingTargets.isEmpty())
      .withFrom(origin)
      .run();

    return streetDistances;
  }
}
