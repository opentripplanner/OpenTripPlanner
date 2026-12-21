package org.opentripplanner.routing.algorithm.raptoradapter.router.street;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.OptionalInt;
import java.util.Set;
import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.ext.taxi.TaxiService;
import org.opentripplanner.model.GenericLocation;
import org.opentripplanner.place.api.NearbyStop;
import org.opentripplanner.place.nearbystopfinder.StreetNearbyStopFinder;
import org.opentripplanner.routing.api.request.RouteRequest;
import org.opentripplanner.routing.api.request.request.StreetRequest;
import org.opentripplanner.routing.api.request.via.VisitViaLocation;
import org.opentripplanner.routing.linking.LinkingContext;
import org.opentripplanner.service.vehiclerental.GeofencingZoneService;
import org.opentripplanner.street.model.StreetMode;
import org.opentripplanner.street.model.edge.Edge;
import org.opentripplanner.street.model.edge.ExtensionRequestContext;
import org.opentripplanner.street.search.state.State;
import org.opentripplanner.street.service.StreetLimitationParametersService;
import org.opentripplanner.transit.service.TransitService;
import org.opentripplanner.transit.service.TransitServiceResolver;
import org.opentripplanner.utils.collection.ListUtils;

public class ViaAccessEgressRouter extends AccessEgressRouter {

  private final ViaDirectStreetRouter directRouter;

  ViaAccessEgressRouter() {
    this.directRouter = new ViaDirectStreetRouter();
  }

  @Override
  Collection<NearbyStop> findStreetAccessEgresses(
    RouteRequest request,
    StreetMode streetMode,
    Collection<ExtensionRequestContext> extensionRequestContexts,
    AccessEgressType accessOrEgress,
    Duration durationLimit,
    int maxStopCount,
    LinkingContext linkingContext,
    Set<FeedScopedId> ignoreStops,
    StreetLimitationParametersService streetLimitationParametersService,
    GeofencingZoneService geofencingZoneService,
    TransitService transitService,
    TaxiService taxiService
  ) {
    var accessEgressRequest = getViaFriendlyRequest(request);
    var firstVertices = accessOrEgress.isAccess()
      ? linkingContext.findVertices(accessEgressRequest.from())
      : linkingContext.findVertices(accessEgressRequest.to());
    var stopsFromFirstLocation = StreetNearbyStopFinder.of(null)
      .withIgnoreStops(ignoreStops)
      .withExtensionRequestContexts(extensionRequestContexts)
      .build()
      .findNearbyStops(
        firstVertices,
        accessEgressRequest,
        streetMode,
        accessOrEgress.isEgress(),
        durationLimit,
        maxStopCount
      );
    var filteredStopsFromFirstLocation =
      taxiService != null && streetMode == StreetMode.TAXI
        ? taxiService.filterNearbyStops(
            transitService,
            stopsFromFirstLocation,
            accessOrEgress,
            request
          )
        : stopsFromFirstLocation;
    var lastViaWithCoordinates = lastCoordinateViaLocationIndex(request, accessOrEgress);
    // There are no coordinate locations to route to/from
    if (lastViaWithCoordinates.isEmpty()) {
      return filteredStopsFromFirstLocation;
    }
    var siteResolver = new TransitServiceResolver(transitService);
    if (
      taxiService != null &&
      streetMode == StreetMode.TAXI &&
      !isTaxiSegmentCovered(request, accessOrEgress, siteResolver, taxiService)
    ) {
      return filteredStopsFromFirstLocation;
    }
    var graphPathFinder = new GraphPathFinder(
      extensionRequestContexts,
      streetLimitationParametersService,
      geofencingZoneService
    );
    var directRequest = getDirectRequest(
      request,
      streetMode,
      accessOrEgress,
      lastViaWithCoordinates.getAsInt()
    );
    return accessOrEgress.isAccess()
      ? findStreetAccesses(
          accessEgressRequest,
          directRequest,
          streetMode,
          extensionRequestContexts,
          filteredStopsFromFirstLocation,
          durationLimit,
          maxStopCount,
          linkingContext,
          ignoreStops,
          graphPathFinder
        )
      : findStreetEgresses(
          accessEgressRequest,
          directRequest,
          streetMode,
          extensionRequestContexts,
          filteredStopsFromFirstLocation,
          durationLimit,
          maxStopCount,
          linkingContext,
          ignoreStops,
          graphPathFinder
        );
  }

  private Collection<NearbyStop> findStreetAccesses(
    RouteRequest accessEgressRequest,
    RouteRequest directRequest,
    StreetMode streetMode,
    Collection<ExtensionRequestContext> extensionRequestContexts,
    Collection<NearbyStop> stopsFromFirstLocation,
    Duration durationLimit,
    int maxStopCount,
    LinkingContext linkingContext,
    Set<FeedScopedId> ignoreStops,
    GraphPathFinder graphPathFinder
  ) {
    var nearbyStops = new ArrayList<>(stopsFromFirstLocation);
    var paths = directRouter.findDepartAfterPaths(
      linkingContext,
      graphPathFinder,
      directRequest,
      true,
      true
    );
    var vias = accessEgressRequest.listViaLocationsWithCoordinates();
    var durationLeft = durationLimit;
    var i = 0;
    var accumulatedDistance = 0.0;
    var accumulatedEdges = new ArrayList<Edge>();
    var accumulatedLastStates = new ArrayList<State>();
    while (i < paths.size() && durationLeft.isPositive()) {
      var path = paths.get(i);
      accumulatedDistance += path.distanceMeters();
      accumulatedEdges.addAll(path.edges());
      accumulatedLastStates.add(path.lastState());
      durationLeft = durationLeft.minus(path.duration());
      var via = vias.get(i);
      var vertices = linkingContext.findVertices(via);
      var viaRequest = getViaRequest(accessEgressRequest, via, path.endTime());
      // TODO implement some algorithm for lowering the maximum stop count.
      var stopsFromVia = StreetNearbyStopFinder.of(null)
        .withIgnoreStops(ignoreStops)
        .withExtensionRequestContexts(extensionRequestContexts)
        .build()
        .findNearbyStops(
          vertices,
          viaRequest,
          getStreetModeFromVia(streetMode),
          false,
          durationLeft,
          maxStopCount
        );
      for (NearbyStop nearbyStop : stopsFromVia) {
        var distance = accumulatedDistance + nearbyStop.distance();
        var edges = ListUtils.combine(accumulatedEdges, nearbyStop.edges());
        var lastStates = ListUtils.combine(accumulatedLastStates, nearbyStop.finalStates());
        var adjustedStop = new NearbyStop(nearbyStop.stopId(), distance, edges, lastStates);
        nearbyStops.add(adjustedStop);
      }
      i += 1;
    }
    return nearbyStops;
  }

  private Collection<NearbyStop> findStreetEgresses(
    RouteRequest accessEgressRequest,
    RouteRequest directRequest,
    StreetMode streetMode,
    Collection<ExtensionRequestContext> extensionRequestContexts,
    Collection<NearbyStop> stopsFromFirstLocation,
    Duration durationLimit,
    int maxStopCount,
    LinkingContext linkingContext,
    Set<FeedScopedId> ignoreStops,
    GraphPathFinder graphPathFinder
  ) {
    var nearbyStops = new ArrayList<>(stopsFromFirstLocation);
    var paths = directRouter
      .findArriveByPaths(linkingContext, graphPathFinder, directRequest, true, true, true)
      .reversed();
    var vias = accessEgressRequest.listViaLocationsWithCoordinates().reversed();
    var durationLeft = durationLimit;
    var i = 0;
    var accumulatedDistance = 0.0;
    var accumulatedEdges = new ArrayList<Edge>();
    var accumulatedLastStates = new ArrayList<State>();
    while (i < paths.size() && durationLeft.isPositive()) {
      var path = paths.get(i);
      accumulatedDistance += path.distanceMeters();
      accumulatedEdges.addAll(path.edges().reversed());
      accumulatedLastStates.add(path.lastState());
      durationLeft = durationLeft.minus(path.duration());
      var via = vias.get(i);
      var vertices = linkingContext.findVertices(via);
      var viaRequest = getViaRequest(accessEgressRequest, via, path.startTime());
      // TODO implement some algorithm for lowering the maximum stop count.
      var stopsFromVia = StreetNearbyStopFinder.of(null)
        .withIgnoreStops(ignoreStops)
        .withExtensionRequestContexts(extensionRequestContexts)
        .build()
        .findNearbyStops(
          vertices,
          viaRequest,
          getStreetModeFromVia(streetMode),
          true,
          durationLeft,
          maxStopCount
        );
      for (NearbyStop nearbyStop : stopsFromVia) {
        var distance = accumulatedDistance + nearbyStop.distance();
        var edges = ListUtils.combine(accumulatedEdges, nearbyStop.edges().reversed());
        var lastStates = ListUtils.combine(accumulatedLastStates, nearbyStop.finalStates());
        var adjustedStop = new NearbyStop(
          nearbyStop.stopId(),
          distance,
          edges.reversed(),
          lastStates.reversed()
        );
        nearbyStops.add(adjustedStop);
      }
      i += 1;
    }
    return nearbyStops;
  }

  /**
   * @return the last index of the last consecutive via location from the beginning (access) or from
   * the end (egress), or empty if the first via location doesn't have a coordinate.
   */
  private OptionalInt lastCoordinateViaLocationIndex(RouteRequest request, AccessEgressType type) {
    var vias = type.isAccess() ? request.listViaLocations() : request.listViaLocations().reversed();
    int viaIndex = -1;
    for (int i = 0; i < vias.size(); i++) {
      if (vias.get(i) instanceof VisitViaLocation visit) {
        if (visit.coordinate().isPresent()) {
          viaIndex = i;
        } else {
          break;
        }
      } else {
        break;
      }
    }
    return viaIndex == -1 ? OptionalInt.empty() : OptionalInt.of(viaIndex);
  }

  /**
   * TODO we might want to continue on a vehicle if there is no wait time defined for a via point.
   */
  private RouteRequest getViaFriendlyRequest(RouteRequest originalRequest) {
    return originalRequest
      .copyOf()
      // TODO we might want to change this behaviour
      .withPreferences(preferences ->
        preferences
          .withBike(bike ->
            bike.withRental(rental -> rental.withAllowArrivingInRentedVehicleAtDestination(false))
          )
          .withScooter(scooter ->
            scooter.withRental(rental ->
              rental.withAllowArrivingInRentedVehicleAtDestination(false)
            )
          )
          .withCar(car ->
            car.withRental(rental -> rental.withAllowArrivingInRentedVehicleAtDestination(false))
          )
      )
      .buildRequest();
  }

  /**
   * A taxi is only used between the origin and the first via location (access) or between the last
   * via location and the destination (egress), so a single taxi provider has to cover both ends of
   * that segment.
   */
  private boolean isTaxiSegmentCovered(
    RouteRequest request,
    AccessEgressType type,
    TransitServiceResolver siteResolver,
    TaxiService taxiService
  ) {
    var vias = request.listViaLocations();
    var via = (VisitViaLocation) (type.isAccess() ? vias.getFirst() : vias.getLast());
    var viaCoordinate = via.coordinate().orElseThrow();
    var endpoint = siteResolver.findCoordinate(type.isAccess() ? request.from() : request.to());
    return endpoint
      .filter(wgsCoordinate ->
        type.isAccess()
          ? taxiService.isCoveredByCommonProvider(wgsCoordinate, viaCoordinate)
          : taxiService.isCoveredByCommonProvider(viaCoordinate, wgsCoordinate)
      )
      .isPresent();
  }

  private RouteRequest getDirectRequest(
    RouteRequest request,
    StreetMode streetMode,
    AccessEgressType type,
    int lastViaWithCoordinates
  ) {
    var originalVias = request.listViaLocations();
    // Filter out all via locations after the last consecutive one with coordinates
    var vias = type.isAccess()
      ? originalVias.subList(0, lastViaWithCoordinates + 1)
      : originalVias.subList(originalVias.size() - lastViaWithCoordinates - 1, originalVias.size());
    var mode = getStreetModeAfterOrigin(streetMode);
    var maxDuration = getMaxDuration(request, streetMode);
    return request
      .copyOf()
      .withJourney(journey -> journey.withDirect(new StreetRequest(mode)))
      .withPreferences(preferences ->
        preferences.withStreet(street ->
          street.withMaxDirectDuration(streetModeBuilder ->
            streetModeBuilder.with(mode, maxDuration)
          )
        )
      )
      .withViaLocations(vias)
      .withArriveBy(type.isEgress())
      .buildRequest();
  }

  private RouteRequest getViaRequest(RouteRequest request, GenericLocation via, Instant startTime) {
    return request.copyOf().withDateTime(startTime).withFrom(via).buildRequest();
  }

  /**
   * TODO we might want to continue on a vehicle if there is no wait time defined for a via point.
   */
  private StreetMode getStreetModeAfterOrigin(StreetMode mode) {
    if (mode.includesParking() || mode.includesRenting()) {
      return StreetMode.WALK;
    }
    return mode;
  }

  /**
   * Pickup modes (e.g. taxi) are only used between the origin and the first via location (access)
   * or between the last via location and the destination (egress), so the stops are reached from
   * the via locations by walking.
   */
  private StreetMode getStreetModeFromVia(StreetMode mode) {
    return mode.includesPickup() ? StreetMode.WALK : mode;
  }

  private Duration getMaxDuration(RouteRequest request, StreetMode streetMode) {
    return request.preferences().street().accessEgress().maxDuration().valueOf(streetMode);
  }
}
