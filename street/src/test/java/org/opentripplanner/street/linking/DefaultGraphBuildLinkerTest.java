package org.opentripplanner.street.linking;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.opentripplanner.street.model.StreetModelFactory.intersectionVertex;
import static org.opentripplanner.street.model.StreetModelFactory.streetEdge;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.locationtech.jts.geom.Coordinate;
import org.opentripplanner.core.model.i18n.I18NString;
import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.service.vehicleparking.model.VehicleParking.VehicleParkingEntranceCreator;
import org.opentripplanner.street.geometry.SphericalDistanceLibrary;
import org.opentripplanner.street.geometry.WgsCoordinate;
import org.opentripplanner.street.graph.Graph;
import org.opentripplanner.street.model.StreetConstants;
import org.opentripplanner.street.model.StreetModelFactory;
import org.opentripplanner.street.model.StreetTraversalPermission;
import org.opentripplanner.street.model.edge.Edge;
import org.opentripplanner.street.model.edge.StreetEdge;
import org.opentripplanner.street.model.edge.StreetStationCentroidLink;
import org.opentripplanner.street.model.edge.StreetTransitEntranceLink;
import org.opentripplanner.street.model.edge.StreetVehicleParkingLink;
import org.opentripplanner.street.model.vertex.IntersectionVertex;
import org.opentripplanner.street.model.vertex.OsmBoardingLocationVertex;
import org.opentripplanner.street.model.vertex.StationCentroidVertex;
import org.opentripplanner.street.model.vertex.StreetVertex;
import org.opentripplanner.street.model.vertex.VehicleParkingEntranceVertex;
import org.opentripplanner.street.model.vertex.Vertex;

/// The street network is a footway and, about 55 meters north of it, a car-only road. Vertices are
/// linked from a point about 11 meters north of the middle of the footway.
class DefaultGraphBuildLinkerTest {

  private static final double LAT = 0.0001;
  private static final double LON = 0.001;
  private static final double CAR_ROAD_LAT = 0.0005;

  private final Graph graph = new Graph();
  private final IntersectionVertex footwayStart = intersectionVertex(0, 0);
  private final IntersectionVertex footwayEnd = intersectionVertex(0, 0.002);
  private final IntersectionVertex roadStart = intersectionVertex(CAR_ROAD_LAT, 0);
  private final IntersectionVertex roadEnd = intersectionVertex(CAR_ROAD_LAT, 0.002);
  private final StreetEdge footway;
  private final DefaultGraphBuildLinker subject;

  DefaultGraphBuildLinkerTest() {
    List.of(footwayStart, footwayEnd, roadStart, roadEnd).forEach(graph::addVertex);
    footway = street(footwayStart, footwayEnd, StreetTraversalPermission.PEDESTRIAN);
    street(footwayEnd, footwayStart, StreetTraversalPermission.PEDESTRIAN);
    street(roadStart, roadEnd, StreetTraversalPermission.CAR);
    street(roadEnd, roadStart, StreetTraversalPermission.CAR);
    graph.index();
    subject = new DefaultGraphBuildLinker(
      graph,
      VisibilityMode.COMPUTE_AREA_VISIBILITY_LINES,
      StreetConstants.DEFAULT_MAX_AREA_NODES,
      false
    );
  }

  @Test
  void linkTransitStopToWalkableEdgeOnly() {
    var stop = StreetModelFactory.transitStopVertex(1, new Coordinate(LON, LAT));
    graph.addVertex(stop);

    subject.linkTransitStop(stop);

    assertTrue(stop.isLinkedToWalkableEdge());
    assertFalse(stop.isLinkedToDrivableEdge());
  }

  @Test
  void linkTransitStopForWalkAndCar() {
    var stop = StreetModelFactory.transitStopVertex(1, new Coordinate(LON, LAT));
    graph.addVertex(stop);

    subject.linkTransitStopForWalkAndCar(stop);

    assertTrue(stop.isLinkedToWalkableEdge());
    assertTrue(stop.isLinkedToDrivableEdge());
  }

  @Test
  void linkTransitEntrance() {
    var entrance = StreetModelFactory.transitEntranceVertex("entrance", LAT, LON);
    graph.addVertex(entrance);

    subject.linkTransitEntrance(entrance);

    assertThat(linkedStreetPermissions(entrance, StreetTransitEntranceLink.class)).containsExactly(
      StreetTraversalPermission.PEDESTRIAN
    );
  }

  @Test
  void linkStationCentroid() {
    var centroid = new StationCentroidVertex(
      new FeedScopedId("F", "station"),
      I18NString.of("station"),
      new WgsCoordinate(LAT, LON)
    );
    graph.addVertex(centroid);

    subject.linkStationCentroid(centroid);

    assertThat(linkedStreetPermissions(centroid, StreetStationCentroidLink.class)).containsExactly(
      StreetTraversalPermission.PEDESTRIAN
    );
  }

  @Test
  void linkWalkAccessibleVehicleParkingEntrance() {
    var entrance = vehicleParkingEntrance(true, false);

    subject.linkVehicleParkingEntrance(entrance);

    assertThat(linkedStreetPermissions(entrance, StreetVehicleParkingLink.class)).containsExactly(
      StreetTraversalPermission.PEDESTRIAN
    );
  }

  @Test
  void linkCarAccessibleVehicleParkingEntrance() {
    var entrance = vehicleParkingEntrance(false, true);

    subject.linkVehicleParkingEntrance(entrance);

    assertThat(linkedStreetPermissions(entrance, StreetVehicleParkingLink.class)).containsExactly(
      StreetTraversalPermission.CAR
    );
  }

  @Test
  void linkWalkAndCarAccessibleVehicleParkingEntrance() {
    var entrance = vehicleParkingEntrance(true, true);

    subject.linkVehicleParkingEntrance(entrance);

    assertThat(linkedStreetPermissions(entrance, StreetVehicleParkingLink.class)).containsExactly(
      StreetTraversalPermission.PEDESTRIAN,
      StreetTraversalPermission.CAR
    );
  }

  @Test
  void linkBoardingLocationWithPlatformConnectors() {
    var boardingLocation = boardingLocation();

    subject.linkBoardingLocation(boardingLocation);

    assertTrue(boardingLocation.isConnectedToStreetNetwork());
    // The footway is split once per direction, so there is a connector to each split vertex.
    var connectors = boardingLocation.getOutgoingStreetEdges();
    assertThat(connectors).hasSize(2);
    assertThat(boardingLocation.getIncomingStreetEdges()).hasSize(2);
    for (var connector : connectors) {
      assertThat(connector.getPermission()).isEqualTo(
        StreetTraversalPermission.PEDESTRIAN_AND_BICYCLE
      );
      assertThat(connector.getDistanceMeters())
        .isWithin(0.01)
        .of(
          SphericalDistanceLibrary.distance(
            boardingLocation.getCoordinate(),
            connector.getToVertex().getCoordinate()
          )
        );
    }
  }

  @Test
  void linkToPlatformEdgesOnlySplitsThem() {
    var boardingLocation = boardingLocation();

    Set<StreetVertex> attachmentPoints = subject.linkToPlatformEdges(
      boardingLocation,
      Set.of(footway)
    );

    assertThat(attachmentPoints).isNotEmpty();
    for (var vertex : attachmentPoints) {
      assertThat(vertex.getLat()).isWithin(1e-9).of(0);
      assertThat(vertex.getLon()).isWithin(1e-9).of(LON);
    }
    assertThat(boardingLocation.getOutgoing()).isEmpty();
    assertThat(boardingLocation.getIncoming()).isEmpty();
  }

  @Test
  void linkToPlatformArea() {
    var v0 = intersectionVertex(1, 1);
    var v1 = intersectionVertex(1, 1.001);
    var v2 = intersectionVertex(1.001, 1.001);
    var v3 = intersectionVertex(1.001, 1);
    List.of(v0, v1, v2, v3).forEach(graph::addVertex);
    var areaGroup = StreetModelFactory.areaGroup(v0, v1, v2, v3)
      .withVisibilityVertices(v0, v2)
      .build();
    var vertex = intersectionVertex(1.0005, 1.0005);

    subject.linkToPlatformArea(vertex, areaGroup);

    assertThat(vertex.getOutgoing().stream().map(Edge::getToVertex).toList()).containsExactly(
      v0,
      v2
    );
  }

  private static StreetEdge street(
    StreetVertex from,
    StreetVertex to,
    StreetTraversalPermission permission
  ) {
    var meters = SphericalDistanceLibrary.distance(from.getCoordinate(), to.getCoordinate());
    return streetEdge(from, to, meters, permission);
  }

  private OsmBoardingLocationVertex boardingLocation() {
    var boardingLocation = new OsmBoardingLocationVertex(
      "boarding-location",
      LON,
      LAT,
      null,
      Set.of("1")
    );
    graph.addVertex(boardingLocation);
    return boardingLocation;
  }

  private VehicleParkingEntranceVertex vehicleParkingEntrance(
    boolean walkAccessible,
    boolean carAccessible
  ) {
    VehicleParkingEntranceCreator entrance = builder ->
      builder
        .entranceId(new FeedScopedId("F", "entrance"))
        .name(I18NString.of("entrance"))
        .coordinate(new WgsCoordinate(LAT, LON))
        .walkAccessible(walkAccessible)
        .carAccessible(carAccessible);
    var parking = StreetModelFactory.vehicleParking().entrance(entrance).build();
    var vertex = new VehicleParkingEntranceVertex(parking.getEntrances().getFirst());
    graph.addVertex(vertex);
    return vertex;
  }

  /// The permissions of the streets the vertex is linked to, asserting that all its outgoing edges
  /// are links of the given type.
  private static List<StreetTraversalPermission> linkedStreetPermissions(
    Vertex vertex,
    Class<? extends Edge> linkType
  ) {
    return vertex
      .getOutgoing()
      .stream()
      .peek(e -> assertThat(e).isInstanceOf(linkType))
      .map(Edge::getToVertex)
      .flatMap(v -> v.getOutgoingStreetEdges().stream())
      .map(StreetEdge::getPermission)
      .distinct()
      .toList();
  }
}
