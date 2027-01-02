package org.opentripplanner.service.vehiclerental.street.geofencing;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.Envelope;
import org.locationtech.jts.geom.Geometry;
import org.locationtech.jts.geom.LineString;
import org.locationtech.jts.geom.MultiLineString;
import org.locationtech.jts.geom.Point;
import org.locationtech.jts.geom.prep.PreparedGeometry;
import org.locationtech.jts.geom.prep.PreparedGeometryFactory;
import org.opentripplanner.service.vehiclerental.GeofencingZoneService;
import org.opentripplanner.service.vehiclerental.model.GeofencingZone;
import org.opentripplanner.service.vehiclerental.street.VehicleRentalPlaceVertex;
import org.opentripplanner.street.geometry.GeometryUtils;
import org.opentripplanner.street.model.edge.Edge;
import org.opentripplanner.street.model.edge.StreetEdge;
import org.opentripplanner.street.model.vertex.Vertex;

/**
 * Applies geofencing zone restrictions to the street graph. For restricted zones,
 * {@link GeofencingBoundaryExtension} is applied to boundary-crossing vertices for state-based zone
 * tracking. When {@code requireDropOffInsideBusinessArea} is false, boundary extensions are not
 * created for business-area-only zones, disabling boundary enforcement while keeping the zones in
 * the index for geometry queries and debug tiles.
 */
public class GeofencingZoneApplier {

  private final Function<Collection<LineString>, Set<Edge>> findEdgesAlongLineStrings;
  private final Function<Envelope, Collection<Edge>> findEdgesForEnvelope;
  private final boolean requireDropOffInsideBusinessArea;

  public GeofencingZoneApplier(
    Function<Collection<LineString>, Set<Edge>> findEdgesAlongLineStrings,
    Function<Envelope, Collection<Edge>> findEdgesForEnvelope,
    boolean requireDropOffInsideBusinessArea
  ) {
    this.findEdgesAlongLineStrings = findEdgesAlongLineStrings;
    this.findEdgesForEnvelope = findEdgesForEnvelope;
    this.requireDropOffInsideBusinessArea = requireDropOffInsideBusinessArea;
  }

  /** Vertices for marker cleanup and the complete set of zones for the network's spatial index. */
  public record Result(Set<Vertex> boundaryVertices, Set<GeofencingZone> zones) {
    public Result {
      boundaryVertices = Set.copyOf(boundaryVertices);
      zones = Set.copyOf(zones);
    }
  }

  /**
   * Pre-resolves the initial geofencing zones for each vehicle rental vertex by querying the
   * repository.
   *
   * <p>
   * Reads through {@link GeofencingZoneService} so a vertex is seeded whichever phase produced
   * its network's zones, including zones applied during graph build, which the updater does not
   * recompute.
   *
   * <p>
   * A rental vertex belongs to exactly one network, so only that network's index is queried.
   * Other networks' zones are not inert: {@code DeferredForkHandler} and
   * {@code NetworkCommitmentHandler} read the zone set without filtering by the state's network.
   *
   * <p>
   * A zone without boundary markers can never leave {@code currentZones}. A permissive pickup
   * zone could therefore override a later ban for the entire ride. Preserve restrictions at
   * pickup even when the zone has no crossings.
   */
  public static void preResolveVertexZones(
    Collection<VehicleRentalPlaceVertex> vertices,
    GeofencingZoneService zoneService,
    boolean requireDropOffInsideBusinessArea
  ) {
    for (var vertex : vertices) {
      var network = vertex.getStation().network();
      Set<GeofencingZone> initial = zoneService
        .findZonesContaining(vertex.getCoordinate(), network)
        .stream()
        .filter(z -> requireDropOffInsideBusinessArea || !z.isBusinessArea())
        .filter(z -> z.hasBoundaryMarkers() || z.hasRestriction())
        .map(GeofencingZone::forPickup)
        .collect(Collectors.toUnmodifiableSet());
      vertex.setInitialGeofencingZones(initial);
    }
  }

  /**
   * Identifies boundary-crossing edges and applies {@link GeofencingBoundaryExtension}. A
   * boundary-crossing edge has one vertex inside the zone and one outside. Uses vertex coordinates
   * to detect crossings without decompressing the compact edge geometry.
   */
  public Result applyGeofencingZones(Collection<GeofencingZone> zones) {
    var verticesUpdated = new HashSet<Vertex>();
    var indexedZones = new HashSet<GeofencingZone>();
    var gf = GeometryUtils.getGeometryFactory();
    var reusablePoint = gf.createPoint(new Coordinate(0, 0));

    for (GeofencingZone zone : zones) {
      var applied = zone.withBoundaryMarkers(false);
      if (!requireDropOffInsideBusinessArea && zone.isBusinessArea()) {
        indexedZones.add(applied);
        continue;
      }
      var geom = zone.geometry();
      var preparedZone = PreparedGeometryFactory.prepare(geom);
      var zoneBBox = geom.getEnvelopeInternal();

      // Query edges near the zone boundary rather than the full bounding box.
      // For zones with large bboxes (e.g. world-spanning polygons from GBFS data),
      // querying the full bbox would return millions of irrelevant interior edges.
      Collection<Edge> candidates = getBoundaryEdgeCandidates(geom.getBoundary());

      // Cache vertex containment per zone. Edges share vertices (typically 3-4 edges per
      // vertex), so caching avoids redundant PreparedGeometry.covers() calls.
      var vertexInZone = new HashMap<Vertex, Boolean>();

      for (var e : candidates) {
        if (e instanceof StreetEdge streetEdge) {
          applied = addBoundaryIfCrossing(
            streetEdge,
            applied,
            zoneBBox,
            preparedZone,
            reusablePoint,
            vertexInZone,
            verticesUpdated
          );
        }
      }
      indexedZones.add(applied);
    }
    return new Result(verticesUpdated, indexedZones);
  }

  /**
   * Find candidate edges near a zone boundary. Uses per-segment spatial queries along the boundary
   * line strings instead of a single bounding box query, which avoids returning millions of
   * interior edges for zones with large geographic extent.
   */
  private Collection<Edge> getBoundaryEdgeCandidates(Geometry boundary) {
    if (boundary instanceof LineString ring) {
      return findEdgesAlongLineStrings.apply(List.of(ring));
    } else if (boundary instanceof MultiLineString mls) {
      return findEdgesAlongLineStrings.apply(GeometryUtils.getLineStrings(mls));
    } else {
      return findEdgesForEnvelope.apply(boundary.getEnvelopeInternal());
    }
  }

  private static GeofencingZone addBoundaryIfCrossing(
    StreetEdge streetEdge,
    GeofencingZone zone,
    Envelope zoneBBox,
    PreparedGeometry preparedZone,
    Point reusablePoint,
    Map<Vertex, Boolean> vertexInZone,
    Set<Vertex> verticesUpdated
  ) {
    var fromVertex = streetEdge.getFromVertex();
    var toVertex = streetEdge.getToVertex();

    boolean fromInZone = vertexInZone.computeIfAbsent(fromVertex, v ->
      isVertexInZone(v.getCoordinate(), zoneBBox, preparedZone, reusablePoint)
    );
    boolean toInZone = vertexInZone.computeIfAbsent(toVertex, v ->
      isVertexInZone(v.getCoordinate(), zoneBBox, preparedZone, reusablePoint)
    );

    if (fromInZone != toInZone) {
      var marked = zone.withBoundaryMarkers(true);
      fromVertex.addGeofencingBoundary(new GeofencingBoundaryExtension(marked, toInZone));
      toVertex.addGeofencingBoundary(new GeofencingBoundaryExtension(marked, !toInZone));
      verticesUpdated.add(fromVertex);
      verticesUpdated.add(toVertex);
      return marked;
    }
    return zone;
  }

  private static boolean isVertexInZone(
    Coordinate coord,
    Envelope zoneBBox,
    PreparedGeometry preparedZone,
    Point reusablePoint
  ) {
    if (!zoneBBox.contains(coord)) {
      return false;
    }
    reusablePoint.getCoordinateSequence().setOrdinate(0, 0, coord.x);
    reusablePoint.getCoordinateSequence().setOrdinate(0, 1, coord.y);
    reusablePoint.geometryChanged();
    return preparedZone.covers(reusablePoint);
  }
}
