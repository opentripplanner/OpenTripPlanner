package org.opentripplanner.street.path.step;

import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.opentripplanner.street.api.path.step.VerticalDirection;
import org.opentripplanner.street.api.path.step.VerticalTransportation;
import org.opentripplanner.street.model.edge.Edge;
import org.opentripplanner.street.model.edge.ElevatorAlightEdge;
import org.opentripplanner.street.model.edge.ElevatorBoardEdge;
import org.opentripplanner.street.model.vertex.OsmVertex;
import org.opentripplanner.street.service.streetdetails.StreetDetailsService;
import org.opentripplanner.street.service.streetdetails.model.Level;

/**
 * Looks up the levels connected by an elevator, escalator or stairs in the
 * {@link StreetDetailsService} and derives the direction of travel, so that the produced
 * {@link VerticalTransportation} does not need to reference the street graph.
 */
class VerticalTransportationResolver {

  private final StreetDetailsService streetDetailsService;

  VerticalTransportationResolver(StreetDetailsService streetDetailsService) {
    this.streetDetailsService = streetDetailsService;
  }

  VerticalTransportation.Elevator elevator(
    ElevatorBoardEdge boardEdge,
    ElevatorAlightEdge alightEdge
  ) {
    Level from = streetDetailsService.findHorizontalEdgeLevelInfo(boardEdge).orElse(null);
    Level to = streetDetailsService.findHorizontalEdgeLevelInfo(alightEdge).orElse(null);
    var direction = VerticalDirection.UNKNOWN;
    if (from != null && to != null) {
      if (from.level() > to.level()) {
        direction = VerticalDirection.DOWN;
      } else if (from.level() < to.level()) {
        direction = VerticalDirection.UP;
      }
    }
    return new VerticalTransportation.Elevator(from, to, direction);
  }

  VerticalTransportation.Escalator escalator(Edge edge) {
    return resolveInclined(edge)
      .map(l -> new VerticalTransportation.Escalator(l.from(), l.to(), l.direction()))
      .orElseGet(() -> new VerticalTransportation.Escalator(null, null, VerticalDirection.UNKNOWN));
  }

  VerticalTransportation.Stairs stairs(Edge edge) {
    return resolveInclined(edge)
      .map(l -> new VerticalTransportation.Stairs(l.from(), l.to(), l.direction()))
      .orElseGet(() -> new VerticalTransportation.Stairs(null, null, VerticalDirection.UNKNOWN));
  }

  /**
   * An inclined edge is traversed upwards if it starts at the lower vertex, otherwise downwards.
   */
  private Optional<InclinedLevels> resolveInclined(Edge edge) {
    return streetDetailsService.findInclinedEdgeLevelInfo(edge).map(info -> {
      var lower = info.lowerVertexInfo();
      var upper = info.upperVertexInfo();
      boolean up =
        edge.getFromVertex() instanceof OsmVertex fromVertex &&
        fromVertex.nodeId() == lower.osmNodeId();
      return up
        ? new InclinedLevels(lower.level(), upper.level(), VerticalDirection.UP)
        : new InclinedLevels(upper.level(), lower.level(), VerticalDirection.DOWN);
    });
  }

  private record InclinedLevels(
    @Nullable Level from,
    @Nullable Level to,
    VerticalDirection direction
  ) {}
}
