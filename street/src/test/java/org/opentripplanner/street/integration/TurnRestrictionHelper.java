package org.opentripplanner.street.integration;

import org.opentripplanner.street.model.StreetTraversalPermission;
import org.opentripplanner.street.model.edge.StreetEdge;
import org.opentripplanner.street.model.vertex.IntersectionVertex;
import org.opentripplanner.street.model.vertex.SubsidiaryVertex;

/// Adds turn restrictions to a street graph built in a test, without running the
/// `TurnRestrictionModule` of the graph builder.
///
/// It changes the graph the way the module does: the vertex between the two edges is split, and
/// the restricted traffic arriving on the from-edge goes to a [SubsidiaryVertex], which doesn't
/// connect to the to-edge. Unlike the module, it only handles one restriction per vertex.
class TurnRestrictionHelper {

  private TurnRestrictionHelper() {}

  /// Forbid cars to turn from `from` onto `to`. Other modes may still make the turn.
  static void disallowCarTurn(StreetEdge from, StreetEdge to) {
    disallowTurn(from, to, StreetTraversalPermission.CAR);
  }

  private static void disallowTurn(
    StreetEdge from,
    StreetEdge to,
    StreetTraversalPermission restricted
  ) {
    var vertex = (IntersectionVertex) from.getToVertex();
    var splitVertex = new SubsidiaryVertex(vertex);

    from
      .toBuilder()
      .withToVertex(splitVertex)
      .withPermission(from.getPermission().intersection(restricted))
      .buildAndConnect();
    from.setPermission(from.getPermission().remove(restricted));

    for (var toEdge : vertex.getOutgoingStreetEdges()) {
      var permission = toEdge.getPermission().intersection(restricted);
      if (toEdge != to && permission.allowsAnything()) {
        toEdge.toBuilder().withFromVertex(splitVertex).withPermission(permission).buildAndConnect();
      }
    }
  }
}
