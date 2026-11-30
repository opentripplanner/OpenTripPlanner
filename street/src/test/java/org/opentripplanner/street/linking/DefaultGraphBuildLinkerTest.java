package org.opentripplanner.street.linking;

import static com.google.common.truth.Truth.assertThat;
import static org.opentripplanner.street.model.StreetModelFactory.intersectionVertex;
import static org.opentripplanner.street.model.StreetModelFactory.streetEdge;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.locationtech.jts.geom.Coordinate;
import org.opentripplanner.core.model.i18n.I18NString;
import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.service.vehicleparking.model.VehicleParking.VehicleParkingEntranceCreator;
import org.opentripplanner.street.geometry.GeometryUtils;
import org.opentripplanner.street.geometry.SphericalDistanceLibrary;
import org.opentripplanner.street.geometry.WgsCoordinate;
import org.opentripplanner.street.graph.Graph;
import org.opentripplanner.street.graph.summary.GraphSummarizer;
import org.opentripplanner.street.model.StreetConstants;
import org.opentripplanner.street.model.StreetModelFactory;
import org.opentripplanner.street.model.StreetTraversalPermission;
import org.opentripplanner.street.model.edge.AreaEdgeBuilder;
import org.opentripplanner.street.model.edge.AreaGroup;
import org.opentripplanner.street.model.edge.StreetEdge;
import org.opentripplanner.street.model.vertex.IntersectionVertex;
import org.opentripplanner.street.model.vertex.OsmBoardingLocationVertex;
import org.opentripplanner.street.model.vertex.StationCentroidVertex;
import org.opentripplanner.street.model.vertex.StreetVertex;
import org.opentripplanner.street.model.vertex.TransitStopVertex;
import org.opentripplanner.street.model.vertex.VehicleParkingEntranceVertex;
import org.opentripplanner.street.model.vertex.Vertex;
import org.opentripplanner.street.service.osminfo.internal.DefaultOsmInfoGraphBuildRepository;
import org.opentripplanner.street.service.osminfo.internal.DefaultOsmInfoGraphBuildService;

/// The street network is a footway at ground level, an underground footway at level -1 about 33
/// meters south of it, and a car-only road about 55 meters north of it. Unless stated otherwise,
/// vertices are linked from a point about 11 meters north of the middle of the ground footway.
class DefaultGraphBuildLinkerTest {

  private static final double LAT = 0.0001;
  private static final double LON = 0.001;
  private static final double CAR_ROAD_LAT = 0.0005;
  private static final double TUNNEL_LAT = -0.0003;
  private static final double TUNNEL_LEVEL = -1;

  private final Graph graph = new Graph();
  private final IntersectionVertex footwayStart = intersectionVertex(0, 0);
  private final IntersectionVertex footwayEnd = intersectionVertex(0, 0.002);
  private final IntersectionVertex roadStart = intersectionVertex(CAR_ROAD_LAT, 0);
  private final IntersectionVertex roadEnd = intersectionVertex(CAR_ROAD_LAT, 0.002);
  private final IntersectionVertex tunnelStart = intersectionVertex(TUNNEL_LAT, 0);
  private final IntersectionVertex tunnelEnd = intersectionVertex(TUNNEL_LAT, 0.002);
  private final StreetEdge footway;
  private final DefaultGraphBuildLinker subject;
  private final GraphSummarizer summarizer = new GraphSummarizer(graph);

  DefaultGraphBuildLinkerTest() {
    List.of(footwayStart, footwayEnd, roadStart, roadEnd, tunnelStart, tunnelEnd).forEach(
      graph::addVertex
    );
    footway = street(footwayStart, footwayEnd, StreetTraversalPermission.PEDESTRIAN);
    street(footwayEnd, footwayStart, StreetTraversalPermission.PEDESTRIAN);
    street(roadStart, roadEnd, StreetTraversalPermission.CAR);
    street(roadEnd, roadStart, StreetTraversalPermission.CAR);
    var osmInfo = new DefaultOsmInfoGraphBuildRepository();
    osmInfo.addLevel(
      street(tunnelStart, tunnelEnd, StreetTraversalPermission.PEDESTRIAN),
      TUNNEL_LEVEL
    );
    osmInfo.addLevel(
      street(tunnelEnd, tunnelStart, StreetTraversalPermission.PEDESTRIAN),
      TUNNEL_LEVEL
    );
    graph.index();
    subject = new DefaultGraphBuildLinker(
      graph,
      new DefaultOsmInfoGraphBuildService(osmInfo),
      VisibilityMode.COMPUTE_AREA_VISIBILITY_LINES,
      StreetConstants.DEFAULT_MAX_AREA_NODES,
      false
    );
  }

  @Test
  void linkTransitStopToWalkableEdgeOnly() {
    var stop = StreetModelFactory.transitStopVertex(1, new Coordinate(LON, LAT));
    graph.addVertex(stop);

    subject.linkTransitStop(stop, 0);

    // The footway is split once per direction, so there are two split vertices at the same
    // coordinate, and the stop is linked to both of them.
    assertThat(summarizer.summarizeEdges()).containsExactly(
      "(-0.0003,0) → (-0.0003,0.002) PEDESTRIAN ♿✅",
      "(-0.0003,0.002) → (-0.0003,0) PEDESTRIAN ♿✅",
      "(0,0) → (0,0.001) PEDESTRIAN ♿✅",
      "(0,0.001) → (0,0) PEDESTRIAN ♿✅",
      "(0,0.001) → (0,0.002) PEDESTRIAN ♿✅",
      "(0,0.002) → (0,0.001) PEDESTRIAN ♿✅",
      "(0,0.001) linked to (0.0001,0.001)[street:1]",
      "(0,0.001) linked to (0.0001,0.001)[street:1]",
      "(0.0001,0.001)[street:1] linked to (0,0.001)",
      "(0.0001,0.001)[street:1] linked to (0,0.001)",
      "(0.0005,0) → (0.0005,0.002) CAR ♿✅",
      "(0.0005,0.002) → (0.0005,0) CAR ♿✅"
    );
  }

  @Test
  void linkTransitStopToEdgeOnSameLevel() {
    var stop = transitStop(1, LAT, LON);

    subject.linkTransitStop(stop, TUNNEL_LEVEL);

    assertThat(linkedLatitudes(stop)).containsExactly(TUNNEL_LAT);
  }

  @Test
  void stopAtGroundLevelIsNotLinkedToCloserTunnel() {
    // About 5 meters from the tunnel and 28 meters from the ground footway
    var stop = transitStop(1, -0.00025, LON);

    subject.linkTransitStop(stop, 0);

    assertThat(linkedLatitudes(stop)).containsExactly(0.0);
  }

  @Test
  void linkToNearestEdgeIfNoneIsOnTheSameLevel() {
    var stop = transitStop(1, LAT, LON);

    subject.linkTransitStop(stop, 3);

    assertThat(linkedLatitudes(stop)).containsExactly(0.0);
  }

  @Test
  void halvesOfSplitEdgeKeepTheirLevel() {
    var first = transitStop(1, LAT, 0.0008);
    var second = transitStop(2, LAT, 0.0012);

    subject.linkTransitStop(first, TUNNEL_LEVEL);
    subject.linkTransitStop(second, TUNNEL_LEVEL);

    // The second stop links to a half of the tunnel edge the first one split
    assertThat(linkedLatitudes(second)).containsExactly(TUNNEL_LAT);
  }

  @Test
  void linkToAreaEdgeOnSameLevel() {
    var graph = new Graph();
    var groundStart = intersectionVertex(0, 0);
    var groundEnd = intersectionVertex(0, 0.002);
    var areaStart = intersectionVertex(TUNNEL_LAT, 0);
    var areaEnd = intersectionVertex(TUNNEL_LAT, 0.002);
    List.of(groundStart, groundEnd, areaStart, areaEnd).forEach(graph::addVertex);
    street(groundStart, groundEnd, StreetTraversalPermission.PEDESTRIAN);
    street(groundEnd, groundStart, StreetTraversalPermission.PEDESTRIAN);
    var areaGroup = AreaGroup.of(null).build();
    areaEdge(areaStart, areaEnd, areaGroup);
    areaEdge(areaEnd, areaStart, areaGroup);
    graph.index();
    var osmInfo = new DefaultOsmInfoGraphBuildRepository();
    osmInfo.addLevel(areaGroup, TUNNEL_LEVEL);
    var linker = new DefaultGraphBuildLinker(
      graph,
      new DefaultOsmInfoGraphBuildService(osmInfo),
      VisibilityMode.TRAVERSE_AREA_EDGES,
      StreetConstants.DEFAULT_MAX_AREA_NODES,
      false
    );
    var first = StreetModelFactory.transitStopVertex(1, new Coordinate(0.0008, LAT));
    var second = StreetModelFactory.transitStopVertex(2, new Coordinate(0.0012, LAT));
    graph.addVertex(first);
    graph.addVertex(second);

    linker.linkTransitStop(first, TUNNEL_LEVEL);
    // The second stop links to a half of the area edge the first one split
    linker.linkTransitStop(second, TUNNEL_LEVEL);

    assertThat(linkedLatitudes(first)).containsExactly(TUNNEL_LAT);
    assertThat(linkedLatitudes(second)).containsExactly(TUNNEL_LAT);
  }

  @Test
  void linkTransitStopForWalkAndCarOnLevel() {
    var stop = transitStop(1, LAT, LON);

    subject.linkTransitStopForWalkAndCar(stop, TUNNEL_LEVEL);

    // The car road has no level, so the stop falls back to the nearest drivable edge
    assertThat(linkedLatitudes(stop)).containsExactly(TUNNEL_LAT, CAR_ROAD_LAT);
  }

  @Test
  void linkTransitStopForWalkAndCar() {
    var stop = StreetModelFactory.transitStopVertex(1, new Coordinate(LON, LAT));
    graph.addVertex(stop);

    subject.linkTransitStopForWalkAndCar(stop, 0);

    // The car road is linked once for every split vertex of the footway, so each car link exists
    // twice.
    assertThat(summarizer.summarizeEdges()).containsExactly(
      "(-0.0003,0) → (-0.0003,0.002) PEDESTRIAN ♿✅",
      "(-0.0003,0.002) → (-0.0003,0) PEDESTRIAN ♿✅",
      "(0,0) → (0,0.001) PEDESTRIAN ♿✅",
      "(0,0.001) → (0,0) PEDESTRIAN ♿✅",
      "(0,0.001) → (0,0.002) PEDESTRIAN ♿✅",
      "(0,0.002) → (0,0.001) PEDESTRIAN ♿✅",
      "(0,0.001) linked to (0.0001,0.001)[street:1]",
      "(0,0.001) linked to (0.0001,0.001)[street:1]",
      "(0.0001,0.001)[street:1] linked to (0,0.001)",
      "(0.0001,0.001)[street:1] linked to (0,0.001)",
      "(0.0005,0.001) linked to (0.0001,0.001)[street:1]",
      "(0.0005,0.001) linked to (0.0001,0.001)[street:1]",
      "(0.0005,0.001) linked to (0.0001,0.001)[street:1]",
      "(0.0005,0.001) linked to (0.0001,0.001)[street:1]",
      "(0.0001,0.001)[street:1] linked to (0.0005,0.001)",
      "(0.0001,0.001)[street:1] linked to (0.0005,0.001)",
      "(0.0001,0.001)[street:1] linked to (0.0005,0.001)",
      "(0.0001,0.001)[street:1] linked to (0.0005,0.001)",
      "(0.0005,0) → (0.0005,0.001) CAR ♿✅",
      "(0.0005,0.001) → (0.0005,0) CAR ♿✅",
      "(0.0005,0.001) → (0.0005,0.002) CAR ♿✅",
      "(0.0005,0.002) → (0.0005,0.001) CAR ♿✅"
    );
  }

  @Test
  void linkTransitEntrance() {
    var entrance = StreetModelFactory.transitEntranceVertex("entrance", LAT, LON);
    graph.addVertex(entrance);

    subject.linkTransitEntrance(entrance, 0);

    assertThat(summarizer.summarizeEdges()).containsExactly(
      "(-0.0003,0) → (-0.0003,0.002) PEDESTRIAN ♿✅",
      "(-0.0003,0.002) → (-0.0003,0) PEDESTRIAN ♿✅",
      "(0,0) → (0,0.001) PEDESTRIAN ♿✅",
      "(0,0.001) → (0,0) PEDESTRIAN ♿✅",
      "(0,0.001) → (0,0.002) PEDESTRIAN ♿✅",
      "(0,0.002) → (0,0.001) PEDESTRIAN ♿✅",
      "(0,0.001) linked to (0.0001,0.001)",
      "(0,0.001) linked to (0.0001,0.001)",
      "(0.0001,0.001) linked to (0,0.001)",
      "(0.0001,0.001) linked to (0,0.001)",
      "(0.0005,0) → (0.0005,0.002) CAR ♿✅",
      "(0.0005,0.002) → (0.0005,0) CAR ♿✅"
    );
  }

  @Test
  void linkTransitEntranceOnLevel() {
    var entrance = StreetModelFactory.transitEntranceVertex("entrance", LAT, LON);
    graph.addVertex(entrance);

    subject.linkTransitEntrance(entrance, TUNNEL_LEVEL);

    assertThat(linkedLatitudes(entrance)).containsExactly(TUNNEL_LAT);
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

    assertThat(summarizer.summarizeEdges()).containsExactly(
      "(-0.0003,0) → (-0.0003,0.002) PEDESTRIAN ♿✅",
      "(-0.0003,0.002) → (-0.0003,0) PEDESTRIAN ♿✅",
      "(0,0) → (0,0.001) PEDESTRIAN ♿✅",
      "(0,0.001) → (0,0) PEDESTRIAN ♿✅",
      "(0,0.001) → (0,0.002) PEDESTRIAN ♿✅",
      "(0,0.002) → (0,0.001) PEDESTRIAN ♿✅",
      "(0,0.001) linked to (0.0001,0.001)",
      "(0,0.001) linked to (0.0001,0.001)",
      "(0.0001,0.001) linked to (0,0.001)",
      "(0.0001,0.001) linked to (0,0.001)",
      "(0.0005,0) → (0.0005,0.002) CAR ♿✅",
      "(0.0005,0.002) → (0.0005,0) CAR ♿✅"
    );
  }

  @Test
  void linkWalkAccessibleVehicleParkingEntrance() {
    var entrance = vehicleParkingEntrance(true, false);

    subject.linkVehicleParkingEntrance(entrance);

    assertThat(summarizer.summarizeEdges()).containsExactly(
      "(-0.0003,0) → (-0.0003,0.002) PEDESTRIAN ♿✅",
      "(-0.0003,0.002) → (-0.0003,0) PEDESTRIAN ♿✅",
      "(0,0) → (0,0.001) PEDESTRIAN ♿✅",
      "(0,0.001) → (0,0) PEDESTRIAN ♿✅",
      "(0,0.001) → (0,0.002) PEDESTRIAN ♿✅",
      "(0,0.002) → (0,0.001) PEDESTRIAN ♿✅",
      "(0,0.001) linked to (0.0001,0.001)[Vehicle parking F:entrance]",
      "(0,0.001) linked to (0.0001,0.001)[Vehicle parking F:entrance]",
      "(0.0001,0.001)[Vehicle parking F:entrance] linked to (0,0.001)",
      "(0.0001,0.001)[Vehicle parking F:entrance] linked to (0,0.001)",
      "(0.0005,0) → (0.0005,0.002) CAR ♿✅",
      "(0.0005,0.002) → (0.0005,0) CAR ♿✅"
    );
  }

  @Test
  void linkCarAccessibleVehicleParkingEntrance() {
    var entrance = vehicleParkingEntrance(false, true);

    subject.linkVehicleParkingEntrance(entrance);

    assertThat(summarizer.summarizeEdges()).containsExactly(
      "(-0.0003,0) → (-0.0003,0.002) PEDESTRIAN ♿✅",
      "(-0.0003,0.002) → (-0.0003,0) PEDESTRIAN ♿✅",
      "(0,0) → (0,0.002) PEDESTRIAN ♿✅",
      "(0,0.002) → (0,0) PEDESTRIAN ♿✅",
      "(0.0005,0.001) linked to (0.0001,0.001)[Vehicle parking F:entrance]",
      "(0.0005,0.001) linked to (0.0001,0.001)[Vehicle parking F:entrance]",
      "(0.0001,0.001)[Vehicle parking F:entrance] linked to (0.0005,0.001)",
      "(0.0001,0.001)[Vehicle parking F:entrance] linked to (0.0005,0.001)",
      "(0.0005,0) → (0.0005,0.001) CAR ♿✅",
      "(0.0005,0.001) → (0.0005,0) CAR ♿✅",
      "(0.0005,0.001) → (0.0005,0.002) CAR ♿✅",
      "(0.0005,0.002) → (0.0005,0.001) CAR ♿✅"
    );
  }

  @Test
  void linkWalkAndCarAccessibleVehicleParkingEntrance() {
    var entrance = vehicleParkingEntrance(true, true);

    subject.linkVehicleParkingEntrance(entrance);

    assertThat(summarizer.summarizeEdges()).containsExactly(
      "(-0.0003,0) → (-0.0003,0.002) PEDESTRIAN ♿✅",
      "(-0.0003,0.002) → (-0.0003,0) PEDESTRIAN ♿✅",
      "(0,0) → (0,0.001) PEDESTRIAN ♿✅",
      "(0,0.001) → (0,0) PEDESTRIAN ♿✅",
      "(0,0.001) → (0,0.002) PEDESTRIAN ♿✅",
      "(0,0.002) → (0,0.001) PEDESTRIAN ♿✅",
      "(0,0.001) linked to (0.0001,0.001)[Vehicle parking F:entrance]",
      "(0,0.001) linked to (0.0001,0.001)[Vehicle parking F:entrance]",
      "(0.0001,0.001)[Vehicle parking F:entrance] linked to (0,0.001)",
      "(0.0001,0.001)[Vehicle parking F:entrance] linked to (0,0.001)",
      "(0.0005,0.001) linked to (0.0001,0.001)[Vehicle parking F:entrance]",
      "(0.0005,0.001) linked to (0.0001,0.001)[Vehicle parking F:entrance]",
      "(0.0001,0.001)[Vehicle parking F:entrance] linked to (0.0005,0.001)",
      "(0.0001,0.001)[Vehicle parking F:entrance] linked to (0.0005,0.001)",
      "(0.0005,0) → (0.0005,0.001) CAR ♿✅",
      "(0.0005,0.001) → (0.0005,0) CAR ♿✅",
      "(0.0005,0.001) → (0.0005,0.002) CAR ♿✅",
      "(0.0005,0.002) → (0.0005,0.001) CAR ♿✅"
    );
  }

  @Test
  void linkBoardingLocationWithPlatformConnectors() {
    var boardingLocation = boardingLocation();

    subject.linkBoardingLocation(boardingLocation);

    // The footway is split once per direction, so there is a connector to each split vertex.
    assertThat(summarizer.summarizeEdges()).containsExactly(
      "(-0.0003,0) → (-0.0003,0.002) PEDESTRIAN ♿✅",
      "(-0.0003,0.002) → (-0.0003,0) PEDESTRIAN ♿✅",
      "(0,0) → (0,0.001) PEDESTRIAN ♿✅",
      "(0,0.001) → (0,0) PEDESTRIAN ♿✅",
      "(0,0.001) → (0,0.002) PEDESTRIAN ♿✅",
      "(0,0.002) → (0,0.001) PEDESTRIAN ♿✅",
      "(0,0.001) → (0.0001,0.001) PEDESTRIAN_AND_BICYCLE ♿✅",
      "(0,0.001) → (0.0001,0.001) PEDESTRIAN_AND_BICYCLE ♿✅",
      "(0.0001,0.001) → (0,0.001) PEDESTRIAN_AND_BICYCLE ♿✅",
      "(0.0001,0.001) → (0,0.001) PEDESTRIAN_AND_BICYCLE ♿✅",
      "(0.0005,0) → (0.0005,0.002) CAR ♿✅",
      "(0.0005,0.002) → (0.0005,0) CAR ♿✅"
    );
    for (var connector : boardingLocation.getOutgoingStreetEdges()) {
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

    assertThat(attachmentPoints).hasSize(1);
    // Only the given direction of the footway is split, and the boarding location is not linked.
    assertThat(summarizer.summarizeEdges()).containsExactly(
      "(-0.0003,0) → (-0.0003,0.002) PEDESTRIAN ♿✅",
      "(-0.0003,0.002) → (-0.0003,0) PEDESTRIAN ♿✅",
      "(0,0) → (0,0.001) PEDESTRIAN ♿✅",
      "(0,0.001) → (0,0.002) PEDESTRIAN ♿✅",
      "(0,0.002) → (0,0) PEDESTRIAN ♿✅",
      "(0.0005,0) → (0.0005,0.002) CAR ♿✅",
      "(0.0005,0.002) → (0.0005,0) CAR ♿✅"
    );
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

    // The vertex is connected to the visibility vertices of the area, in both directions.
    assertThat(summarizer.summarizeEdges()).containsExactly(
      "(-0.0003,0) → (-0.0003,0.002) PEDESTRIAN ♿✅",
      "(-0.0003,0.002) → (-0.0003,0) PEDESTRIAN ♿✅",
      "(0,0) → (0,0.002) PEDESTRIAN ♿✅",
      "(0,0.002) → (0,0) PEDESTRIAN ♿✅",
      "(0.0005,0) → (0.0005,0.002) CAR ♿✅",
      "(0.0005,0.002) → (0.0005,0) CAR ♿✅",
      "(1,1) → (1,1.001) PEDESTRIAN_AND_BICYCLE ♿✅",
      "(1,1) → (1.0005,1.0005) PEDESTRIAN_AND_BICYCLE ♿✅",
      "(1,1) → (1.001,1) PEDESTRIAN_AND_BICYCLE ♿✅",
      "(1,1.001) → (1,1) PEDESTRIAN_AND_BICYCLE ♿✅",
      "(1,1.001) → (1.001,1.001) PEDESTRIAN_AND_BICYCLE ♿✅",
      "(1.0005,1.0005) → (1,1) PEDESTRIAN_AND_BICYCLE ♿✅",
      "(1.0005,1.0005) → (1.001,1.001) PEDESTRIAN_AND_BICYCLE ♿✅",
      "(1.001,1) → (1,1) PEDESTRIAN_AND_BICYCLE ♿✅",
      "(1.001,1) → (1.001,1.001) PEDESTRIAN_AND_BICYCLE ♿✅",
      "(1.001,1.001) → (1,1.001) PEDESTRIAN_AND_BICYCLE ♿✅",
      "(1.001,1.001) → (1.0005,1.0005) PEDESTRIAN_AND_BICYCLE ♿✅",
      "(1.001,1.001) → (1.001,1) PEDESTRIAN_AND_BICYCLE ♿✅"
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

  private static void areaEdge(StreetVertex from, StreetVertex to, AreaGroup areaGroup) {
    var meters = SphericalDistanceLibrary.distance(from.getCoordinate(), to.getCoordinate());
    new AreaEdgeBuilder()
      .withFromVertex(from)
      .withToVertex(to)
      .withGeometry(GeometryUtils.makeLineString(List.of(from.getCoordinate(), to.getCoordinate())))
      .withName(I18NString.of("platform"))
      .withMeterLength(meters)
      .withPermission(StreetTraversalPermission.PEDESTRIAN)
      .withBack(false)
      .withArea(areaGroup)
      .buildAndConnect();
  }

  private TransitStopVertex transitStop(int id, double lat, double lon) {
    var stop = StreetModelFactory.transitStopVertex(id, new Coordinate(lon, lat));
    graph.addVertex(stop);
    return stop;
  }

  /// The latitudes of the street vertices the vertex is linked to.
  private static List<Double> linkedLatitudes(Vertex vertex) {
    return vertex
      .getOutgoing()
      .stream()
      .map(e -> e.getToVertex().getLat())
      .distinct()
      .toList();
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
}
