package org.opentripplanner.graph_builder.module;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.opentripplanner.framework.application.OTPFeature;
import org.opentripplanner.graph_builder.issue.api.DataImportIssueStore;
import org.opentripplanner.graph_builder.issues.ParkAndRideEntranceRemoved;
import org.opentripplanner.graph_builder.model.GraphBuilderModule;
import org.opentripplanner.service.vehicleparking.VehicleParkingRepository;
import org.opentripplanner.service.vehicleparking.model.VehicleParking;
import org.opentripplanner.street.api.linking.GraphBuildLinker;
import org.opentripplanner.street.graph.Graph;
import org.opentripplanner.street.linking.VehicleParkingHelper;
import org.opentripplanner.street.model.edge.Edge;
import org.opentripplanner.street.model.edge.StreetEdge;
import org.opentripplanner.street.model.edge.StreetTransitEntranceLink;
import org.opentripplanner.street.model.edge.VehicleParkingEdge;
import org.opentripplanner.street.model.vertex.StationCentroidVertex;
import org.opentripplanner.street.model.vertex.TransitEntranceVertex;
import org.opentripplanner.street.model.vertex.TransitStopVertex;
import org.opentripplanner.street.model.vertex.VehicleParkingEntranceVertex;
import org.opentripplanner.street.model.vertex.Vertex;
import org.opentripplanner.street.search.TraverseMode;
import org.opentripplanner.street.search.TraverseModeSet;
import org.opentripplanner.transit.dataimport.TimetableDataImport;
import org.opentripplanner.transit.model.site.GroupStop;
import org.opentripplanner.transit.model.site.RegularStop;
import org.opentripplanner.transit.model.site.StopLocation;
import org.opentripplanner.transit.service.TransitRepository;
import org.opentripplanner.utils.logging.ProgressTracker;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * {@link GraphBuilderModule} plugin that links various objects in the graph to the street network.
 * It should be run after both the transit network and street network are loaded. It links four
 * things: transit stops, transit entrances, bike rental stations, and bike parks. Therefore, it
 * should be run even when there's no GTFS data present to make bike rental services and bike parks
 * usable.
 */
public class StreetLinkerModule implements GraphBuilderModule {

  private static final Logger LOG = LoggerFactory.getLogger(StreetLinkerModule.class);
  private static final TraverseModeSet WALK = new TraverseModeSet(TraverseMode.WALK);
  private final Graph graph;
  private final VehicleParkingRepository parkingRepository;
  private final TransitRepository transitRepository;
  private final TimetableDataImport timetableDataImport;
  private final DataImportIssueStore issueStore;
  private final GraphBuildLinker linker;

  public StreetLinkerModule(
    Graph graph,
    GraphBuildLinker linker,
    VehicleParkingRepository parkingRepository,
    TransitRepository transitRepository,
    TimetableDataImport timetableDataImport,
    DataImportIssueStore issueStore
  ) {
    this.graph = graph;
    this.parkingRepository = parkingRepository;
    this.transitRepository = transitRepository;
    this.timetableDataImport = timetableDataImport;
    this.issueStore = issueStore;
    this.linker = linker;
  }

  @Override
  public void buildGraph() {
    transitRepository.index();
    graph.requestIndex();

    if (graph.hasStreets) {
      linkTransitStops(graph, transitRepository);
      linkTransitEntrances(graph);
      linkStationCentroids(graph);
      linkVehicleParks(graph, issueStore);
    }

    // Calculates convex hull of a graph which is shown in routerInfo API point
    graph.calculateConvexHull();
  }

  public void linkTransitStops(Graph graph, TransitRepository transitRepository) {
    var vertices = graph.findVertices(TransitStopVertex.class);
    var progress = ProgressTracker.track(
      "Linking transit stops to graph",
      5000,
      transitRepository.getSiteRepository().listRegularStops().size()
    );
    LOG.info(progress.startMessage());

    Set<StopLocation> stopLocationsUsedForFlexTrips = Set.of();
    if (OTPFeature.FlexRouting.isOn()) {
      stopLocationsUsedForFlexTrips = getStopLocationsUsedForFlexTrips();
    }

    Set<StopLocation> stopLocationsUsedForCarsAllowedTrips =
      timetableDataImport.getStopLocationsUsedForCarsAllowedTrips();

    for (TransitStopVertex stopVertex : vertices) {
      var stop = Objects.requireNonNull(
        transitRepository.getSiteRepository().getRegularStop(stopVertex.getId())
      );
      // Stops with pathways do not need to be connected to the street network, since there are explicit entrances defined for that
      if (stopVertex.hasPathways()) {
        continue;
      }
      // check if stop is already linked, to allow multiple idempotent linking cycles
      if (isAlreadyLinked(stopVertex, stop, stopLocationsUsedForFlexTrips)) {
        continue;
      }

      // Ordinarily stops only need to be accessible by foot, but stops used by flex trips or
      // trips that carry cars must also be reachable by car.
      if (
        (OTPFeature.FlexRouting.isOn() && stopLocationsUsedForFlexTrips.contains(stop)) ||
        stopLocationsUsedForCarsAllowedTrips.contains(stop)
      ) {
        linker.linkTransitStopForWalkAndCar(stopVertex);
      } else {
        linker.linkTransitStop(stopVertex);
      }

      //noinspection Convert2MethodRef
      progress.step(m -> LOG.info(m));
    }
    LOG.info(progress.completeMessage());
  }

  /**
   * Determines if a given transit stop vertex is already linked to the street network, taking into
   * account that flex stops need special linking to both a walkable and drivable edge. For example,
   * the {@link OsmBoardingLocationsModule}, which runs before this one, often links stops to
   * walkable edges only.
   *
   * @param stopVertex                    The transit stop vertex to be checked.
   * @param stopLocationsUsedForFlexTrips A set of stop locations that are used for flexible trips.
   */
  private static boolean isAlreadyLinked(
    TransitStopVertex stopVertex,
    RegularStop stop,
    Set<StopLocation> stopLocationsUsedForFlexTrips
  ) {
    if (stopLocationsUsedForFlexTrips.contains(stop)) {
      return stopVertex.isLinkedToDrivableEdge() && stopVertex.isLinkedToWalkableEdge();
    } else {
      return stopVertex.isConnectedToGraph();
    }
  }

  private void linkTransitEntrances(Graph graph) {
    LOG.info("Linking transit entrances to graph...");
    for (TransitEntranceVertex tEntrance : graph.findVertices(TransitEntranceVertex.class)) {
      linkTransitEntrance(tEntrance);
    }
  }

  /**
   * Link a single entrance. Used both for the initial linking and for relinking entrances after
   * island pruning, so that both follow the same rules.
   */
  private void linkTransitEntrance(TransitEntranceVertex entrance) {
    linker.linkTransitEntrance(entrance);
  }

  /**
   * Island pruning takes walk access away from the street edges of small islands. Stops linked to
   * such an island are unlinked and linked again afterwards, but transit entrances keep their links
   * to street vertices which no longer have any walkable street edge. A station whose platforms are
   * only reachable through pathways then can't be entered through such an entrance.
   * <p>
   * This relinks exactly those entrances: entrances with at least one link, none of which leads to
   * a street vertex with a walkable street edge. All other entrances, including entrances that were
   * never linked, are left untouched. If no walkable street is found within the linking radius, the
   * stranded links are still removed.
   */
  public void relinkStrandedTransitEntrances(Graph graph) {
    int stranded = 0;
    int relinked = 0;
    for (TransitEntranceVertex entrance : graph.findVertices(TransitEntranceVertex.class)) {
      List<Edge> links = streetLinks(entrance);
      if (
        links.isEmpty() ||
        links.stream().anyMatch(l -> hasWalkableStreetEdge(streetSide(l, entrance)))
      ) {
        continue;
      }
      stranded++;
      links.forEach(graph::removeEdge);
      linkTransitEntrance(entrance);
      if (streetLinks(entrance).isEmpty()) {
        LOG.warn(
          "Transit entrance {} was disconnected by island pruning and could not be linked to the street network again",
          entrance.getLabel()
        );
      } else {
        relinked++;
      }
    }
    LOG.info(
      "Relinked {} of {} transit entrances disconnected by island pruning",
      relinked,
      stranded
    );
  }

  private static List<Edge> streetLinks(TransitEntranceVertex entrance) {
    return Stream.concat(entrance.getOutgoing().stream(), entrance.getIncoming().stream())
      .filter(StreetTransitEntranceLink.class::isInstance)
      .toList();
  }

  private static Vertex streetSide(Edge link, TransitEntranceVertex entrance) {
    return link.getFromVertex() == entrance ? link.getToVertex() : link.getFromVertex();
  }

  private static boolean hasWalkableStreetEdge(Vertex vertex) {
    return Stream.concat(vertex.getOutgoing().stream(), vertex.getIncoming().stream()).anyMatch(
      e -> e instanceof StreetEdge se && se.canTraverse(WALK)
    );
  }

  private void linkStationCentroids(Graph graph) {
    for (StationCentroidVertex station : graph.findVertices(StationCentroidVertex.class)) {
      linker.linkStationCentroid(station);
    }
  }

  private void linkVehicleParks(Graph graph, DataImportIssueStore issueStore) {
    LOG.info("Linking vehicle parks to graph...");
    List<VehicleParking> vehicleParkingToRemove = new ArrayList<>();
    for (VehicleParkingEntranceVertex vehicleParkingEntranceVertex : graph.findVertices(
      VehicleParkingEntranceVertex.class
    )) {
      if (vehicleParkingEntranceVertex.isLinkedToGraph()) {
        continue;
      }

      if (vehicleParkingEntranceVertex.getParkingEntrance().getVertex() == null) {
        linker.linkVehicleParkingEntrance(vehicleParkingEntranceVertex);
        continue;
      }

      if (graph.containsVertex(vehicleParkingEntranceVertex.getParkingEntrance().getVertex())) {
        VehicleParkingHelper.linkToGraph(vehicleParkingEntranceVertex);
        continue;
      }

      issueStore.add(
        new ParkAndRideEntranceRemoved(vehicleParkingEntranceVertex.getParkingEntrance())
      );
      var vehicleParking = removeVehicleParkingEntranceVertexFromGraph(
        vehicleParkingEntranceVertex,
        graph
      );
      if (vehicleParking != null) {
        vehicleParkingToRemove.add(vehicleParking);
      }
    }
    if (!vehicleParkingToRemove.isEmpty()) {
      parkingRepository.updateVehicleParking(List.of(), vehicleParkingToRemove);
    }
  }

  /**
   * Removes vehicle parking entrance vertex from graph.
   *
   * @return vehicle parking for removal if the removed entrance was its only entrance.
   */
  private VehicleParking removeVehicleParkingEntranceVertexFromGraph(
    VehicleParkingEntranceVertex vehicleParkingEntranceVertex,
    Graph graph
  ) {
    var vehicleParkingEdge = vehicleParkingEntranceVertex
      .getOutgoing()
      .stream()
      .filter(VehicleParkingEdge.class::isInstance)
      .map(VehicleParkingEdge.class::cast)
      .findFirst()
      .orElseThrow(() ->
        new IllegalStateException(
          "VehicleParkingEdge missing from vertex: " + vehicleParkingEntranceVertex
        )
      );

    var entrance = vehicleParkingEntranceVertex.getParkingEntrance();

    var vehicleParking = vehicleParkingEdge.getVehicleParking();

    boolean removeVehicleParking =
      vehicleParking.getEntrances().size() == 1 &&
      vehicleParking.getEntrances().get(0).equals(entrance);

    vehicleParkingEntranceVertex.getIncoming().forEach(graph::removeEdge);
    vehicleParkingEntranceVertex.getOutgoing().forEach(graph::removeEdge);
    graph.remove(vehicleParkingEntranceVertex);

    if (removeVehicleParking) {
      return vehicleParking;
    } else {
      vehicleParking.getEntrances().remove(entrance);
      return null;
    }
  }

  private Set<StopLocation> getStopLocationsUsedForFlexTrips() {
    Set<StopLocation> stopLocations = timetableDataImport
      .getAllFlexTrips()
      .stream()
      .flatMap(t -> t.getStops().stream())
      .collect(Collectors.toSet());

    stopLocations.addAll(
      stopLocations
        .stream()
        .filter(GroupStop.class::isInstance)
        .map(GroupStop.class::cast)
        .flatMap(g -> g.getChildLocations().stream().filter(RegularStop.class::isInstance))
        .toList()
    );
    return stopLocations;
  }
}
