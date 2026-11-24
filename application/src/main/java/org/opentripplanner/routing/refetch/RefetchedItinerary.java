package org.opentripplanner.routing.refetch;

import java.util.Objects;
import org.opentripplanner.model.plan.Itinerary;
import org.opentripplanner.routing.api.request.RouteRequest;

/**
 * An itinerary refetched from an
 * {@link org.opentripplanner.model.plan.itineraryreference.ItineraryReference}, with the request
 * it was refetched with. The request holds the values stored in the reference, so the refetched
 * itinerary can be given a reference of its own.
 */
public record RefetchedItinerary(Itinerary itinerary, RouteRequest routeRequest) {
  public RefetchedItinerary {
    Objects.requireNonNull(itinerary);
    Objects.requireNonNull(routeRequest);
  }
}
