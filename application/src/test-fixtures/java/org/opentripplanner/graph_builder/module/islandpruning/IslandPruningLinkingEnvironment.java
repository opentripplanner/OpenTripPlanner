package org.opentripplanner.graph_builder.module.islandpruning;

import static org.opentripplanner.core.model.id.FeedScopedIdForTestFactory.id;

import java.util.List;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import org.opentripplanner.graph_builder.issue.api.DataImportIssueStore;
import org.opentripplanner.graph_builder.module.StreetLinkerModule;
import org.opentripplanner.routing.linking.GraphBuildLinkerTestFactory;
import org.opentripplanner.service.vehicleparking.internal.DefaultVehicleParkingRepository;
import org.opentripplanner.street.geometry.WgsCoordinate;
import org.opentripplanner.street.graph.Graph;
import org.opentripplanner.street.model.edge.Edge;
import org.opentripplanner.street.model.edge.PathwayEdge;
import org.opentripplanner.street.model.edge.StreetEdge;
import org.opentripplanner.street.model.edge.StreetTransitEntityLink;
import org.opentripplanner.street.model.vertex.TransitEntranceVertex;
import org.opentripplanner.street.model.vertex.TransitStopVertex;
import org.opentripplanner.street.model.vertex.Vertex;
import org.opentripplanner.street.search.TraverseMode;
import org.opentripplanner.street.search.TraverseModeSet;
import org.opentripplanner.transit.dataimport.TimetableDataImport;
import org.opentripplanner.transit.service.SiteRepository;
import org.opentripplanner.transit.service.SiteRepositoryBuilder;
import org.opentripplanner.transit.service.TransitRepository;

/**
 * Like {@link IslandPruningEnvironment}, but links stops and entrances with a real
 * {@link StreetLinkerModule} before pruning and passes the same module to
 * {@link IslandPruningModule}, so that the relinking done after pruning is exercised.
 */
public class IslandPruningLinkingEnvironment {

  private final Graph graph = new Graph();
  private final SiteRepositoryBuilder siteRepository = SiteRepository.of();
  private TransitRepository transitRepository;
  private StreetLinkerModule streetLinkerModule;

  private IslandPruningLinkingEnvironment(Vertex... vertices) {
    for (Vertex vertex : vertices) {
      graph.addVertex(vertex);
    }
  }

  public static IslandPruningLinkingEnvironment of(Vertex... vertices) {
    return new IslandPruningLinkingEnvironment(vertices);
  }

  public Graph graph() {
    return graph;
  }

  /** Add a vertex that was created after {@link #of}. */
  public IslandPruningLinkingEnvironment add(Vertex vertex) {
    graph.addVertex(vertex);
    return this;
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

  /** Add a regular stop (without pathways), registered in the site repository. */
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

  /** Link stops and entrances to the street network, like the street linker of a full build. */
  public IslandPruningLinkingEnvironment link() {
    graph.hasStreets = true;
    transitRepository = new TransitRepository(siteRepository.build());
    transitRepository.index();
    graph.index();
    streetLinkerModule = new StreetLinkerModule(
      graph,
      GraphBuildLinkerTestFactory.of(graph),
      new DefaultVehicleParkingRepository(),
      transitRepository,
      new TimetableDataImport(),
      DataImportIssueStore.NOOP
    );
    streetLinkerModule.buildGraph();
    return this;
  }

  /** Run {@link IslandPruningModule} with the street linker, as in a full build. */
  public void prune(IslandPruningParameters parameters) {
    if (streetLinkerModule == null) {
      throw new IllegalStateException("Call link() before prune()");
    }
    new IslandPruningModule(
      graph,
      transitRepository,
      DataImportIssueStore.NOOP,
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

  /** Like {@link #edgeSummary()}, for the given edges. */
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

  /** Whether the vertex has at least one street edge that can be walked. */
  public static boolean hasWalkableStreetEdge(Vertex v) {
    var walk = new TraverseModeSet(TraverseMode.WALK);
    return Stream.concat(v.getOutgoing().stream(), v.getIncoming().stream()).anyMatch(
      e -> e instanceof StreetEdge se && se.canTraverse(walk)
    );
  }

  /** Whether there is a pathway edge from {@code from} to {@code to}. */
  public static boolean hasPathway(Vertex from, Vertex to) {
    return from
      .getOutgoing()
      .stream()
      .anyMatch(e -> e instanceof PathwayEdge && e.getToVertex() == to);
  }
}
