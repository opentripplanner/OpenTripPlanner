package org.opentripplanner.ext.realtimeresolver;

import java.util.List;
import java.util.Objects;
import java.util.stream.IntStream;
import org.jspecify.annotations.Nullable;
import org.opentripplanner.model.GenericLocation;
import org.opentripplanner.model.plan.Itinerary;
import org.opentripplanner.model.plan.Leg;
import org.opentripplanner.model.plan.leg.ScheduledTransitLeg;
import org.opentripplanner.model.plan.leg.ScheduledTransitLegBuilder;
import org.opentripplanner.model.plan.legreference.LegReference;
import org.opentripplanner.routing.api.request.RouteRequest;
import org.opentripplanner.routing.refetch.ItineraryRefetchException;
import org.opentripplanner.routing.refetch.ItineraryRefetchService;
import org.opentripplanner.service.shape.ShapeService;
import org.opentripplanner.service.transitalert.TransitAlertService;
import org.opentripplanner.transit.model.site.StopLocation;
import org.opentripplanner.transit.service.TransitService;

/**
 * Enriches scheduled itineraries with real-time data to reflect changes to previously planned
 * journeys. This helps users understand why a journey may no longer be feasible or optimal compared
 * to when it was originally searched
 */
public class RealtimeResolver {

  private final ItineraryRefetchService itineraryRefetchService;
  private final TransitService transitService;
  private final ShapeService shapeService;
  private final TransitAlertService transitAlertService;

  public RealtimeResolver(
    ItineraryRefetchService itineraryRefetchService,
    TransitService transitService,
    ShapeService shapeService,
    TransitAlertService transitAlertService
  ) {
    this.itineraryRefetchService = itineraryRefetchService;
    this.transitService = transitService;
    this.shapeService = shapeService;
    this.transitAlertService = transitAlertService;
  }

  /**
   * Loop through all itineraries and populate legs with real-time data using legReference from the
   * original leg
   */
  public static List<Itinerary> populateLegsWithRealtime(
    List<Itinerary> itineraries,
    ItineraryRefetchService itineraryRefetchService,
    TransitService transitService,
    ShapeService shapeService,
    TransitAlertService transitAlertService,
    RouteRequest routeRequest
  ) {
    return new RealtimeResolver(
      itineraryRefetchService,
      transitService,
      shapeService,
      transitAlertService
    ).addRealtimeInfo(itineraries, routeRequest);
  }

  public List<Itinerary> addRealtimeInfo(List<Itinerary> itineraries, RouteRequest routeRequest) {
    return itineraries
      .stream()
      .map(o -> decorateItinerary(o, routeRequest))
      .toList();
  }

  private Itinerary decorateItinerary(Itinerary itinerary, RouteRequest routeRequest) {
    if (itinerary.isFlaggedForDeletion()) {
      return itinerary;
    }

    List<LegReference> legReferences = itinerary
      .legs()
      .stream()
      .map(Leg::legReference)
      .filter(Objects::nonNull)
      .toList();

    GenericLocation fromLocation = getStreetLocation(itinerary.legs().getFirst(), true);
    GenericLocation toLocation = getStreetLocation(itinerary.legs().getLast(), false);

    Itinerary updatedItinerary = itinerary.copyOf().transformLegs(this::mapLeg).build();

    boolean hasItineraryStopsChanged = hasItineraryStopsChanged(updatedItinerary);

    // We only call itineraryRefetchService if any change has been made of stop places, due to performance reasons since refetch can be heavy.
    if (hasItineraryStopsChanged) {
      try {
        return itineraryRefetchService.refetchItinerary(
          fromLocation,
          toLocation,
          legReferences,
          routeRequest
        );
      } catch (ItineraryRefetchException e) {
        // The street legs cannot be found again, for example because a transfer or a rental
        // vehicle is missing. Keep the itinerary with realtime transit legs instead of failing
        // the whole plan.
        return updatedItinerary;
      }
    }
    return updatedItinerary;
  }

  private static boolean hasItineraryStopsChanged(Itinerary itinerary) {
    var legs = itinerary.legs();

    return IntStream.range(1, legs.size()).anyMatch(i -> {
      var legA = legs.get(i - 1);
      var legB = legs.get(i);

      StopLocation toStopLegA = legA.to().stop;
      StopLocation fromStopLegB = legB.from().stop;
      if (toStopLegA == null || fromStopLegB == null) {
        return false;
      }
      return !toStopLegA.getId().equals(fromStopLegB.getId());
    });
  }

  private Leg mapLeg(Leg leg) {
    var ref = leg.legReference();
    if (ref == null) {
      return leg;
    }

    // Only ScheduledTransitLeg has leg references atm, so this check is just to be future-proof
    if (!leg.isScheduledTransitLeg()) {
      return leg;
    }
    var realTimeLeg = ref.getLeg(transitService, shapeService, transitAlertService);
    if (realTimeLeg == null) {
      return leg;
    }
    return combineReferenceWithOriginal(
      realTimeLeg.asScheduledTransitLeg(),
      leg.asScheduledTransitLeg()
    );
  }

  private static Leg combineReferenceWithOriginal(
    ScheduledTransitLeg reference,
    ScheduledTransitLeg original
  ) {
    return new ScheduledTransitLegBuilder<>(reference)
      .withTransferFromPreviousLeg(original.transferFromPrevLeg())
      .withTransferToNextLeg(original.transferToNextLeg())
      .withGeneralizedCost(original.generalizedCost())
      .withAccessibilityScore(original.accessibilityScore())
      .build();
  }

  @Nullable
  private GenericLocation getStreetLocation(Leg leg, boolean from) {
    if (!leg.isStreetLeg()) {
      return null;
    }

    var place = from ? leg.from() : leg.to();

    if (place.stop != null) {
      return GenericLocation.fromStopId(place.stop.getId());
    }

    return GenericLocation.fromCoordinate(place.coordinate);
  }
}
