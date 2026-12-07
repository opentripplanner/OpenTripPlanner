package org.opentripplanner.street.linking;

import static org.opentripplanner.street.linking.LinkingDirection.BIDIRECTIONAL;

import java.util.List;
import java.util.Set;
import org.opentripplanner.core.model.i18n.LocalizedString;
import org.opentripplanner.service.vehiclerental.GeofencingZoneService;
import org.opentripplanner.street.api.linking.GraphBuildLinker;
import org.opentripplanner.street.geometry.GeometryUtils;
import org.opentripplanner.street.graph.Graph;
import org.opentripplanner.street.model.StreetTraversalPermission;
import org.opentripplanner.street.model.edge.AreaGroup;
import org.opentripplanner.street.model.edge.Edge;
import org.opentripplanner.street.model.edge.StreetEdge;
import org.opentripplanner.street.model.edge.StreetEdgeBuilder;
import org.opentripplanner.street.model.edge.StreetStationCentroidLink;
import org.opentripplanner.street.model.edge.StreetTransitEntranceLink;
import org.opentripplanner.street.model.edge.StreetTransitStopLink;
import org.opentripplanner.street.model.edge.StreetVehicleParkingLink;
import org.opentripplanner.street.model.vertex.IntersectionVertex;
import org.opentripplanner.street.model.vertex.OsmBoardingLocationVertex;
import org.opentripplanner.street.model.vertex.StationCentroidVertex;
import org.opentripplanner.street.model.vertex.StreetVertex;
import org.opentripplanner.street.model.vertex.TransitEntranceVertex;
import org.opentripplanner.street.model.vertex.TransitStopVertex;
import org.opentripplanner.street.model.vertex.VehicleParkingEntranceVertex;
import org.opentripplanner.street.search.TraverseMode;
import org.opentripplanner.street.search.TraverseModeSet;

/// [GraphBuildLinker] backed by a [VertexLinker]. All links are permanent and bidirectional.
public class DefaultGraphBuildLinker implements GraphBuildLinker {

  private static final TraverseModeSet WALK = new TraverseModeSet(TraverseMode.WALK);
  private static final TraverseModeSet CAR = new TraverseModeSet(TraverseMode.CAR);
  private static final LocalizedString PLATFORM_NAME = new LocalizedString("name.platform");

  private final VertexLinker linker;

  /// Geofencing zones are registered at runtime by the vehicle-rental updater, so this build-phase
  /// linker uses an empty zone lookup.
  ///
  /// @param visibilityMode whether visibility edges are computed when adding vertices to areas
  /// @param maxAreaNodes   areas with more nodes than this don't get visibility edges
  /// @param linkFlex       whether split vertices inherit the flex area stops of the split edge
  public DefaultGraphBuildLinker(
    Graph graph,
    VisibilityMode visibilityMode,
    int maxAreaNodes,
    boolean linkFlex
  ) {
    this.linker = new VertexLinker(
      graph,
      GeofencingZoneService.EMPTY,
      visibilityMode,
      maxAreaNodes,
      linkFlex
    );
  }

  @Override
  public void linkTransitStop(TransitStopVertex stop) {
    linker.linkVertexPermanently(stop, WALK, BIDIRECTIONAL, (v, streetVertex) ->
      transitStopLinks(stop, streetVertex)
    );
  }

  @Override
  public void linkTransitStopForWalkAndCar(TransitStopVertex stop) {
    linker.linkVertexPermanently(stop, WALK, BIDIRECTIONAL, (v, streetVertex) -> {
      var links = transitStopLinks(stop, streetVertex);
      if (!streetVertex.isConnectedToDriveableEdge()) {
        linker.linkVertexPermanently(stop, CAR, BIDIRECTIONAL, (v2, drivableVertex) ->
          transitStopLinks(stop, drivableVertex)
        );
      }
      return links;
    });
  }

  @Override
  public void linkTransitEntrance(TransitEntranceVertex entrance) {
    linker.linkVertexPermanently(entrance, WALK, BIDIRECTIONAL, (v, streetVertex) ->
      List.of(
        StreetTransitEntranceLink.createStreetTransitEntranceLink(entrance, streetVertex),
        StreetTransitEntranceLink.createStreetTransitEntranceLink(streetVertex, entrance)
      )
    );
  }

  @Override
  public void linkStationCentroid(StationCentroidVertex centroid) {
    linker.linkVertexPermanently(centroid, WALK, BIDIRECTIONAL, (v, streetVertex) ->
      List.of(
        StreetStationCentroidLink.createStreetStationLink(centroid, streetVertex),
        StreetStationCentroidLink.createStreetStationLink(streetVertex, centroid)
      )
    );
  }

  @Override
  public void linkVehicleParkingEntrance(VehicleParkingEntranceVertex entrance) {
    if (entrance.isWalkAccessible()) {
      linker.linkVertexPermanently(entrance, WALK, BIDIRECTIONAL, (v, streetVertex) ->
        vehicleParkingLinks(entrance, streetVertex)
      );
    }
    if (entrance.isCarAccessible()) {
      linker.linkVertexPermanently(entrance, CAR, BIDIRECTIONAL, (v, streetVertex) ->
        vehicleParkingLinks(entrance, streetVertex)
      );
    }
  }

  @Override
  public void linkBoardingLocation(OsmBoardingLocationVertex boardingLocation) {
    linker.linkVertexPermanently(boardingLocation, WALK, BIDIRECTIONAL, (v, streetVertex) ->
      boardingLocation == streetVertex
        ? List.of()
        : List.of(
            platformConnector(boardingLocation, streetVertex),
            platformConnector(streetVertex, boardingLocation)
          )
    );
  }

  @Override
  public Set<StreetVertex> linkToPlatformEdges(
    OsmBoardingLocationVertex boardingLocation,
    Set<StreetEdge> platformEdges
  ) {
    return linker.linkToSpecificStreetEdgesPermanently(
      boardingLocation,
      WALK,
      BIDIRECTIONAL,
      platformEdges
    );
  }

  @Override
  public void linkToPlatformArea(IntersectionVertex vertex, AreaGroup areaGroup) {
    linker.addPermanentAreaVertex(vertex, areaGroup);
  }

  @Deprecated
  @Override
  public VertexLinker vertexLinker() {
    return linker;
  }

  private static List<Edge> transitStopLinks(TransitStopVertex stop, StreetVertex streetVertex) {
    return List.of(
      StreetTransitStopLink.createStreetTransitStopLink(stop, streetVertex),
      StreetTransitStopLink.createStreetTransitStopLink(streetVertex, stop)
    );
  }

  private static List<Edge> vehicleParkingLinks(
    VehicleParkingEntranceVertex entrance,
    StreetVertex streetVertex
  ) {
    return List.of(
      StreetVehicleParkingLink.createStreetVehicleParkingLink(entrance, streetVertex),
      StreetVehicleParkingLink.createStreetVehicleParkingLink(streetVertex, entrance)
    );
  }

  /// A walkable and bikeable edge of the real distance between a boarding location and the street
  /// network.
  private static StreetEdge platformConnector(StreetVertex from, StreetVertex to) {
    var line = GeometryUtils.makeLineString(List.of(from.getCoordinate(), to.getCoordinate()));
    return new StreetEdgeBuilder<>()
      .withFromVertex(from)
      .withToVertex(to)
      .withGeometry(line)
      .withName(PLATFORM_NAME)
      .withMeterLength(GeometryUtils.sumDistances(line))
      .withBack(false)
      .withPermission(StreetTraversalPermission.PEDESTRIAN_AND_BICYCLE)
      .withWalkSafetyFactor(1f)
      .withBicycleSafetyFactor(1f)
      .withWheelchairAccessible(true)
      .buildAndConnect();
  }
}
