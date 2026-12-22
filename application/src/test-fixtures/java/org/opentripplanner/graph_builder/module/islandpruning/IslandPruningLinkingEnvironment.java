package org.opentripplanner.graph_builder.module.islandpruning;

import static org.opentripplanner.core.model.id.FeedScopedIdForTestFactory.id;
import static org.opentripplanner.street.model.StreetModelForTest.bidirectional;
import static org.opentripplanner.street.model.StreetModelForTest.intersectionVertex;

import java.util.List;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import org.opentripplanner.graph_builder.issue.api.DataImportIssue;
import org.opentripplanner.graph_builder.issue.api.DataImportIssueStore;
import org.opentripplanner.graph_builder.issue.service.DefaultDataImportIssueStore;
import org.opentripplanner.graph_builder.module.StreetLinkerModule;
import org.opentripplanner.routing.linking.GraphBuildLinkerTestFactory;
import org.opentripplanner.service.vehicleparking.internal.DefaultVehicleParkingRepository;
import org.opentripplanner.street.geometry.WgsCoordinate;
import org.opentripplanner.street.graph.Graph;
import org.opentripplanner.street.model.edge.Edge;
import org.opentripplanner.street.model.edge.PathwayEdge;
import org.opentripplanner.street.model.edge.StreetEdge;
import org.opentripplanner.street.model.edge.StreetTransitEntityLink;
import org.opentripplanner.street.model.vertex.IntersectionVertex;
import org.opentripplanner.street.model.vertex.TransitEntranceVertex;
import org.opentripplanner.street.model.vertex.TransitStopVertex;
import org.opentripplanner.street.model.vertex.Vertex;
import org.opentripplanner.street.search.TraverseMode;
import org.opentripplanner.street.search.TraverseModeSet;
import org.opentripplanner.street.service.osminfo.OsmInfoGraphBuildRepository;
import org.opentripplanner.street.service.osminfo.internal.DefaultOsmInfoGraphBuildRepository;
import org.opentripplanner.transit.dataimport.TimetableDataImport;
import org.opentripplanner.transit.model.site.Entrance;
import org.opentripplanner.transit.model.site.StopLevel;
import org.opentripplanner.transit.service.SiteRepository;
import org.opentripplanner.transit.service.SiteRepositoryBuilder;
import org.opentripplanner.transit.service.TransitRepository;

/**
 * Like {@link IslandPruningEnvironment}, but links stops and entrances with a real
 * {@link StreetLinkerModule} before pruning and passes the same module to
 * {@link IslandPruningModule}, so that the relinking done after pruning is exercised.
 */
public class IslandPruningLinkingEnvironment {

  /** 0.0001 degrees, about 11 meters at the equator. */
  public static final double U = 0.0001;

  public static final IslandPruningParameters PRUNE_BELOW_6 = IslandPruningParameters.of()
    .withPruningThresholdIslandWithoutStops(6)
    .withPruningThresholdIslandWithStops(6)
    .withAdaptivePruningFactor(1)
    .build();

  private final IntersectionVertex southeastCorner = v(0, 4);
  private final IntersectionVertex northMidpoint = v(4, 2);
  private final Graph graph = new Graph();
  private final SiteRepositoryBuilder siteRepository = SiteRepository.of();
  private final DataImportIssueStore issueStore = new DefaultDataImportIssueStore();
  private final OsmInfoGraphBuildRepository osmInfo = new DefaultOsmInfoGraphBuildRepository();
  private TransitRepository transitRepository;
  private StreetLinkerModule streetLinkerModule;

  private IslandPruningLinkingEnvironment(Vertex... vertices) {
    var ring = List.of(
      v(0, 0),
      v(0, 2),
      southeastCorner,
      v(2, 4),
      v(4, 4),
      northMidpoint,
      v(4, 0),
      v(2, 0)
    );
    for (int i = 0; i < ring.size(); i++) {
      bidirectional(ring.get(i), ring.get((i + 1) % ring.size()));
      graph.addVertex(ring.get(i));
    }
    for (Vertex vertex : vertices) {
      add(vertex);
    }
  }

  /** An eight-intersection ring, about 44 x 44 m, plus the vertices specific to this test. */
  public static IslandPruningLinkingEnvironment withMainRing(Vertex... vertices) {
    return new IslandPruningLinkingEnvironment(vertices);
  }

  public static IntersectionVertex v(double lat, double lon) {
    return intersectionVertex(lat * U, lon * U);
  }

  public IntersectionVertex southeastCorner() {
    return southeastCorner;
  }

  public IntersectionVertex northMidpoint() {
    return northMidpoint;
  }

  public Graph graph() {
    return graph;
  }

  /** The issues reported by island pruning. */
  public List<DataImportIssue> issues() {
    return issueStore.listIssues();
  }

  private void add(Vertex vertex) {
    if (vertex instanceof TransitEntranceVertex entrance) {
      siteRepository.withEntrance(
        Entrance.of(entrance.getId())
          .withName(entrance.getName())
          .withCoordinate(entrance.toWgsCoordinate())
          .build()
      );
    }
    graph.addVertex(vertex);
  }

  /** Put an entrance that is already in the environment on the given level. */
  public void setEntranceLevel(TransitEntranceVertex entrance, double level) {
    siteRepository.withEntrance(
      Entrance.of(entrance.getId())
        .withName(entrance.getName())
        .withCoordinate(entrance.toWgsCoordinate())
        .withLevel(new StopLevel("level " + level, level))
        .build()
    );
  }

  /** Put all street edges from and to the vertex on the given level. */
  public void setStreetLevel(Vertex vertex, double level) {
    Stream.concat(vertex.getOutgoing().stream(), vertex.getIncoming().stream())
      .filter(StreetEdge.class::isInstance)
      .forEach(e -> osmInfo.addLevel(e, level));
  }

  /**
   * Add a platform that is only reachable through the given entrance, via pathways in both
   * directions. The platform is registered as a regular stop.
   */
  public TransitStopVertex addPathwayPlatform(
    String stopId,
    double lat,
    double lon,
    TransitEntranceVertex entrance
  ) {
    var platform = addStop(stopId, lat, lon, false);
    PathwayEdge.createLowCostPathwayEdge(entrance, platform, true);
    PathwayEdge.createLowCostPathwayEdge(platform, entrance, true);
    return platform;
  }

  public TransitStopVertex addStop(String stopId, double lat, double lon, boolean ferry) {
    var stop = siteRepository
      .regularStop(id(stopId))
      .withCoordinate(new WgsCoordinate(lat, lon))
      .build();
    siteRepository.withRegularStop(stop);
    var vertex = TransitStopVertex.of()
      .withId(stop.getId())
      .withCoordinate(lat, lon)
      .withIsFerry(ferry)
      .build();
    graph.addVertex(vertex);
    return vertex;
  }

  public IslandPruningLinkingEnvironment link() {
    graph.hasStreets = true;
    transitRepository = new TransitRepository(siteRepository.build());
    transitRepository.index();
    graph.index();
    streetLinkerModule = new StreetLinkerModule(
      graph,
      GraphBuildLinkerTestFactory.of(graph, osmInfo),
      new DefaultVehicleParkingRepository(),
      transitRepository,
      new TimetableDataImport(),
      DataImportIssueStore.NOOP
    );
    streetLinkerModule.buildGraph();
    return this;
  }

  public void prune(IslandPruningParameters parameters) {
    if (streetLinkerModule == null) {
      throw new IllegalStateException("Call link() before prune()");
    }
    new IslandPruningModule(
      graph,
      transitRepository,
      issueStore,
      streetLinkerModule,
      parameters
    ).buildGraph();
  }

  /**
   * One line per edge of the graph, "type from -> to", so that a test can assert the complete list
   * of edges, including duplicates. Unlike the street summarizer, this also handles pathways.
   */
  public List<String> edgeSummary() {
    return edgeSummary(graph.listEdges());
  }

  public static List<String> edgeSummary(Iterable<Edge> edges) {
    return StreamSupport.stream(edges.spliterator(), false)
      .map(e ->
        "%s %s -> %s".formatted(
          e.getClass().getSimpleName(),
          e.getFromVertex().getLabel(),
          e.getToVertex().getLabel()
        )
      )
      .sorted()
      .toList();
  }

  /** The street-side vertices that a stop or entrance is linked to, in either direction. */
  public static List<Vertex> linkTargets(Vertex v) {
    return Stream.concat(v.getOutgoing().stream(), v.getIncoming().stream())
      .filter(StreetTransitEntityLink.class::isInstance)
      .map(e -> e.getFromVertex() == v ? e.getToVertex() : e.getFromVertex())
      .distinct()
      .toList();
  }

  public static boolean hasWalkableStreetEdge(Vertex v) {
    var walk = new TraverseModeSet(TraverseMode.WALK);
    return Stream.concat(v.getOutgoing().stream(), v.getIncoming().stream()).anyMatch(
      e -> e instanceof StreetEdge se && se.canTraverse(walk)
    );
  }

  public static boolean hasPathway(Vertex from, Vertex to) {
    return from
      .getOutgoing()
      .stream()
      .anyMatch(e -> e instanceof PathwayEdge && e.getToVertex() == to);
  }
}
