package org.opentripplanner.routing.linking;

import com.google.common.collect.Sets;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;
import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.model.GenericLocation;
import org.opentripplanner.routing.api.request.via.ViaLocation;
import org.opentripplanner.routing.api.request.via.VisitViaLocation;
import org.opentripplanner.routing.api.response.InputField;
import org.opentripplanner.routing.api.response.RoutingError;
import org.opentripplanner.routing.api.response.RoutingErrorCode;
import org.opentripplanner.routing.error.RoutingValidationException;
import org.opentripplanner.routing.linking.internal.VertexCreationService;
import org.opentripplanner.routing.linking.internal.VertexCreationService.LocationType;
import org.opentripplanner.street.geometry.GeometryUtils;
import org.opentripplanner.street.graph.Graph;
import org.opentripplanner.street.linking.TemporaryVerticesContainer;
import org.opentripplanner.street.model.StreetMode;
import org.opentripplanner.street.model.vertex.TransitStopVertex;
import org.opentripplanner.street.model.vertex.Vertex;
import org.opentripplanner.street.search.TraverseMode;
import org.opentripplanner.transit.SiteResolver;

/**
 * This is a factory that is responsible for linking origin, destination and visit via locations
 * that contain coordinates to the Graph used in the A-Star search. This factory also validates that
 * it was possible to link the locations to the graph and throws {@link RoutingValidationException}
 * if it was not possible. The responsibility of cleaning up the temporary vertices and edges is on
 * the {@link TemporaryVerticesContainer}.
 */
public class LinkingContextFactory {

  private final Graph graph;
  private final VertexCreationService vertexCreationService;

  private final SiteResolver siteResolver;

  public LinkingContextFactory(
    Graph graph,
    VertexCreationService vertexCreationService,
    SiteResolver siteResolver
  ) {
    this.graph = graph;
    this.vertexCreationService = vertexCreationService;
    this.siteResolver = siteResolver;
  }

  /**
   * Links locations to the Graph used in the A-Star search. This method also validates that it was
   * possible to link the locations to the graph, and that locations visited directly one after
   * another are not at the same place, and throws {@link RoutingValidationException} if the
   * validation fails. The origin and destination can be at the same place if there are via
   * locations in between. The responsibility of cleaning up the temporary vertices and edges is on
   * the {@link TemporaryVerticesContainer}.
   */
  public LinkingContext create(
    TemporaryVerticesContainer container,
    LinkingContextRequest request
  ) {
    var from = request.from();
    var fromVertices = getFromVertices(container, request);
    var fromStopVertices = getStopVertices(request.from());
    var to = request.to();
    var toVertices = getToVertices(container, request);
    var toStopVertices = getStopVertices(request.to());
    var viaVerticesByLocation = getVerticesForViaLocationsWithCoordinates(container, request);
    var adjacentLocations = findAdjacentLinkedLocations(
      fromVertices,
      toVertices,
      request.viaLocations(),
      viaVerticesByLocation
    );
    checkIfVerticesFound(
      from,
      fromVertices,
      fromStopVertices,
      to,
      toVertices,
      toStopVertices,
      viaVerticesByLocation,
      adjacentLocations
    );
    addAdjustedEdges(container, adjacentLocations);
    return new LinkingContext(
      fromVertices,
      toVertices,
      viaVerticesByLocation,
      fromStopVertices,
      toStopVertices
    );
  }

  /// Get vertices or create a temporary vertex for a given GenericLocation
  public Set<Vertex> getOrCreateStreetVertices(
    TemporaryVerticesContainer container,
    GenericLocation location,
    LocationType locationType,
    StreetMode streetMode
  ) {
    return getStreetVerticesForLocation(container, location, EnumSet.of(streetMode), locationType);
  }

  private Set<Vertex> getFromVertices(
    TemporaryVerticesContainer container,
    LinkingContextRequest request
  ) {
    var from = request.from();
    if (from == null) {
      return Set.of();
    }
    var modes =
      request.accessMode() != StreetMode.NOT_SET
        ? EnumSet.of(request.accessMode())
        : EnumSet.noneOf(StreetMode.class);
    if (request.directMode() != StreetMode.NOT_SET) {
      modes.add(request.directMode());
    }
    return getStreetVerticesForLocation(container, from, modes, LocationType.FROM);
  }

  private Set<Vertex> getToVertices(
    TemporaryVerticesContainer container,
    LinkingContextRequest request
  ) {
    var to = request.to();
    if (to == null) {
      return Set.of();
    }
    var modes =
      request.egressMode() != StreetMode.NOT_SET
        ? EnumSet.of(request.egressMode())
        : EnumSet.noneOf(StreetMode.class);
    if (request.directMode() != StreetMode.NOT_SET) {
      modes.add(request.directMode());
    }
    return getStreetVerticesForLocation(container, to, modes, LocationType.TO);
  }

  private Map<GenericLocation, Set<Vertex>> getVerticesForViaLocationsWithCoordinates(
    TemporaryVerticesContainer container,
    LinkingContextRequest request
  ) {
    // The same location can be visited more than once, in which case the vertices are shared
    var visitViaLocationsWithCoordinates = request
      .viaLocations()
      .stream()
      .map(LinkingContextFactory::coordinateLocation)
      .filter(Objects::nonNull)
      .distinct()
      .toList();
    if (visitViaLocationsWithCoordinates.isEmpty()) {
      return Map.of();
    }
    var modes = EnumSet.noneOf(StreetMode.class);
    if (request.accessMode() != StreetMode.NOT_SET) {
      modes.add(request.accessMode());
    }
    if (request.egressMode() != StreetMode.NOT_SET) {
      modes.add(request.egressMode());
    }
    if (request.transferMode() != StreetMode.NOT_SET) {
      modes.add(request.transferMode());
    }
    if (request.directMode() != StreetMode.NOT_SET) {
      modes.add(request.directMode());
    }
    return visitViaLocationsWithCoordinates
      .stream()
      .collect(
        Collectors.toUnmodifiableMap(
          location -> location,
          location ->
            getStreetVerticesForLocation(
              container,
              location,
              modes,
              LocationType.VISIT_VIA_LOCATION
            )
        )
      );
  }

  private Set<TransitStopVertex> getStopVertices(GenericLocation location) {
    if (location != null && location.stopId() != null) {
      return findStopOrChildStopVertices(location.stopId());
    }
    return Set.of();
  }

  @Nullable
  private static GenericLocation coordinateLocation(ViaLocation viaLocation) {
    return viaLocation instanceof VisitViaLocation visitViaLocation
      ? visitViaLocation.coordinateLocation()
      : null;
  }

  /**
   * Finds the locations that are visited directly one after another, and that are both linked to
   * the street graph. The origin and the destination are only adjacent if there are no via
   * locations. Via locations without a coordinate are not linked, so the locations before and after
   * them are not adjacent.
   */
  private static List<AdjacentLocations> findAdjacentLinkedLocations(
    Set<Vertex> fromVertices,
    Set<Vertex> toVertices,
    List<ViaLocation> viaLocations,
    Map<GenericLocation, Set<Vertex>> viaVerticesByLocation
  ) {
    var adjacentLocations = new ArrayList<AdjacentLocations>();
    Set<Vertex> previous = fromVertices;
    for (var viaLocation : viaLocations) {
      var coordinateLocation = coordinateLocation(viaLocation);
      Set<Vertex> current =
        coordinateLocation == null ? null : viaVerticesByLocation.get(coordinateLocation);
      if (previous != null && current != null) {
        adjacentLocations.add(new AdjacentLocations(previous, current));
      }
      previous = current;
    }
    if (previous != null) {
      adjacentLocations.add(new AdjacentLocations(previous, toVertices));
    }
    return adjacentLocations;
  }

  /**
   * If adjacent locations are generated and lie along some of the same edges, we need to wire them
   * up along those edges so that we don't get odd circuitous routes for really short trips.
   */
  private void addAdjustedEdges(
    TemporaryVerticesContainer container,
    List<AdjacentLocations> adjacentLocations
  ) {
    for (var locations : adjacentLocations) {
      for (Vertex fromVertex : locations.previous()) {
        for (Vertex toVertex : locations.next()) {
          container.addEdgeCollection(SameEdgeAdjuster.adjust(fromVertex, toVertex, graph));
        }
      }
    }
  }

  /**
   * Gets a set of vertices corresponding to the location provided. It first tries to match one of
   * the stop or station types by id, and if not successful, it uses the coordinates if provided.
   */
  private Set<Vertex> getStreetVerticesForLocation(
    TemporaryVerticesContainer container,
    GenericLocation location,
    EnumSet<StreetMode> streetModes,
    LocationType type
  ) {
    // Differentiate between driving and non-driving, as driving is not available from transit stops
    List<TraverseMode> modes = streetModes
      .stream()
      .map(streetMode -> vertexCreationService.getTraverseModeForLinker(streetMode, type))
      .distinct()
      .toList();

    var results = new HashSet<Vertex>();
    if (location.stopId() != null) {
      if (!modes.stream().allMatch(TraverseMode::isDrivingIsh)) {
        results.addAll(getStreetVerticesForStop(location));
      }
      if (modes.stream().anyMatch(TraverseMode::isDrivingIsh)) {
        // Ensure that there is a car routable vertex (that can originate from stop's coordinate).
        var carRoutableVertex = getCarRoutableStreetVertex(container, location, type);
        carRoutableVertex.ifPresent(results::add);
      }
    }

    // If no vertices found from stop ID lookup and coordinates are available, use coordinates as fallback
    if (results.isEmpty() && location.getCoordinate() != null) {
      // Connect a temporary vertex from coordinate to graph
      results.add(
        vertexCreationService.createVertexFromCoordinate(
          container,
          location.getCoordinate(),
          location.label(),
          modes,
          type
        )
      );
    }

    return results;
  }

  private Set<Vertex> getStreetVerticesForStop(GenericLocation location) {
    // check if there is a stop by the given id
    var stopVertex = graph.findStopVertex(location.stopId());
    if (stopVertex.isPresent()) {
      return Set.of(stopVertex.get());
    }

    // station centroids may be used instead of child stop vertices for stations
    var centroidVertex = graph.findStationCentroidVertex(location.stopId());
    if (centroidVertex.isPresent()) {
      return Set.of(centroidVertex.get());
    }

    // in the regular case you want to resolve a (multi-modal) station into its child stops
    var childVertices = findStopOrChildStopVertices(location.stopId());
    if (!childVertices.isEmpty()) {
      return childVertices.stream().map(Vertex.class::cast).collect(Collectors.toUnmodifiableSet());
    }
    return Set.of();
  }

  /**
   * We need to use coordinates of the stop for cars as an alternative as not all stops are routable
   * with cars. For a station, multi-modal station or group of stations, the coordinate of the group
   * is used rather than those of its child stops.
   */
  private Optional<Vertex> getCarRoutableStreetVertex(
    TemporaryVerticesContainer container,
    GenericLocation location,
    LocationType type
  ) {
    return siteResolver
      .findCoordinate(location)
      .map(coordinate ->
        vertexCreationService.createVertexFromCoordinate(
          container,
          coordinate.asJtsCoordinate(),
          location.label(),
          List.of(TraverseMode.CAR),
          type
        )
      );
  }

  private void checkIfVerticesFound(
    GenericLocation from,
    Set<Vertex> fromVertices,
    Set<TransitStopVertex> fromStopVertices,
    @Nullable GenericLocation to,
    Set<Vertex> toVertices,
    Set<TransitStopVertex> toStopVertices,
    Map<GenericLocation, Set<Vertex>> viaVerticesByLocation,
    List<AdjacentLocations> adjacentLocations
  ) {
    List<RoutingError> routingErrors = new ArrayList<>();

    // check that vertices where found if from-location was specified
    if (
      !from.isOnBoard() &&
      fromStopVertices.isEmpty() &&
      isDisconnected(fromVertices, LocationType.FROM)
    ) {
      routingErrors.add(
        new RoutingError(getRoutingErrorCodeForDisconnected(from), InputField.FROM_PLACE)
      );
    }

    // check that vertices where found if to-location was specified
    if (to != null && toStopVertices.isEmpty() && isDisconnected(toVertices, LocationType.TO)) {
      routingErrors.add(
        new RoutingError(getRoutingErrorCodeForDisconnected(to), InputField.TO_PLACE)
      );
    }

    // check that vertices were found if visit via locations with coordinates were specified
    var viaErrors = viaVerticesByLocation
      .entrySet()
      .stream()
      .filter(entry -> isDisconnected(entry.getValue(), LocationType.VISIT_VIA_LOCATION))
      .map(entry ->
        new RoutingError(
          getRoutingErrorCodeForDisconnected(entry.getKey()),
          InputField.INTERMEDIATE_PLACE
        )
      )
      .toList();
    routingErrors.addAll(viaErrors);

    // If adjacent locations share any vertices, the user is already at the next location, and the
    // result is a trivial path. The origin and destination can be the same if there are via
    // locations in between.
    if (adjacentLocations.stream().anyMatch(AdjacentLocations::shareVertices)) {
      routingErrors.add(new RoutingError(RoutingErrorCode.WALKING_BETTER_THAN_TRANSIT, null));
    }

    if (!routingErrors.isEmpty()) {
      throw new RoutingValidationException(routingErrors);
    }
  }

  private static boolean isDisconnected(Set<Vertex> vertices, LocationType type) {
    Predicate<Vertex> isNotTransit = Predicate.not(TransitStopVertex.class::isInstance);
    Predicate<Vertex> hasNoIncoming = v -> v.getIncoming().isEmpty();
    Predicate<Vertex> hasNoOutgoing = v -> v.getOutgoing().isEmpty();

    // Not connected if linking did not create incoming/outgoing edges depending on the
    // location type.
    Predicate<Vertex> isNotConnected = switch (type) {
      case FROM -> hasNoOutgoing;
      case TO -> hasNoIncoming;
      case VISIT_VIA_LOCATION -> hasNoIncoming.or(hasNoOutgoing);
    };

    return vertices.stream().allMatch(isNotTransit.and(isNotConnected));
  }

  private RoutingErrorCode getRoutingErrorCodeForDisconnected(GenericLocation location) {
    Coordinate coordinate = location.getCoordinate();
    GeometryFactory gf = GeometryUtils.getGeometryFactory();
    return coordinate != null && graph.getConvexHull().disjoint(gf.createPoint(coordinate))
      ? RoutingErrorCode.OUTSIDE_BOUNDS
      : RoutingErrorCode.LOCATION_NOT_FOUND;
  }

  private Set<TransitStopVertex> findStopOrChildStopVertices(FeedScopedId stopId) {
    return siteResolver
      .findStopOrChildIds(stopId)
      .stream()
      .flatMap(id -> graph.findStopVertex(id).stream())
      .collect(Collectors.toUnmodifiableSet());
  }

  /**
   * The vertices of two locations that are visited directly one after another.
   */
  private static final class AdjacentLocations {

    private final Set<Vertex> previous;
    private final Set<Vertex> next;

    private AdjacentLocations(Set<Vertex> previous, Set<Vertex> next) {
      this.previous = previous;
      this.next = next;
    }

    Set<Vertex> previous() {
      return previous;
    }

    Set<Vertex> next() {
      return next;
    }

    boolean shareVertices() {
      return !Sets.intersection(previous, next).isEmpty();
    }
  }
}
