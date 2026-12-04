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
import org.opentripplanner.street.geometry.SphericalDistanceLibrary;
import org.opentripplanner.street.geometry.WgsCoordinate;
import org.opentripplanner.street.graph.Graph;
import org.opentripplanner.street.graph.summary.GraphSummarizer;
import org.opentripplanner.street.model.StreetConstants;
import org.opentripplanner.street.model.StreetModelFactory;
import org.opentripplanner.street.model.StreetTraversalPermission;
import org.opentripplanner.street.model.edge.StreetEdge;
import org.opentripplanner.street.model.vertex.IntersectionVertex;
import org.opentripplanner.street.model.vertex.OsmBoardingLocationVertex;
import org.opentripplanner.street.model.vertex.StationCentroidVertex;
import org.opentripplanner.street.model.vertex.StreetVertex;
import org.opentripplanner.street.model.vertex.VehicleParkingEntranceVertex;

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
  private final GraphSummarizer summarizer = new GraphSummarizer(graph);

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

    // The footway is split once per direction, so there are two split vertices at the same
    // coordinate, and the stop is linked to both of them.
    assertThat(summarizer.summarizeEdges()).containsExactly(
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
  void linkTransitStopForWalkAndCar() {
    var stop = StreetModelFactory.transitStopVertex(1, new Coordinate(LON, LAT));
    graph.addVertex(stop);

    subject.linkTransitStopForWalkAndCar(stop);

    // The car road is linked once for every split vertex of the footway, so each car link exists
    // twice.
    assertThat(summarizer.summarizeEdges()).containsExactly(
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

    subject.linkTransitEntrance(entrance);

    assertThat(summarizer.summarizeEdges()).containsExactly(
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
  void linkStationCentroid() {
    var centroid = new StationCentroidVertex(
      new FeedScopedId("F", "station"),
      I18NString.of("station"),
      new WgsCoordinate(LAT, LON)
    );
    graph.addVertex(centroid);

    subject.linkStationCentroid(centroid);

    assertThat(summarizer.summarizeEdges()).containsExactly(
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
