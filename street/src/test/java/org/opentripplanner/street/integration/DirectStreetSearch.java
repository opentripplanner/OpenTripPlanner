package org.opentripplanner.street.integration;

import java.util.List;
import org.locationtech.jts.geom.Coordinate;
import org.opentripplanner.core.model.i18n.I18NString;
import org.opentripplanner.street.api.request.StreetSearchRequest;
import org.opentripplanner.street.linking.LinkingDirection;
import org.opentripplanner.street.linking.LinkingEnvironment;
import org.opentripplanner.street.model.StreetMode;
import org.opentripplanner.street.model.edge.Edge;
import org.opentripplanner.street.model.edge.TemporaryFreeEdge;
import org.opentripplanner.street.model.vertex.TemporaryStreetLocation;
import org.opentripplanner.street.model.vertex.Vertex;
import org.opentripplanner.street.search.EuclideanRemainingWeightHeuristic;
import org.opentripplanner.street.search.StreetSearchBuilder;
import org.opentripplanner.street.search.TraverseMode;
import org.opentripplanner.street.search.TraverseModeSet;
import org.opentripplanner.street.search.state.State;
import org.opentripplanner.street.search.state.StateSummarizer;

/// Runs a street search between two points and returns the path as a list of strings (see
/// [StateSummarizer]). An empty list means that no path was found.
///
/// The search either goes from one vertex to another or, like a direct street search in OTP,
/// between two coordinates that are linked to the street graph with temporary vertices and edges.
class DirectStreetSearch {

  private DirectStreetSearch() {}

  /// Searches from vertex `from` to vertex `to`.
  static List<String> search(Vertex from, Vertex to, StreetSearchRequest request) {
    var tree = StreetSearchBuilder.of()
      .withHeuristic(new EuclideanRemainingWeightHeuristic())
      .withRequest(request)
      .withFrom(from)
      .withTo(to)
      .getShortestPathTree();

    State state = tree.getState(request.arriveBy() ? from : to);
    return state == null ? List.of() : StateSummarizer.summarize(state);
  }

  /// Links the coordinates `from` and `to` to the street network made up of `vertices` and their
  /// edges, then searches between them. The temporary edges are removed after the search.
  static List<String> search(
    List<? extends Vertex> vertices,
    Coordinate from,
    Coordinate to,
    StreetSearchRequest request
  ) {
    var linker = new LinkingEnvironment(vertices.toArray(Vertex[]::new)).linker();
    var modes = new TraverseModeSet(linkingMode(request.mode()));

    var origin = new TemporaryStreetLocation(from, I18NString.of("origin"));
    var destination = new TemporaryStreetLocation(to, I18NString.of("destination"));

    var originEdges = linker.linkVertexForRequest(
      origin,
      modes,
      LinkingDirection.INCOMING,
      (v, streetVertex) ->
        List.<Edge>of(
          TemporaryFreeEdge.createTemporaryFreeEdge((TemporaryStreetLocation) v, streetVertex)
        )
    );
    var destinationEdges = linker.linkVertexForRequest(
      destination,
      modes,
      LinkingDirection.OUTGOING,
      (v, streetVertex) ->
        List.<Edge>of(
          TemporaryFreeEdge.createTemporaryFreeEdge(streetVertex, (TemporaryStreetLocation) v)
        )
    );
    try {
      return search(origin, destination, request);
    } finally {
      originEdges.disposeEdges();
      destinationEdges.disposeEdges();
    }
  }

  /// A car search must start and end on a street that cars can use. Everything else is linked to
  /// streets that can be walked on, as the bike can always be walked.
  private static TraverseMode linkingMode(StreetMode mode) {
    return mode == StreetMode.CAR ? TraverseMode.CAR : TraverseMode.WALK;
  }
}
