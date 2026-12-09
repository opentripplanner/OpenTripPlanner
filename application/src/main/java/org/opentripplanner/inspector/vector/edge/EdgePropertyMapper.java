package org.opentripplanner.inspector.vector.edge;

import static org.opentripplanner.inspector.vector.KeyValue.kv;
import static org.opentripplanner.street.model.StreetTraversalPermission.BICYCLE;
import static org.opentripplanner.street.search.TraverseMode.WALK;
import static org.opentripplanner.utils.lang.DoubleUtils.roundTo2Decimals;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import org.opentripplanner.apis.support.mapping.PropertyMapper;
import org.opentripplanner.inspector.vector.KeyValue;
import org.opentripplanner.street.model.StreetTraversalPermission;
import org.opentripplanner.street.model.edge.Edge;
import org.opentripplanner.street.model.edge.ElevatorAlightEdge;
import org.opentripplanner.street.model.edge.ElevatorBoardEdge;
import org.opentripplanner.street.model.edge.ElevatorHopEdge;
import org.opentripplanner.street.model.edge.EscalatorEdge;
import org.opentripplanner.street.model.edge.PathwayEdge;
import org.opentripplanner.street.model.edge.PathwayEscalatorEdge;
import org.opentripplanner.street.model.edge.StreetEdge;
import org.opentripplanner.street.model.vertex.OsmVertex;
import org.opentripplanner.street.service.streetdetails.StreetDetailsService;
import org.opentripplanner.street.service.streetdetails.model.InclinedEdgeLevelInfo;
import org.opentripplanner.street.service.streetdetails.model.Level;
import org.opentripplanner.transit.elevatorstatus.ElevatorStatusService;
import org.opentripplanner.utils.collection.ListUtils;

public class EdgePropertyMapper extends PropertyMapper<Edge> {

  private final StreetDetailsService streetDetailsService;
  private final ElevatorStatusService elevatorStatusService;

  public EdgePropertyMapper(
    StreetDetailsService streetDetailsService,
    ElevatorStatusService elevatorStatusService
  ) {
    this.streetDetailsService = streetDetailsService;
    this.elevatorStatusService = elevatorStatusService;
  }

  @Override
  protected Collection<KeyValue> map(Edge input) {
    var baseProps = List.of(kv("class", input.getClass().getSimpleName()));
    List<KeyValue> properties = switch (input) {
      case StreetEdge e -> mapStreetEdge(e);
      case EscalatorEdge e -> mapEscalatorEdge(e);
      case ElevatorHopEdge e -> mapElevatorHopEdge(e);
      case ElevatorBoardEdge e -> List.of(
        kv(
          "levelValue",
          streetDetailsService
            .findHorizontalEdgeLevelInfo(e)
            .map(l -> l.level())
            .orElse(null)
        ),
        kv(
          "levelName",
          streetDetailsService
            .findHorizontalEdgeLevelInfo(e)
            .map(l -> l.name())
            .orElse(null)
        ),
        kv("fromVertexLabel", e.getFromVertex().getLabel().toString()),
        kv("toVertexLabel", e.getToVertex().getLabel().toString())
      );
      case ElevatorAlightEdge e -> List.of(
        kv("fromVertexLabel", e.getFromVertex().getLabel().toString()),
        kv("toVertexLabel", e.getToVertex().getLabel().toString())
      );
      case PathwayEdge e -> List.of(
        kv("name", e.getName()),
        kv("traversalTime", e.traversalTime()),
        kv("distance", e.getDistanceMeters()),
        kv("stairCount", e.getStairCount()),
        kv("signpostedAs", e.signpostedAs()),
        kv("stairs", e.isStairs())
      );
      case PathwayEscalatorEdge e -> List.of(
        kv("name", e.getName()),
        kv("distance", e.getDistanceMeters()),
        kv("duration", e.getDuration().map(Duration::toString).orElse(null)),
        kv("signpostedAs", e.signpostedAs())
      );
      default -> List.of();
    };
    return ListUtils.combine(baseProps, properties);
  }

  /**
   * The status is only added for an elevator with an id: the status is reported by id, so an
   * elevator without one is always in service. It is the committed status of the request's
   * snapshot, which may lag shortly behind the status on the edge.
   */
  private List<KeyValue> mapElevatorHopEdge(ElevatorHopEdge e) {
    var props = new ArrayList<>(
      Arrays.asList(
        kv("permission", e.getPermission()),
        kv("levels", e.getLevels()),
        kv("wheelchairAccessible", e.isWheelchairAccessible()),
        kv("travelTime", e.getTravelTime().map(Duration::toString).orElse(null)),
        kv("fromVertexLabel", e.getFromVertex().getLabel().toString()),
        kv("toVertexLabel", e.getToVertex().getLabel().toString())
      )
    );
    e.id().ifPresent(id -> {
      props.add(kv("elevatorId", id));
      props.add(kv("outOfService", elevatorStatusService.isOutOfService(id)));
    });
    return props;
  }

  private List<KeyValue> mapEscalatorEdge(EscalatorEdge ee) {
    var props = new ArrayList<>(
      Arrays.asList(
        kv("distance", ee.getDistanceMeters()),
        kv("duration", ee.getDuration().map(Duration::toString).orElse(null)),
        kv("fromVertexLabel", ee.getFromVertex().getLabel().toString()),
        kv("toVertexLabel", ee.getToVertex().getLabel().toString())
      )
    );
    var inclinedEdgeLevelInfoOptional = streetDetailsService.findInclinedEdgeLevelInfo(ee);
    if (inclinedEdgeLevelInfoOptional.isPresent()) {
      addLevelInfo(props, ee, inclinedEdgeLevelInfoOptional.get());
    }
    return props;
  }

  private List<KeyValue> mapStreetEdge(StreetEdge se) {
    var props = new ArrayList<>(
      Arrays.asList(
        kv("permission", streetPermissionAsString(se.getPermission())),
        kv("noThruTraffic", noThruTrafficAsString(se)),
        kv("wheelchairAccessible", se.isWheelchairAccessible()),
        kv("maximumSlope", roundTo2Decimals(se.getMaxSlope())),
        kv("fromVertexLabel", se.getFromVertex().getLabel().toString()),
        kv("toVertexLabel", se.getToVertex().getLabel().toString())
      )
    );
    if (se.getPermission().allows(BICYCLE)) {
      props.add(kv("bicycleSafetyFactor", roundTo2Decimals(se.getBicycleSafetyFactor())));
    }
    if (se.getPermission().allows(WALK)) {
      props.add(kv("walkSafetyFactor", roundTo2Decimals(se.getWalkSafetyFactor())));
    }
    if (se.nameIsDerived()) {
      props.addFirst(kv("name", "%s (generated)".formatted(se.getName().toString())));
    } else {
      props.addFirst(kv("name", se.getName().toString()));
    }
    if (se.isStairs()) {
      props.add(kv("isStairs", true));
      var inclinedEdgeLevelInfoOptional = streetDetailsService.findInclinedEdgeLevelInfo(se);
      if (inclinedEdgeLevelInfoOptional.isPresent()) {
        addLevelInfo(props, se, inclinedEdgeLevelInfoOptional.get());
      }
    }
    return props;
  }

  private void addLevelInfo(
    ArrayList<KeyValue> props,
    Edge edge,
    InclinedEdgeLevelInfo inclinedEdgeLevelInfo
  ) {
    String lowerVertexLabel = edge.getToVertex().getLabel().toString();
    String upperVertexLabel = edge.getFromVertex().getLabel().toString();
    if (
      edge.getFromVertex() instanceof OsmVertex fromVertex &&
      fromVertex.nodeId() == inclinedEdgeLevelInfo.lowerVertexInfo().osmNodeId()
    ) {
      lowerVertexLabel = edge.getFromVertex().getLabel().toString();
      upperVertexLabel = edge.getToVertex().getLabel().toString();
    }

    props.add(kv("lowerVertexLabel", lowerVertexLabel));
    Level lowerLevel = inclinedEdgeLevelInfo.lowerVertexInfo().level();
    if (lowerLevel != null) {
      props.add(kv("lowerLevelValue", lowerLevel.level()));
      props.add(kv("lowerLevelName", lowerLevel.name()));
    }

    props.add(kv("upperVertexLabel", upperVertexLabel));
    Level upperLevel = inclinedEdgeLevelInfo.upperVertexInfo().level();
    if (upperLevel != null) {
      props.add(kv("upperLevelValue", upperLevel.level()));
      props.add(kv("upperLevelName", upperLevel.name()));
    }
  }

  public static String streetPermissionAsString(StreetTraversalPermission permission) {
    return permission.name().replace("_AND_", " ");
  }

  private static String noThruTrafficAsString(StreetEdge se) {
    var noThruPermission = StreetTraversalPermission.NONE;
    if (se.isWalkNoThruTraffic()) {
      noThruPermission = noThruPermission.add(StreetTraversalPermission.PEDESTRIAN);
    }
    if (se.isBicycleNoThruTraffic()) {
      noThruPermission = noThruPermission.add(BICYCLE);
    }
    if (se.isMotorVehicleNoThruTraffic()) {
      noThruPermission = noThruPermission.add(StreetTraversalPermission.CAR);
    }
    return streetPermissionAsString(noThruPermission);
  }
}
