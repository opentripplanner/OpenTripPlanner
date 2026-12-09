package org.opentripplanner.standalone.configure;

import dagger.Subcomponent;
import graphql.schema.GraphQLSchema;
import org.jspecify.annotations.Nullable;
import org.opentripplanner.apis.gtfs.GtfsApiParameters;
import org.opentripplanner.apis.gtfs.GtfsGraphQLRequestContext;
import org.opentripplanner.apis.gtfs.configure.GtfsSchema;
import org.opentripplanner.apis.transmodel.TransmodelAPIParameters;
import org.opentripplanner.apis.transmodel.TransmodelGraphQLRequestContext;
import org.opentripplanner.apis.transmodel.configure.TransmodelSchema;
import org.opentripplanner.core.model.transaction.TransactionScope;
import org.opentripplanner.ext.empiricaldelay.EmpiricalDelayService;
import org.opentripplanner.ext.geocoder.LuceneIndex;
import org.opentripplanner.ext.ojp.parameters.OjpApiParameters;
import org.opentripplanner.ext.ojp.parameters.TriasApiParameters;
import org.opentripplanner.place.api.NearbyStop;
import org.opentripplanner.routing.api.RoutingService;
import org.opentripplanner.routing.api.request.RouteRequest;
import org.opentripplanner.routing.fares.FareService;
import org.opentripplanner.routing.linking.LinkingContextFactory;
import org.opentripplanner.routing.refetch.ItineraryRefetchService;
import org.opentripplanner.routing.services.TransitAlertService;
import org.opentripplanner.service.realtimevehicles.RealtimeVehicleService;
import org.opentripplanner.service.shape.ShapeService;
import org.opentripplanner.service.vehicleparking.VehicleParkingService;
import org.opentripplanner.service.vehiclerental.VehicleRentalService;
import org.opentripplanner.service.worldenvelope.WorldEnvelopeService;
import org.opentripplanner.standalone.api.HttpRequestScoped;
import org.opentripplanner.standalone.config.DebugUiConfig;
import org.opentripplanner.standalone.config.routerconfig.VectorTileConfig;
import org.opentripplanner.street.graph.Graph;
import org.opentripplanner.street.service.StreetLimitationParametersService;
import org.opentripplanner.street.service.streetdetails.StreetDetailsService;
import org.opentripplanner.transfer.regular.FlexTransferService;
import org.opentripplanner.transit.elevatorstatus.ElevatorStatusService;
import org.opentripplanner.transit.service.TransitService;
import org.opentripplanner.transit.transfer.regular.RegularTransferRepositorySnapshot;
import org.opentripplanner.transit.transfer.regular.api.report.RegularTransferCacheReport;

/**
 * A Dagger subcomponent scoped to the lifetime of one HTTP request. Every binding here is derived
 * from a single {@link TransactionScope} captured once per {@link Builder#build()}, so they are
 * guaranteed to be consistent with each other — no possibility of a mid-request update being
 * visible to one binding but not another.
 * <p>
 * Build one instance per actual HTTP request (never reuse across requests, never share across
 * concurrent requests) — see issue #7441.
 */
@HttpRequestScoped
@Subcomponent(modules = { RequestScopedModule.class })
public interface RequestScopedFactory {
  TransactionScope transactionScope();

  TransitService transitService();

  Graph graph();

  RouteRequest defaultRouteRequest();

  VehicleParkingService vehicleParkingService();

  @Nullable
  LuceneIndex luceneIndex();

  DebugUiConfig debugUiConfig();

  WorldEnvelopeService worldEnvelopeService();

  VehicleRentalService vehicleRentalService();

  StreetDetailsService streetDetailsService();

  FlexTransferService transferService();

  RegularTransferRepositorySnapshot<NearbyStop, RouteRequest> regularTransfers();

  RegularTransferCacheReport regularTransferCacheReport();

  ElevatorStatusService elevatorStatusService();

  VectorTileConfig vectorTileConfig();

  GtfsApiParameters gtfsApiParameters();

  TransmodelAPIParameters transmodelAPIParameters();

  @Nullable
  @TransmodelSchema
  GraphQLSchema transmodelGraphQLSchema();

  LinkingContextFactory linkingContextFactory();

  OjpApiParameters ojpApiParameters();

  TriasApiParameters triasApiParameters();

  RoutingService routingService();

  TransitAlertService transitAlertService();

  FareService fareService();

  RealtimeVehicleService realtimeVehicleService();

  ShapeService shapeService();

  @Nullable
  @GtfsSchema
  GraphQLSchema gtfsSchema();

  StreetLimitationParametersService streetLimitationParametersService();

  @Nullable
  EmpiricalDelayService empiricalDelayService();

  TransmodelGraphQLRequestContext transmodelRequestContext();

  GtfsGraphQLRequestContext gtfsRequestContext();

  ItineraryRefetchService itineraryRefetchService();

  @Subcomponent.Builder
  interface Builder {
    RequestScopedFactory build();
  }
}
