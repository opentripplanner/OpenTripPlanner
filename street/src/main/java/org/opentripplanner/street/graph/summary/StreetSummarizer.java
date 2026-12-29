package org.opentripplanner.street.graph.summary;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Locale;
import java.util.stream.Collectors;
import org.apache.commons.lang3.NotImplementedException;
import org.jspecify.annotations.Nullable;
import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.street.model.edge.Edge;
import org.opentripplanner.street.model.edge.ElevatorAlightEdge;
import org.opentripplanner.street.model.edge.ElevatorBoardEdge;
import org.opentripplanner.street.model.edge.ElevatorHopEdge;
import org.opentripplanner.street.model.edge.EscalatorEdge;
import org.opentripplanner.street.model.edge.PathwayEdge;
import org.opentripplanner.street.model.edge.PathwayEscalatorEdge;
import org.opentripplanner.street.model.edge.StreetEdge;
import org.opentripplanner.street.model.edge.StreetStationCentroidLink;
import org.opentripplanner.street.model.edge.StreetTransitEntityLink;
import org.opentripplanner.street.model.edge.StreetVehicleParkingLink;
import org.opentripplanner.street.model.edge.TemporaryFreeEdge;
import org.opentripplanner.street.model.edge.VehicleParkingEdge;
import org.opentripplanner.street.model.vertex.TransitStopVertex;
import org.opentripplanner.street.model.vertex.VehicleParkingEntranceVertex;
import org.opentripplanner.street.model.vertex.Vertex;

/// Converts edges and vertices to human-readable strings, useful for test assertions.
class StreetSummarizer {

  private static final DecimalFormat DECIMAL_FORMAT = new DecimalFormat(
    "0.######",
    new DecimalFormatSymbols(Locale.ROOT)
  );

  /// Distances are rounded to centimetres so that computed lengths are stable in assertions.
  private static final DecimalFormat DISTANCE_FORMAT = new DecimalFormat(
    "0.##",
    new DecimalFormatSymbols(Locale.ROOT)
  );

  static String summarizeEdge(Edge e) {
    return switch (e) {
      case StreetEdge tpe -> String.format(
        "%s → %s %s ♿%s%s",
        summarizeVertex(e.getFromVertex()),
        summarizeVertex(e.getToVertex()),
        tpe.getPermission(),
        summarizeBoolean(tpe.isWheelchairAccessible()),
        summarizeNoThru(tpe)
      );
      case TemporaryFreeEdge _ -> String.format(
        "%s → %s ALL",
        summarizeVertex(e.getFromVertex()),
        summarizeVertex(e.getToVertex())
      );
      case StreetTransitEntityLink link -> String.format(
        "%s linked to %s",
        summarizeVertex(link.getFromVertex()),
        summarizeVertex(link.getToVertex())
      );
      case StreetStationCentroidLink link -> String.format(
        "%s linked to %s",
        summarizeVertex(link.getFromVertex()),
        summarizeVertex(link.getToVertex())
      );
      case StreetVehicleParkingLink link -> String.format(
        "%s linked to %s",
        summarizeVertex(link.getFromVertex()),
        summarizeVertex(link.getToVertex())
      );
      case VehicleParkingEdge p -> String.format(
        "Parking %s → %s",
        summarizeVertex(p.getFromVertex()),
        summarizeVertex(p.getToVertex())
      );
      // Elevator vertices all share the elevator node's coordinate, so their labels (which encode
      // the connected entity and level) identify them rather than the coordinate.
      case ElevatorBoardEdge board -> String.format(
        "%s → %s ELEVATOR board",
        board.getFromVertex().getLabelString(),
        board.getToVertex().getLabelString()
      );
      case ElevatorAlightEdge alight -> String.format(
        "%s → %s ELEVATOR alight",
        alight.getFromVertex().getLabelString(),
        alight.getToVertex().getLabelString()
      );
      case ElevatorHopEdge hop -> String.format(
        "%s → %s ELEVATOR hop levels=%s ♿%s",
        hop.getFromVertex().getLabelString(),
        hop.getToVertex().getLabelString(),
        DECIMAL_FORMAT.format(hop.getLevels()),
        summarizeBoolean(hop.isWheelchairAccessible())
      );
      case EscalatorEdge esc -> String.format(
        "%s → %s ESCALATOR %sm%s",
        summarizeVertex(esc.getFromVertex()),
        summarizeVertex(esc.getToVertex()),
        DISTANCE_FORMAT.format(esc.getDistanceMeters()),
        summarizeDuration(esc.getDuration().orElse(null))
      );
      case PathwayEscalatorEdge esc -> String.format(
        "%s → %s PATHWAY ESCALATOR '%s' %sm%s",
        summarizeVertex(esc.getFromVertex()),
        summarizeVertex(esc.getToVertex()),
        esc.getName().toString(Locale.ROOT),
        DISTANCE_FORMAT.format(esc.getDistanceMeters()),
        summarizeDuration(esc.getDuration().orElse(null))
      );
      case PathwayEdge pathway -> String.format(
        "%s → %s PATHWAY '%s' %sm%s ♿%s",
        summarizeVertex(pathway.getFromVertex()),
        summarizeVertex(pathway.getToVertex()),
        pathway.getName().toString(Locale.ROOT),
        DISTANCE_FORMAT.format(pathway.getDistanceMeters()),
        summarizeDuration(pathway.traversalTime().orElse(null)),
        summarizeBoolean(pathway.isWheelchairAccessible())
      );
      default -> throw new NotImplementedException(
        "No summary for edge " + e.getClass().getSimpleName()
      );
    };
  }

  static String summarizeVertex(Vertex v) {
    var buf = new StringBuilder();

    var coord = String.format("(%s,%s)".formatted(format(v.getLat()), format(v.getLon())));
    buf.append(coord);
    if (v instanceof TransitStopVertex tsv) {
      buf.append("[%s]".formatted(tsv.getId()));
    }
    if (v instanceof VehicleParkingEntranceVertex pev) {
      buf.append("[%s]".formatted(pev.getLabel()));
    }

    if (!v.areaStops().isEmpty()) {
      var ids = v
        .areaStops()
        .stream()
        .map(FeedScopedId::toString)
        .sorted()
        .collect(Collectors.joining(","));
      buf.append("[areaStops=").append(ids).append("]");
    }

    return buf.toString();
  }

  private static String format(double value) {
    var s = DECIMAL_FORMAT.format(value);
    return "-0".equals(s) ? "0" : s;
  }

  /// Lists the traverse modes for which the edge is marked as no-thru-traffic, e.g. `"
  /// noThru=WALK,CAR"`. Returns an empty string if the edge is not restricted for any mode.
  private static String summarizeNoThru(StreetEdge e) {
    var modes = new ArrayList<String>();
    if (e.isWalkNoThruTraffic()) {
      modes.add("WALK");
    }
    if (e.isBicycleNoThruTraffic()) {
      modes.add("BICYCLE");
    }
    if (e.isMotorVehicleNoThruTraffic()) {
      modes.add("CAR");
    }
    return modes.isEmpty() ? "" : " noThru=" + String.join(",", modes);
  }

  /// The duration in seconds, e.g. `" 30s"`, or an empty string if it is unknown.
  private static String summarizeDuration(@Nullable Duration duration) {
    return duration == null ? "" : " " + duration.toSeconds() + "s";
  }

  private static String summarizeBoolean(boolean b) {
    if (b) {
      return "✅";
    } else {
      return "❌";
    }
  }
}
