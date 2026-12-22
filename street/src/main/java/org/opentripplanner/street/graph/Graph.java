package org.opentripplanner.street.graph;

import com.google.common.annotations.VisibleForTesting;
import jakarta.inject.Inject;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.stream.StreamSupport;
import org.jspecify.annotations.Nullable;
import org.locationtech.jts.geom.Envelope;
import org.locationtech.jts.geom.Geometry;
import org.locationtech.jts.geom.LineString;
import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.service.vehiclerental.model.GeofencingZone;
import org.opentripplanner.street.Scope;
import org.opentripplanner.street.geometry.CompactElevationProfile;
import org.opentripplanner.street.geometry.GeometryUtils;
import org.opentripplanner.street.geometry.HilbertCurve;
import org.opentripplanner.street.model.edge.Edge;
import org.opentripplanner.street.model.edge.StreetEdge;
import org.opentripplanner.street.model.openinghours.OpeningHoursCalendarService;
import org.opentripplanner.street.model.vertex.StationCentroidVertex;
import org.opentripplanner.street.model.vertex.TransitStopVertex;
import org.opentripplanner.street.model.vertex.Vertex;
import org.opentripplanner.street.model.vertex.VertexLabel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * This is one of the main data structures in OpenTripPlanner. It represents a mathematical object
 * called a graph (https://en.wikipedia.org/wiki/Graph_theory) relative to which many routing
 * algorithms are defined. A graph is made up of vertices and edges. These are also referred to as
 * nodes and arcs or links, but in OTP we always use the vertices and edges terminology.
 * <p>
 * In OTP1, the Graph contained vertices and edges representing the entire transportation
 * network, including edges representing both street segments and public transit lines connecting
 * stops. In OTP2, the Graph edges now represent only the street network. Transit routing is
 * performed on other data structures suited to the Raptor algorithm (the TransitRepository). Some
 * transit-related vertices are still present in the Graph, specifically those representing transit
 * stops, entrances, and elevators. Their presence in the street graph creates a connection between
 * the two routable data structures (identifying where stops in the TransitRepository are located
 * relative to roads).
 * <p>
 * Other data structures related to street routing, such as elevation data and vehicle parking
 * information, are also collected here as fields of the Graph. For historical reasons the Graph
 * sometimes serves as a catch-all, as it used to be the root of the object tree representing the
 * whole transportation network. This use of the Graph object is being phased out and discouraged.
 * <p>
 * In some sense the Graph is just some indexes into a set of vertices. The Graph used to hold
 * lists of edges for each vertex, but those lists are now attached to the vertices themselves.
 * <p>
 * TODO RT_AB: I favor renaming to StreetGraph to emphasize what it represents. TG agreed in
 * review.
 */
public class Graph implements Serializable {

  private static final Logger LOG = LoggerFactory.getLogger(Graph.class);

  // Ideally we could just get rid of vertex labels, but they're used in tests and graph building.
  private final Map<VertexLabel, Vertex> vertices = new ConcurrentHashMap<>();

  @Nullable
  private final OpeningHoursCalendarService openingHoursCalendarService;

  private transient StreetIndex streetIndex;

  /** The convex hull of all the graph vertices. Generated at the time the Graph is built. */
  private Geometry convexHull = null;

  /**
   * Vehicle rental geofencing zones applied to the street graph during the graph build, by network.
   * The boundary markers derived from them live on the vertices; these are the zones themselves,
   * kept so the serve phase can index them for containment queries. Networks whose zones are
   * applied by an updater instead are absent here.
   */
  private final Map<String, Set<GeofencingZone>> vehicleRentalGeofencingZones =
    new ConcurrentHashMap<>();

  /** True if OSM data was loaded into this Graph. */
  public boolean hasStreets = false;

  /**
   * The difference in meters between the WGS84 ellipsoid height and geoid height at the graph's
   * center
   */
  public Double ellipsoidToGeoidDifference = 0.0;

  /** True if this graph contains elevation data. */
  public boolean hasElevation = false;

  /** If this graph contains elevation data, the minimum elevation value. Otherwise null. */
  public Double minElevation = null;

  /** If this graph contains elevation data, the maximum elevation value. Otherwise null. */
  public Double maxElevation = null;

  /**
   * The horizontal distance across the ground between successive elevation samples in
   * CompactElevationProfile.
   */
  // TODO refactoring transit model: remove  and instead always serialize directly from and to the
  //  static variable in CompactElevationProfile in SerializedGraphObject
  private double distanceBetweenElevationSamples;

  /**
   * Hack. I've tried three different ways of generating unique labels. Previously we were just
   * tolerating edge label collisions. For some reason we're repeatedly generating splits on the
   * same edge objects, despite a comment that said it was guaranteed there would only ever be one
   * split per edge. This is going to fail as soon as we load a base OSM graph and build transit on
   * top of it.
   */
  public long nextSplitNumber = 0;

  @Inject
  public Graph(@Nullable OpeningHoursCalendarService openingHoursCalendarService) {
    this.openingHoursCalendarService = openingHoursCalendarService;
  }

  /** Constructor for deserialization. */
  public Graph() {
    this(null);
  }

  /** Add the given vertex to the graph. */
  public void addVertex(Vertex v) {
    Vertex old = vertices.put(v.getLabel(), v);
    if (old != null) {
      if (old == v) {
        LOG.error("repeatedly added the same vertex: {}", v);
      } else {
        LOG.error(
          "duplicate vertex label in graph (added vertex to graph anyway): {}",
          v.getLabel()
        );
      }
    }
  }

  /**
   * Removes a permanent edge from the graph. This method is not thread-safe.
   *
   * @param e The edge to be removed
   */
  public void removeEdge(Edge e) {
    removeEdge(e, Scope.PERMANENT);
  }

  public void removeEdge(Edge e, Scope scope) {
    e.remove();
    if (streetIndex != null) {
      streetIndex.remove(e, scope);
    }
  }

  /**
   * Fetching a vertex by its by label. This is convenient in tests and such, but avoid using in
   * general.
   *
   * @see VertexLabel
   */
  @VisibleForTesting
  @Nullable
  public Vertex getVertex(VertexLabel label) {
    return vertices.get(label);
  }

  /**
   * Get all the vertices in the graph.
   */
  public Collection<Vertex> getVertices() {
    return this.vertices.values();
  }

  /**
   * Lazily iterate over the vertices in the graph of a certain class, without materializing an
   * intermediate collection. Can be reused/iterated over multiple times.
   * <p>
   * Use {@link ListUtils#ofIterable} to materialize a {@link List} if a {@link Collection} is
   * required (e.g. serialization).
   * <p>
   * THREAD SAFETY - This method does not support concurrent use. The behavior is undefined.
   */
  public <T extends Vertex> Iterable<T> findVertices(Class<T> cls) {
    return () -> this.getVertices().stream().filter(cls::isInstance).map(cls::cast).iterator();
  }

  /**
   * Return the vertex corresponding to the stop id, or null.
   */
  @Nullable
  public TransitStopVertex getStopVertex(FeedScopedId id) {
    requireIndex();
    return streetIndex.findStopVertex(id).orElse(null);
  }

  /**
   * If the {@code id} is a stop id return the corresponding vertex, otherwise return an empty
   * optional.
   */
  public Optional<TransitStopVertex> findStopVertex(FeedScopedId stopId) {
    requireIndex();
    return streetIndex.findStopVertex(stopId);
  }

  /**
   * If the {@code stopId} is a station id and it is configured to route to its center, return the
   * corresponding vertex, otherwise return an empty optional.
   */
  public Optional<StationCentroidVertex> findStationCentroidVertex(FeedScopedId stopId) {
    requireIndex();
    return streetIndex.findStationCentroidVertex(stopId);
  }

  /**
   * Lazily iterate over all the edges in the graph, derived from vertices on demand, without
   * materializing an intermediate collection. Can be reused/iterated over multiple times.
   * <p>
   * Use {@link ListUtils#ofIterable} to materialize a {@link List} if a {@link Collection} is
   * required (e.g. serialization).
   * <p>
   * THREAD SAFETY - This method does not support concurrent use. The behavior is undefined.
   */
  public Iterable<Edge> listEdges() {
    return () ->
      this.vertices
        .values()
        .stream()
        .flatMap(v -> v.getOutgoing().stream())
        .iterator();
  }

  /**
   * List all edges in the graph, grouped by from-vertex, with the vertices sorted along a Hilbert
   * curve of their coordinate. The outgoing edges of each vertex keep their current order.
   * <p>
   * Vertices that are close in space are, in most cases, also close in this list. The graph is
   * serialized in this order, which gives a memory layout where an A* expansion reads memory that
   * is close together. See {@code SerializedGraphObject}.
   * <p>
   * THREAD SAFETY - This method does not support concurrent use. The behavior is undefined.
   */
  public List<Edge> listEdgesInSpatialOrder() {
    var result = new ArrayList<Edge>();
    for (Vertex v : HilbertCurve.sort(vertices.values(), Vertex::getLon, Vertex::getLat)) {
      result.addAll(v.getOutgoing());
    }
    return result;
  }

  /**
   * Lazily iterate over all edges of a certain type in the graph, without materializing an
   * intermediate collection. Walks the vertices and yielding only the ones that are instances of
   * {@code clazz}.
   * <p>
   * The iterable may contain duplicates and can only be iterated once.
   * <p>
   * Note: Under concurrent modification this method may return edges that have been removed from
   * the graph or not return edges that have been added to the graph after this method has been
   * called.
   */
  public <T extends Edge> Iterable<T> findEdges(Class<T> clazz) {
    return StreamSupport.stream(listEdges().spliterator(), false)
      .filter(clazz::isInstance)
      .map(clazz::cast)::iterator;
  }

  public boolean containsVertex(Vertex v) {
    return v != null && vertices.get(v.getLabel()) == v;
  }

  public void remove(Vertex vertex) {
    vertices.remove(vertex.getLabel());
    if (streetIndex != null) {
      streetIndex.remove(vertex);
    }
  }

  public void removeIfUnconnected(Vertex v) {
    if (v.getDegreeIn() == 0 && v.getDegreeOut() == 0) {
      remove(v);
    }
  }

  public int countVertices() {
    return vertices.size();
  }

  /**
   * Find the total number of edges in this Graph. There are assumed to be no Edges in an incoming
   * edge list that are not in an outgoing edge list.
   *
   * @return number of outgoing edges in the graph
   */
  public int countEdges() {
    int ne = 0;
    for (Vertex v : getVertices()) {
      ne += v.getDegreeOut();
    }
    return ne;
  }

  /**
   * Perform indexing on vertices, edges and create transient data structures. This used to be done
   * in readObject methods upon deserialization, but stand-alone mode now allows passing graphs from
   * graph builder to server in memory, without a round trip through serialization.
   * <p>
   * <pre>
   * TODO OTP2 - Indexing the streetIndex is not something that should be delegated outside the
   *           - graph. This allows a module to index the streetIndex BEFORE another module add
   *           - something that should go into the index; Hence, inconsistent data.
   * </pre>
   */
  public void index() {
    LOG.info("Index street model...");
    streetIndex = new StreetIndex(this);
    LOG.info("Index street model complete.");
  }

  /**
   * Index this graph if it hasn't been already. If the index already exists, this is a no-op.
   * <p>
   * TODO: The indexing process (and the index itself) should be completely hidden from the
   * callers.
   */
  public void requestIndex() {
    if (streetIndex == null) {
      index();
    }
  }

  @Nullable
  public OpeningHoursCalendarService getOpeningHoursCalendarService() {
    return this.openingHoursCalendarService;
  }

  /**
   * Find all vertices inside the bounding box defined by {@code env}.
   */
  public Collection<Vertex> findVertices(Envelope env) {
    requireIndex();
    return streetIndex.findVertices(env);
  }

  /**
   * Find all permanent edges inside the bounding box defined by {@code env}.
   */
  public Collection<Edge> findEdges(Envelope env) {
    requireIndex();
    return streetIndex.findEdges(env);
  }

  /**
   * Find all edges with the given scope inside the bounding box defined by {@code env}.
   */
  public Collection<Edge> findEdges(Envelope env, Scope scope) {
    requireIndex();
    return streetIndex.findEdges(env, scope);
  }

  /**
   * Visit the spatial-index candidates for the edges with the given scope inside the bounding box
   * defined by {@code env}. Unlike {@link #findEdges(Envelope, Scope)} nothing is deduplicated or
   * collected: the consumer may see edges outside the envelope and may see the same edge more than
   * once. Intended for callers that keep only a few of many candidates, e.g. the vertex linker.
   */
  public void forEachEdgeCandidate(Envelope env, Scope scope, Consumer<? super Edge> consumer) {
    requireIndex();
    streetIndex.forEachEdgeCandidate(env, scope, consumer);
  }

  /**
   * Find all edges near the segments of the given line strings.
   */
  public Set<Edge> findEdgesAlongLineStrings(Collection<LineString> lineStrings, Scope scope) {
    requireIndex();
    return streetIndex.findEdgesAlongLineStrings(lineStrings, scope);
  }

  /**
   * Insert edge into the index with the give scope.
   */
  public void insert(StreetEdge edge, Scope scope) {
    requireIndex();
    streetIndex.insert(edge, scope);
  }

  /**
   * Calculates convexHull of all the vertices during build time
   */
  public void calculateConvexHull() {
    convexHull = GeometryUtils.makeConvexHull(getVertices(), Vertex::getCoordinate);
  }

  /**
   * @return calculated convexHull;
   */
  public Geometry getConvexHull() {
    return convexHull;
  }

  /**
   * Records the geofencing zones applied for a rental network during the graph build. Replaces any
   * earlier registration for the same network, which has exactly one source of zones.
   */
  public void setVehicleRentalGeofencingZones(String network, Collection<GeofencingZone> zones) {
    vehicleRentalGeofencingZones.put(network, Set.copyOf(zones));
  }

  /** The geofencing zones applied during the graph build, by rental network. */
  public Map<String, Set<GeofencingZone>> vehicleRentalGeofencingZones() {
    return Map.copyOf(vehicleRentalGeofencingZones);
  }

  public void initEllipsoidToGeoidDifference(double value, double lat, double lon) {
    this.ellipsoidToGeoidDifference = value;
    LOG.info(
      "Computed ellipsoid/geoid offset at ({}, {}) as {}",
      lat,
      lon,
      this.ellipsoidToGeoidDifference
    );
  }

  public double getDistanceBetweenElevationSamples() {
    return distanceBetweenElevationSamples;
  }

  public void setDistanceBetweenElevationSamples(double distanceBetweenElevationSamples) {
    this.distanceBetweenElevationSamples = distanceBetweenElevationSamples;
    CompactElevationProfile.setDistanceBetweenSamplesM(distanceBetweenElevationSamples);
  }

  private void requireIndex() {
    if (streetIndex == null) {
      throw new IllegalStateException("Graph must be indexed before querying.");
    }
  }
}
