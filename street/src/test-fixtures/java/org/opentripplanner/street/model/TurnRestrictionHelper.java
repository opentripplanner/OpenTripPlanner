package org.opentripplanner.street.model;

import java.util.List;
import org.opentripplanner.street.model.edge.StreetEdge;
import org.opentripplanner.street.model.vertex.IntersectionVertex;
import org.opentripplanner.street.model.vertex.SubsidiaryVertex;

/// Adds turn restrictions to a street graph built in a test, without running the
/// `TurnRestrictionModule` of the graph builder.
///
/// It changes the graph the way the module does: the vertex between the two edges is split, and
/// the restricted traffic arriving on the from-edge goes to a [SubsidiaryVertex], which doesn't
/// connect to the to-edge. An earlier restriction may have copied the from-edge onto a subsidiary
/// vertex of its start, so the copies are redirected too. Unlike the module, it only handles one
/// restriction via each vertex.
public class TurnRestrictionHelper {

  private TurnRestrictionHelper() {}

  /// Forbid cars to turn from `from` onto `to`. Other modes may still make the turn.
  public static void disallowCarTurn(StreetEdge from, StreetEdge to) {
    disallowTurn(from, to, StreetTraversalPermission.CAR);
  }

  private static void disallowTurn(
    StreetEdge from,
    StreetEdge to,
    StreetTraversalPermission restricted
  ) {
    var vertex = (IntersectionVertex) from.getToVertex();
    var splitVertex = new SubsidiaryVertex(vertex);

    for (var fromEdge : correspondingEdges(from, vertex)) {
      var permission = fromEdge.getPermission().intersection(restricted);
      if (permission.allowsAnything()) {
        fromEdge.toBuilder().withToVertex(splitVertex).withPermission(permission).buildAndConnect();
      }
      fromEdge.setPermission(fromEdge.getPermission().remove(restricted));
    }

    for (var toEdge : vertex.getOutgoingStreetEdges()) {
      var permission = toEdge.getPermission().intersection(restricted);
      if (toEdge != to && permission.allowsAnything()) {
        toEdge.toBuilder().withFromVertex(splitVertex).withPermission(permission).buildAndConnect();
      }
    }
  }

  /// The edges arriving at `vertex` from the start of `edge`: the edge itself and its copies
  /// starting at a subsidiary vertex of the same intersection.
  private static List<StreetEdge> correspondingEdges(StreetEdge edge, IntersectionVertex vertex) {
    var parent = edge.getFromVertex().getParent();
    return vertex
      .getIncomingStreetEdges()
      .stream()
      .filter(e -> e.getFromVertex().getParent() == parent)
      .toList();
  }
}
