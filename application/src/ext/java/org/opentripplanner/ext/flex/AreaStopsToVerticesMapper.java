package org.opentripplanner.ext.flex;

import com.google.common.collect.ImmutableListMultimap;
import com.google.common.collect.ImmutableMultimap;
import com.google.common.html.HtmlEscapers;
import jakarta.inject.Inject;
import java.util.stream.Stream;
import org.locationtech.jts.geom.Geometry;
import org.locationtech.jts.geom.Point;
import org.locationtech.jts.geom.prep.PreparedGeometryFactory;
import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.graph_builder.issue.api.DataImportIssue;
import org.opentripplanner.graph_builder.issue.api.DataImportIssueStore;
import org.opentripplanner.graph_builder.model.GraphBuilderModule;
import org.opentripplanner.street.geometry.GeometryUtils;
import org.opentripplanner.street.graph.Graph;
import org.opentripplanner.street.model.vertex.StreetVertex;
import org.opentripplanner.transit.model.site.AreaStop;
import org.opentripplanner.transit.service.TransitRepository;
import org.opentripplanner.utils.logging.ProgressTracker;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Iterates over all area stops in the stop and adds them to vertices that are suitable for boarding
 * flex trips.
 */
public class AreaStopsToVerticesMapper implements GraphBuilderModule {

  private static final Logger LOG = LoggerFactory.getLogger(AreaStopsToVerticesMapper.class);

  private final Graph graph;
  private final TransitRepository transitRepository;

  private final DataImportIssueStore issueStore;

  @Inject
  public AreaStopsToVerticesMapper(
    Graph graph,
    TransitRepository transitRepository,
    DataImportIssueStore issueStore
  ) {
    this.graph = graph;
    this.transitRepository = transitRepository;
    this.issueStore = issueStore;
  }

  @Override
  @SuppressWarnings("Convert2MethodRef")
  public void buildGraph() {
    if (!transitRepository.getSiteRepository().hasAreaStops()) {
      return;
    }

    ProgressTracker progress = ProgressTracker.track(
      "Add flex locations to street vertices",
      1,
      transitRepository.getSiteRepository().listAreaStops().size()
    );

    LOG.info(progress.startMessage());
    var results = transitRepository
      .getSiteRepository()
      .listAreaStops()
      .parallelStream()
      .flatMap(areaStop -> {
        var matchedVertices = matchingVerticesForStop(graph, areaStop).toList();
        if (matchedVertices.isEmpty()) {
          issueStore.add(new UnlinkedFlexAreaStop(areaStop));
        }
        // Keep lambda! A method-ref would cause incorrect class and line number to be logged
        progress.step(m -> LOG.info(m));
        return matchedVertices.stream();
      });

    ImmutableMultimap<StreetVertex, FeedScopedId> mappedResults = results.collect(
      ImmutableListMultimap.<
        MatchResult,
        StreetVertex,
        FeedScopedId
      >flatteningToImmutableListMultimap(MatchResult::vertex, mr -> Stream.of(mr.stop().getId()))
    );

    mappedResults.keySet().forEach(vertex -> {
      vertex.addAreaStops(mappedResults.get(vertex));
    });

    LOG.info(progress.completeMessage());
  }

  private static Stream<MatchResult> matchingVerticesForStop(Graph graph, AreaStop areaStop) {
    var geom = PreparedGeometryFactory.prepare(areaStop.getGeometry());
    return graph
      .findVertices(areaStop.getGeometry().getEnvelopeInternal())
      .stream()
      .filter(StreetVertex.class::isInstance)
      .map(StreetVertex.class::cast)
      .filter(StreetVertex::isEligibleForCarPickupDropoff)
      .filter(vertx -> {
        // The street index overselects, so need to check for exact geometry inclusion
        Point p = GeometryUtils.getGeometryFactory().createPoint(vertx.getCoordinate());
        return geom.intersects(p);
      })
      .map(vertx -> new MatchResult(vertx, areaStop));
  }

  /**
   * The result of an area stop being matched with a vertex.
   */
  private record MatchResult(StreetVertex vertex, AreaStop stop) {}

  private record UnlinkedFlexAreaStop(AreaStop stop) implements DataImportIssue {
    @Override
    public String getMessage() {
      return "Flexible stop area %s has no street vertex eligible for pickup or drop-off.".formatted(
        stop.getId()
      );
    }

    @Override
    public String getHTMLMessage() {
      return HtmlEscapers.htmlEscaper().escape(getMessage());
    }

    @Override
    public Geometry getGeometry() {
      return stop.getGeometry();
    }
  }
}
