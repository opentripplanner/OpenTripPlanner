package org.opentripplanner.routing.algorithm.raptoradapter.router.street;

import java.util.List;
import org.jspecify.annotations.Nullable;
import org.opentripplanner.ext.dataoverlay.configuration.DataOverlayParameterBindings;
import org.opentripplanner.ext.dataoverlay.routing.DataOverlayContext;
import org.opentripplanner.framework.application.OTPRequestTimeoutException;
import org.opentripplanner.model.plan.Itinerary;
import org.opentripplanner.routing.algorithm.mapping.StreetLegMapper;
import org.opentripplanner.routing.api.request.RouteRequest;
import org.opentripplanner.routing.linking.LinkingContext;
import org.opentripplanner.street.api.search.DirectStreetSearch;
import org.opentripplanner.street.api.search.DirectStreetSearchRequest;
import org.opentripplanner.street.graph.Graph;
import org.opentripplanner.street.model.StreetMode;
import org.opentripplanner.street.service.streetdetails.StreetDetailsService;
import org.opentripplanner.streetadapter.StreetSearchRequestMapper;
import org.opentripplanner.transit.service.TransitService;
import org.opentripplanner.transit.service.TransitServiceResolver;

/**
 * Generates "direct" street routes, i.e. those that do not use transit and are on the street
 * network for the entire itinerary. The street search itself is done by the
 * {@link DirectStreetSearch} of the street module.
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
    if (request.journey().direct().mode() == StreetMode.NOT_SET) {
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
}
