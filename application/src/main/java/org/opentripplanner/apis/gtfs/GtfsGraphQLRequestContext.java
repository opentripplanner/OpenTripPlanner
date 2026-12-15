package org.opentripplanner.apis.gtfs;

import graphql.schema.GraphQLSchema;
import org.opentripplanner.place.NearbyPlaceFinder;
import org.opentripplanner.place.NearbyStopFinder;
import org.opentripplanner.routing.api.RoutingService;
import org.opentripplanner.routing.api.request.RouteRequest;
import org.opentripplanner.routing.fares.FareService;
import org.opentripplanner.routing.refetch.RefetchItineraryService;
import org.opentripplanner.routing.services.TransitAlertService;
import org.opentripplanner.service.realtimevehicles.RealtimeVehicleService;
import org.opentripplanner.service.shape.ShapeService;
import org.opentripplanner.service.vehicleparking.VehicleParkingService;
import org.opentripplanner.service.vehiclerental.VehicleRentalService;
import org.opentripplanner.street.api.path.SerializableStreetPath;
import org.opentripplanner.transfer.regular.FlexTransferService;
import org.opentripplanner.transit.service.TransitService;
import org.opentripplanner.transit.transfer.regular.RegularTransferRepositorySnapshot;

/**
 * The per-HTTP-request context threaded through the GTFS GraphQL API's data fetchers, bundling the
 * services a query may need (routing, transit, fares, realtime vehicles, ...).
 * <p>
 * Implementations should resolve these dependencies lazily rather than up front: the production
 * implementation delegates to the request-scoped Dagger component, so a service is only constructed
 * if some data fetcher actually asks for it during that request. This interface also lets tests
 * substitute a plain, hand-built implementation (e.g. {@code
 * TestGtfsGraphQLRequestContext}) without needing a Dagger component at all.
 */
public interface GtfsGraphQLRequestContext {
  RoutingService routingService();

  TransitService transitService();

  ShapeService shapeService();

  TransitAlertService transitAlertService();

  /** The flex transfers, from and to the area and group stops. */
  FlexTransferService transferService();

  /** The regular transfers of the snapshot of this request. */
  RegularTransferRepositorySnapshot<SerializableStreetPath, RouteRequest> regularTransfers();

  FareService fareService();

  VehicleRentalService vehicleRentalService();

  VehicleParkingService vehicleParkingService();

  RealtimeVehicleService realTimeVehicleService();

  GraphQLSchema schema();

  NearbyPlaceFinder nearbyPlaceFinder();

  NearbyStopFinder nearbyStopFinder();

  /**
   * Returns a clone of the default route request. The clone is necessary because one HTTP request
   * can lead to several GraphQL queries, for example through batch or alias queries.
   */
  RouteRequest defaultRouteRequest();

  /** Shared by every data fetcher that refetches an itinerary from a client-supplied id. */
  RefetchItineraryService refetchItineraryService();
}
