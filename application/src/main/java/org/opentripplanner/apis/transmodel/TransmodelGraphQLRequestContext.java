package org.opentripplanner.apis.transmodel;

import org.jspecify.annotations.Nullable;
import org.opentripplanner.ext.empiricaldelay.EmpiricalDelayService;
import org.opentripplanner.place.NearbyPlaceFinder;
import org.opentripplanner.place.NearbyStopFinder;
import org.opentripplanner.routing.api.RoutingService;
import org.opentripplanner.routing.api.request.RouteRequest;
import org.opentripplanner.routing.linking.LinkingContextFactory;
import org.opentripplanner.routing.services.TransitAlertService;
import org.opentripplanner.service.shape.ShapeService;
import org.opentripplanner.service.vehicleparking.VehicleParkingService;
import org.opentripplanner.service.vehiclerental.VehicleRentalService;
import org.opentripplanner.street.api.path.SerializableStreetPath;
import org.opentripplanner.street.graph.Graph;
import org.opentripplanner.street.service.StreetLimitationParametersService;
import org.opentripplanner.street.service.streetdetails.StreetDetailsService;
import org.opentripplanner.transit.service.TransitService;
import org.opentripplanner.transit.transfer.regular.RegularTransferRepositorySnapshot;
import org.opentripplanner.utils.lang.Sandbox;

/**
 * The per-HTTP-request context threaded through the Transmodel GraphQL API's data fetchers,
 * bundling the services a query may need (routing, transit, empirical delay, ...).
 * <p>
 * Implementations should resolve these dependencies lazily rather than up front: the production
 * implementation delegates to the request-scoped Dagger component, so a service is only constructed
 * if some data fetcher actually asks for it during that request. This interface also lets tests
 * substitute a plain, hand-built implementation (e.g. {@code
 * TestTransmodelGraphQLRequestContext}) without needing a Dagger component at all.
 */
public interface TransmodelGraphQLRequestContext {
  RoutingService routingService();

  TransitService transitService();

  ShapeService shapeService();

  TransitAlertService transitAlertService();

  @Nullable
  @Sandbox
  EmpiricalDelayService empiricalDelayService();

  RouteRequest defaultRouteRequest();

  VehicleRentalService vehicleRentalService();

  VehicleParkingService vehicleParkingService();

  Graph graph();

  /** The regular transfers of the snapshot of this request. */
  RegularTransferRepositorySnapshot<SerializableStreetPath, RouteRequest> regularTransfers();

  StreetDetailsService streetDetailsService();

  LinkingContextFactory linkingContextFactory();

  StreetLimitationParametersService streetLimitationParametersService();

  NearbyPlaceFinder nearbyPlaceFinder();

  NearbyStopFinder nearbyStopFinder();
}
