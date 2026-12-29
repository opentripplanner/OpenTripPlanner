package org.opentripplanner.routing.algorithm.raptoradapter.router.street;

import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.opentripplanner.ext.dataoverlay.configuration.DataOverlayParameterBindings;
import org.opentripplanner.ext.dataoverlay.routing.DataOverlayContext;
import org.opentripplanner.framework.application.OTPRequestTimeoutException;
import org.opentripplanner.model.plan.Itinerary;
import org.opentripplanner.routing.algorithm.mapping.StreetLegMapper;
import org.opentripplanner.routing.api.request.RouteRequest;
import org.opentripplanner.routing.api.request.via.VisitViaLocation;
import org.opentripplanner.routing.linking.LinkingContext;
import org.opentripplanner.street.api.search.DirectStreetSearch;
import org.opentripplanner.street.api.search.DirectStreetSearchRequest;
import org.opentripplanner.street.api.search.StreetVia;
import org.opentripplanner.street.graph.Graph;
import org.opentripplanner.street.model.StreetMode;
import org.opentripplanner.street.service.streetdetails.StreetDetailsService;
import org.opentripplanner.streetadapter.StreetSearchRequestMapper;
import org.opentripplanner.transit.service.TransitService;
import org.opentripplanner.transit.service.TransitServiceResolver;

/**
 * Generates "direct" street routes, i.e. those that do not use transit and are on the street
 * network for the entire itinerary. The street search itself, including visiting via locations,
 * is done by the {@link DirectStreetSearch} of the street module.
 *
 * @see DirectFlexRouter
 */
public class DirectStreetRouter {

  public static List<Itinerary> route(
    Graph graph,
    TransitService transitService,
    DirectStreetSearch directStreetSearch,
    StreetDetailsService streetDetailsService,
    @Nullable DataOverlayParameterBindings dataOverlayParameterBindings,
    RouteRequest request,
    LinkingContext linkingContext
  ) {
    if (!isSupported(request)) {
      return List.of();
    }
    OTPRequestTimeoutException.checkForTimeout();

    var mode = request.journey().direct().mode();
    var dataOverlayContexts = DataOverlayContext.listExtensionRequestContexts(
      request.preferences().system().dataOverlay(),
      dataOverlayParameterBindings
    );
    var streetRequest = StreetSearchRequestMapper.map(request)
      .withExtensionRequestContexts(dataOverlayContexts)
      .withMode(mode)
      .build();
    var searchRequest = DirectStreetSearchRequest.of()
      .withRequest(streetRequest)
      .withFrom(linkingContext.findVertices(request.from()))
      .withVias(mapVias(request, linkingContext))
      .withTo(linkingContext.findVertices(request.to()))
      .withMaxDuration(request.preferences().street().maxDirectDuration().valueOf(mode))
      .build();

    var streetLegMapper = new StreetLegMapper(
      new TransitServiceResolver(transitService),
      transitService.getTimeZone(),
      streetDetailsService,
      graph.ellipsoidToGeoidDifference
    );
    return directStreetSearch
      .findPath(searchRequest)
      .flatMap(path -> streetLegMapper.mapToItinerary(path, request, null))
      .stream()
      .toList();
  }

  /**
   * A direct street route requires a direct mode, and can only visit via locations with a
   * coordinate. Visiting a stop, or passing through it, requires transit.
   */
  public static boolean isSupported(RouteRequest request) {
    if (request.journey().direct().mode() == StreetMode.NOT_SET) {
      return false;
    }
    return request
      .listViaLocations()
      .stream()
      .allMatch(via -> via instanceof VisitViaLocation visit && visit.coordinate().isPresent());
  }

  private static List<StreetVia> mapVias(RouteRequest request, LinkingContext linkingContext) {
    return request
      .listVisitViaLocations()
      .stream()
      .map(via ->
        new StreetVia(
          linkingContext.findVertices(Objects.requireNonNull(via.coordinateLocation())),
          via.minimumWaitTime()
        )
      )
      .toList();
  }
}
