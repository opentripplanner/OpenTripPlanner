package org.opentripplanner.routing.algorithm.raptoradapter.router.street;

import java.util.Collections;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.locationtech.jts.geom.Coordinate;
import org.opentripplanner.ext.dataoverlay.configuration.DataOverlayParameterBindings;
import org.opentripplanner.ext.dataoverlay.routing.DataOverlayContext;
import org.opentripplanner.framework.application.OTPRequestTimeoutException;
import org.opentripplanner.model.GenericLocation;
import org.opentripplanner.model.plan.Itinerary;
import org.opentripplanner.routing.api.request.RouteRequest;
import org.opentripplanner.routing.error.PathNotFoundException;
import org.opentripplanner.routing.linking.LinkingContext;
import org.opentripplanner.service.vehiclerental.VehicleRentalService;
import org.opentripplanner.street.graph.Graph;
import org.opentripplanner.street.model.StreetMode;
import org.opentripplanner.street.service.StreetLimitationParametersService;
import org.opentripplanner.street.service.streetdetails.StreetDetailsService;
import org.opentripplanner.transit.service.TransitService;

/**
 * Abstract class for generating "direct" street routes, i.e. those that do not use transit and are
 * on the street network for the entire itinerary. For flex routing, use {@link DirectFlexRouter}.
 * Follows template method pattern.
 */
public abstract class DirectStreetRouter {

  /**
   * @return direct street itineraries.
   */
  public List<Itinerary> route(
    Graph graph,
    TransitService transitService,
    StreetLimitationParametersService streetLimitationParametersService,
    VehicleRentalService vehicleRentalService,
    StreetDetailsService streetDetailsService,
    @Nullable DataOverlayParameterBindings dataOverlayParameterBindings,
    RouteRequest request,
    LinkingContext linkingContext
  ) {
    if (isRequestInvalidForRouting(request)) {
      return Collections.emptyList();
    }
    OTPRequestTimeoutException.checkForTimeout();

    var maxCarSpeed = streetLimitationParametersService.maxCarSpeed();
    var maxDistanceLimit = calculateDistanceMaxLimit(request, maxCarSpeed);
    if (!isStraightLineDistanceWithinLimit(linkingContext, request, maxDistanceLimit)) {
      return Collections.emptyList();
    }

    try {
      // we could also get a persistent router-scoped GraphPathFinder but there's no setup cost here
      var dataOverlayContexts = DataOverlayContext.listExtensionRequestContexts(
        request.preferences().system().dataOverlay(),
        dataOverlayParameterBindings
      );
      GraphPathFinder gpFinder = new GraphPathFinder(
        dataOverlayContexts,
        streetLimitationParametersService,
        vehicleRentalService
      );
      return findItineraries(
        graph,
        transitService,
        streetDetailsService,
        gpFinder,
        linkingContext,
        request
      );
    } catch (PathNotFoundException e) {
      return Collections.emptyList();
    }
  }

  /**
   * Checks that the route request is configured to allow direct street results.
   */
  abstract boolean isRequestInvalidForRouting(RouteRequest request);

  /**
   * Checks that as the crow flies distance between locations in the search are within the maximum
   * distance limit.
   */
  abstract boolean isStraightLineDistanceWithinLimit(
    LinkingContext linkingContext,
    RouteRequest request,
    double maxDistanceLimit
  );

  /**
   * Find an ordered set of graph paths between the locations in the request starting from the
   * origin and ending in the destination. If there are no via locations, there is exactly one path.
   * With via locations, there is one path between each location.
   */
  abstract List<Itinerary> findItineraries(
    Graph graph,
    TransitService transitService,
    StreetDetailsService streetDetailsService,
    GraphPathFinder graphPathFinder,
    LinkingContext linkingContext,
    RouteRequest request
  );

  static Coordinate getFirstCoordinateForLocation(
    LinkingContext context,
    GenericLocation location
  ) {
    return context.findVertices(location).iterator().next().getCoordinate();
  }

  /**
   * Calculates the maximum distance in meters based on the maxDirectStreetDuration and the fastest
   * mode available. This assumes that it is not possible to exceed the speed defined in the
   * RouteRequest.
   */
  static double calculateDistanceMaxLimit(RouteRequest request, float maxCarSpeed) {
    var preferences = request.preferences();
    StreetMode mode = request.journey().direct().mode();

    double durationLimit = preferences.street().maxDirectDuration().valueOf(mode).toSeconds();

    if (mode.includesDriving()) {
      return durationLimit * maxCarSpeed;
    }
    if (mode.includesBiking()) {
      return durationLimit * preferences.bike().speed();
    }
    if (mode.includesScooter()) {
      return durationLimit * preferences.scooter().speed();
    }
    if (mode.includesWalking()) {
      var walkSpeed = request.journey().wheelchair()
        ? preferences.wheelchair().speed()
        : preferences.walk().speed();
      return durationLimit * walkSpeed;
    }
    throw new IllegalStateException("Could not set max limit for StreetMode");
  }
}
