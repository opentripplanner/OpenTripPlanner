package org.opentripplanner.street.linking;

import static org.opentripplanner.street.model.StreetModelFactory.intersectionVertex;
import static org.opentripplanner.street.model.StreetModelFactory.streetEdge;

import java.util.Collection;
import java.util.List;
import java.util.Set;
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
import org.opentripplanner.street.model.edge.Edge;
import org.opentripplanner.street.model.edge.StreetEdge;
import org.opentripplanner.street.model.vertex.IntersectionVertex;
import org.opentripplanner.street.model.vertex.OsmBoardingLocationVertex;
import org.opentripplanner.street.model.vertex.StationCentroidVertex;
import org.opentripplanner.street.model.vertex.StreetVertex;
import org.opentripplanner.street.model.vertex.TransitEntranceVertex;
import org.opentripplanner.street.model.vertex.TransitStopVertex;
import org.opentripplanner.street.model.vertex.VehicleParkingEntranceVertex;
import org.opentripplanner.street.service.osminfo.internal.DefaultOsmInfoGraphBuildRepository;

/// Building blocks for testing [DefaultGraphBuildLinker]: an empty graph, helpers to add streets
/// and the vertices to link, and a summary of the resulting edges. Tests define their own street
/// network and create the linker with [#build()] once it is complete.
public class TestGraphBuildLinkerBuilder {

  private final Graph graph = new Graph();
  private final GraphSummarizer summarizer = new GraphSummarizer(graph);
  private final DefaultOsmInfoGraphBuildRepository osmInfo =
    new DefaultOsmInfoGraphBuildRepository();

  /// Record the OSM level of the edges, for example of both directions of a [#twoWayStreet].
  public void recordLevel(Iterable<? extends Edge> edges, double level) {
    edges.forEach(edge -> osmInfo.addLevel(edge, level));
  }

  /// Record the OSM level of all the edges of the area group.
  public void recordLevel(AreaGroup areaGroup, double level) {
    osmInfo.addLevel(areaGroup, level);
  }

  /// Record that the edges span several levels, so they have no single level.
  public void recordAsMultiLevel(Iterable<? extends Edge> edges) {
    edges.forEach(osmInfo::recordAsMultiLevel);
  }

  /// Index the graph and create a linker. Add all streets before calling this.
  public DefaultGraphBuildLinker linker(VisibilityMode visibilityMode) {
    graph.index();
    return new DefaultGraphBuildLinker(
      graph,
      osmInfo,
      visibilityMode,
      StreetConstants.DEFAULT_MAX_AREA_NODES,
      false
    );
  }

  /// A summary of all the edges of the graph.
  public Collection<String> summarizeEdges() {
    return summarizer.summarizeEdges();
  }

  /// A summary of the links between the linked vertices and the street network, leaving out the
  /// street edges.
  public Collection<String> summarizeLinks() {
    return summarizer.summarizeLinks();
  }

  /// A URL that shows the graph on a map, to include in assertion messages.
  public String geoJsonUrl() {
    return summarizer.geoJsonUrl();
  }

  public IntersectionVertex vertex(double lat, double lon) {
    var vertex = intersectionVertex(lat, lon);
    graph.addVertex(vertex);
    return vertex;
  }

  /// A one-way street edge as long as the straight line between its vertices.
  public StreetEdge street(
    StreetVertex from,
    StreetVertex to,
    StreetTraversalPermission permission
  ) {
    var meters = SphericalDistanceLibrary.distance(from.getCoordinate(), to.getCoordinate());
    return streetEdge(from, to, meters, permission);
  }

  /// A street in both directions between the two points. Returns the edge from the first to the
  /// second point, followed by the one back.
  public List<StreetEdge> twoWayStreet(
    double fromLat,
    double fromLon,
    double toLat,
    double toLon,
    StreetTraversalPermission permission
  ) {
    var from = vertex(fromLat, fromLon);
    var to = vertex(toLat, toLon);
    return List.of(street(from, to, permission), street(to, from, permission));
  }

  /// A one-way, walkable area edge as long as the straight line between its vertices.
  public void areaEdge(StreetVertex from, StreetVertex to, AreaGroup areaGroup) {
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

  public TransitStopVertex transitStop(int id, double lat, double lon) {
    var stop = StreetModelFactory.transitStopVertex(id, new Coordinate(lon, lat));
    graph.addVertex(stop);
    return stop;
  }

  public TransitEntranceVertex transitEntrance(double lat, double lon) {
    var entrance = StreetModelFactory.transitEntranceVertex("entrance", lat, lon);
    graph.addVertex(entrance);
    return entrance;
  }

  public StationCentroidVertex stationCentroid(double lat, double lon) {
    var centroid = new StationCentroidVertex(
      new FeedScopedId("F", "station"),
      I18NString.of("station"),
      new WgsCoordinate(lat, lon)
    );
    graph.addVertex(centroid);
    return centroid;
  }

  public OsmBoardingLocationVertex boardingLocation(double lat, double lon) {
    var boardingLocation = new OsmBoardingLocationVertex(
      "boarding-location",
      lon,
      lat,
      null,
      Set.of("1")
    );
    graph.addVertex(boardingLocation);
    return boardingLocation;
  }

  /// The entrance of a vehicle parking.
  public VehicleParkingEntranceVertex vehicleParkingEntrance(
    double lat,
    double lon,
    boolean walkAccessible,
    boolean carAccessible
  ) {
    VehicleParkingEntranceCreator entrance = builder ->
      builder
        .entranceId(new FeedScopedId("F", "entrance"))
        .name(I18NString.of("entrance"))
        .coordinate(new WgsCoordinate(lat, lon))
        .walkAccessible(walkAccessible)
        .carAccessible(carAccessible);
    var parking = StreetModelFactory.vehicleParking().entrance(entrance).build();
    var vertex = new VehicleParkingEntranceVertex(parking.getEntrances().getFirst());
    graph.addVertex(vertex);
    return vertex;
  }

  /// Index the graph and create a linker that computes area visibility.
  public DefaultGraphBuildLinker build() {
    return linker(VisibilityMode.COMPUTE_AREA_VISIBILITY_LINES);
  }
}
