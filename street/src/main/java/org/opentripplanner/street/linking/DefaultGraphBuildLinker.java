package org.opentripplanner.street.linking;

import static org.opentripplanner.street.linking.LinkingDirection.BIDIRECTIONAL;

import com.carrotsearch.hppc.ObjectDoubleHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;
import org.opentripplanner.core.model.i18n.LocalizedString;
import org.opentripplanner.service.vehiclerental.GeofencingZoneService;
import org.opentripplanner.street.api.linking.GraphBuildLinker;
import org.opentripplanner.street.geometry.GeometryUtils;
import org.opentripplanner.street.graph.Graph;
import org.opentripplanner.street.model.StreetTraversalPermission;
import org.opentripplanner.street.model.edge.AreaGroup;
import org.opentripplanner.street.model.edge.Edge;
import org.opentripplanner.street.model.edge.SplitStreetEdge;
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
import org.opentripplanner.street.service.osminfo.OsmInfoGraphBuildService;

/// [GraphBuildLinker] backed by a [VertexLinker]. All links are permanent and bidirectional.
///
/// The level of street edges comes from [OsmInfoGraphBuildService]. Linking splits street edges, and
/// the halves are new edges the service doesn't know, so their level is kept here instead. This
/// linker doesn't write to the repository, which belongs to the OSM import.
public class DefaultGraphBuildLinker implements GraphBuildLinker {

  private static final TraverseModeSet WALK = new TraverseModeSet(TraverseMode.WALK);
  private static final TraverseModeSet CAR = new TraverseModeSet(TraverseMode.CAR);
  private static final LocalizedString PLATFORM_NAME = new LocalizedString("name.platform");

  private final VertexLinker linker;
  private final OsmInfoGraphBuildService osmInfo;
  private final ObjectDoubleHashMap<Edge> levelsOfSplitEdges = new ObjectDoubleHashMap<>();

  /// Geofencing zones are only known at runtime, so linking during the graph build doesn't take
  /// them into account.
  ///
  /// @param osmInfo        provides the level of the street edges
  /// @param visibilityMode whether visibility edges are computed when adding vertices to areas
  /// @param maxAreaNodes   areas with more nodes than this don't get visibility edges
  /// @param linkFlex       whether split vertices inherit the flex area stops of the split edge
  public DefaultGraphBuildLinker(
    Graph graph,
    OsmInfoGraphBuildService osmInfo,
    VisibilityMode visibilityMode,
    int maxAreaNodes,
    boolean linkFlex
  ) {
    this.osmInfo = Objects.requireNonNull(osmInfo);
    this.linker = new VertexLinker(
      graph,
      GeofencingZoneService.EMPTY,
      visibilityMode,
      maxAreaNodes,
      linkFlex,
      this::keepLevelOfSplitEdge
    );
  }

  @Override
  public void linkTransitStop(TransitStopVertex stop, double level) {
    linker.linkVertexPermanently(stop, WALK, onLevel(level), (v, streetVertex) ->
      transitStopLinks(stop, streetVertex)
    );
  }

  @Override
  public void linkTransitStopForWalkAndCar(TransitStopVertex stop, double level) {
    linker.linkVertexPermanently(stop, WALK, onLevel(level), (v, streetVertex) -> {
      var links = transitStopLinks(stop, streetVertex);
      if (!streetVertex.isConnectedToDriveableEdge()) {
        linker.linkVertexPermanently(stop, CAR, onLevel(level), (v2, drivable) ->
          transitStopLinks(stop, drivable)
        );
      }
      return links;
    });
  }

  @Override
  public void linkTransitEntrance(TransitEntranceVertex entrance, double level) {
    linker.linkVertexPermanently(entrance, WALK, onLevel(level), (v, streetVertex) ->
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

  /// The street edges on the given level.
  private Predicate<StreetEdge> onLevel(double level) {
    return edge -> level(edge) == level;
  }

  private double level(StreetEdge edge) {
    int index = levelsOfSplitEdges.indexOf(edge);
    return levelsOfSplitEdges.indexExists(index)
      ? levelsOfSplitEdges.indexGet(index)
      : osmInfo.findLevel(edge);
  }

  /// Carry the level of a split edge over to its halves. Like the repository, only levels other
  /// than 0 are kept.
  private void keepLevelOfSplitEdge(StreetEdge original, SplitStreetEdge halves) {
    double level = level(original);
    // The original edge is removed from the graph and won't be linked to again.
    levelsOfSplitEdges.remove(original);
    if (level != 0) {
      halves.forEach(half -> levelsOfSplitEdges.put(half, level));
    }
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
