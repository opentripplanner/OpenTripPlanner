package org.opentripplanner.apis.gtfs.datafetchers;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.opentripplanner.apis.support.graphql.DataFetchingSupport.executionContext;

import graphql.execution.DataFetcherResult;
import graphql.schema.DataFetchingEnvironment;
import graphql.schema.DataFetchingEnvironmentImpl;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.opentripplanner.apis.gtfs.TestGtfsGraphQLRequestContext;
import org.opentripplanner.model.GenericLocation;
import org.opentripplanner.model.plan.Itinerary;
import org.opentripplanner.model.plan.itineraryreference.ItineraryReference;
import org.opentripplanner.model.plan.itineraryreference.ItineraryReferenceSerializer;
import org.opentripplanner.model.plan.legreference.ScheduledTransitLegReference;
import org.opentripplanner.routing.api.request.RouteRequest;
import org.opentripplanner.routing.impl.TransitAlertServiceImpl;
import org.opentripplanner.routing.linking.LinkingContextFactory;
import org.opentripplanner.routing.linking.internal.VertexCreationService;
import org.opentripplanner.routing.refetch.ItineraryReferenceMapper;
import org.opentripplanner.routing.refetch.ItineraryRefetchService;
import org.opentripplanner.service.vehiclerental.GeofencingZoneService;
import org.opentripplanner.street.graph.Graph;
import org.opentripplanner.street.linking.VertexLinker;
import org.opentripplanner.street.linking.VisibilityMode;
import org.opentripplanner.street.model.StreetMode;
import org.opentripplanner.street.model.vertex.TransitStopVertex;
import org.opentripplanner.street.service.StreetLimitationParametersService;
import org.opentripplanner.transit.model.TransitTestEnvironment;
import org.opentripplanner.transit.model.TransitTestEnvironmentBuilder;
import org.opentripplanner.transit.model.TripInput;
import org.opentripplanner.transit.model.site.RegularStop;
import org.opentripplanner.transit.service.TransitServiceResolver;
import org.opentripplanner.transit.transfer.regular.FixedRegularTransfers;

/**
 * Focused test for {@link QueryTypeImpl#refetchItinerary}, the GTFS API's single-id refetch query
 * (#7878). Delegates entirely to the shared
 * {@link org.opentripplanner.routing.refetch.ItineraryReferenceMapper}/
 * {@link ItineraryRefetchService} core - see {@link ItineraryImplTest} for id exposure.
 */
class QueryTypeImplRefetchItineraryTest {

  private static final LocalDate SERVICE_DATE = LocalDate.of(2020, 3, 3);
  private static final TransitTestEnvironmentBuilder ENV_BUILDER = TransitTestEnvironment.of(
    SERVICE_DATE
  );
  private static final RegularStop STOP_A = ENV_BUILDER.stop("A");
  private static final RegularStop STOP_B = ENV_BUILDER.stop("B");
  private static final TransitTestEnvironment TRANSIT_ENV = ENV_BUILDER.addTrip(
    TripInput.of("tripX").addStop(STOP_A, "10:00").addStop(STOP_B, "11:00")
  ).build();

  private static final Graph GRAPH = new Graph();

  static {
    GRAPH.addVertex(
      TransitStopVertex.of().withId(STOP_A.getId()).withCoordinate(STOP_A.getCoordinate()).build()
    );
    GRAPH.addVertex(
      TransitStopVertex.of().withId(STOP_B.getId()).withCoordinate(STOP_B.getCoordinate()).build()
    );
    GRAPH.index();
  }

  private static final QueryTypeImpl SUBJECT = new QueryTypeImpl();
  private static final ItineraryImpl IMPL_FOR_ID = new ItineraryImpl();

  @Test
  void refetchesItineraryByEncodedId() throws Exception {
    var refetchService = itineraryRefetchService();
    var routeRequest = routeRequest();
    var legRef = legRef();

    var reference = ItineraryReferenceMapper.toItineraryReference(
      refetchService.refetchItinerary(null, null, List.of(legRef), routeRequest),
      routeRequest
    );
    var id = ItineraryReferenceSerializer.encode(reference);

    Object result = SUBJECT.refetchItinerary().get(environment(id, refetchService, routeRequest));

    assertEquals("A ~ BUS tripX 10:00 11:00 ~ B []", itineraryOf(result).toStr());
  }

  /**
   * The refetched itinerary must expose an {@code itineraryId} of its own, so a client can refresh
   * the same trip again. {@code ItineraryImpl#itineraryId} reads the route request from the local
   * context, which this query - unlike {@code planConnection} - has to put there itself.
   */
  @Test
  @SuppressWarnings("unchecked")
  void refetchedItineraryCarriesTheRouteRequestForItsOwnId() throws Exception {
    var refetchService = itineraryRefetchService();
    var routeRequest = routeRequest();

    var reference = ItineraryReferenceMapper.toItineraryReference(
      refetchService.refetchItinerary(null, null, List.of(legRef()), routeRequest),
      routeRequest
    );
    var id = ItineraryReferenceSerializer.encode(reference);

    Object result = SUBJECT.refetchItinerary().get(environment(id, refetchService, routeRequest));

    Map<String, ?> localContext = (Map<String, ?>) (
      (DataFetcherResult<?>) result
    ).getLocalContext();
    assertThat(localContext).containsKey(ItineraryImpl.ROUTE_REQUEST_CONTEXT_KEY);

    var secondId = IMPL_FOR_ID.itineraryId().get(
      DataFetchingEnvironmentImpl.newDataFetchingEnvironment(executionContext())
        .source(itineraryOf(result))
        .localContext(localContext)
        .build()
    );
    assertEquals(id, secondId);
  }

  @SuppressWarnings("unchecked")
  private static Itinerary itineraryOf(Object dataFetcherResult) {
    return ((DataFetcherResult<Itinerary>) dataFetcherResult).getData();
  }

  /**
   * The id holds no locale. Names in the refetched itinerary must be in the language of the
   * refetch request ({@code Accept-Language}), not the server default: {@code GraphQLUtils} reads
   * the {@code locale} put into the local context before it falls back to {@code Accept-Language}.
   */
  @Test
  @SuppressWarnings("unchecked")
  void refetchedItineraryUsesTheLocaleOfTheRefetchRequest() throws Exception {
    var refetchService = itineraryRefetchService();
    var serverDefault = routeRequest()
      .copyOf()
      .withPreferences(p -> p.withLocale(Locale.ENGLISH))
      .buildRequest();

    var reference = ItineraryReferenceMapper.toItineraryReference(
      refetchService.refetchItinerary(null, null, List.of(legRef()), serverDefault),
      serverDefault
    );
    var id = ItineraryReferenceSerializer.encode(reference);

    Object result = SUBJECT.refetchItinerary().get(
      environment(id, refetchService, serverDefault, Locale.GERMAN)
    );

    Map<String, ?> localContext = (Map<String, ?>) (
      (DataFetcherResult<?>) result
    ).getLocalContext();
    assertThat(localContext).containsEntry("locale", Locale.GERMAN);
    var routeRequest = (RouteRequest) localContext.get(ItineraryImpl.ROUTE_REQUEST_CONTEXT_KEY);
    assertEquals(Locale.GERMAN, routeRequest.preferences().locale());
  }

  @Test
  void invalidIdReturnsNull() throws Exception {
    var itinerary = SUBJECT.refetchItinerary().get(
      environment("this-is-not-a-valid-id", itineraryRefetchService(), routeRequest())
    );

    assertNull(itinerary);
  }

  @Test
  void invalidFiniteWalkSpeedReturnsNullInsteadOfThrowing() throws Exception {
    var reference = new ItineraryReference(
      List.of(legRef()),
      null,
      null,
      StreetMode.WALK,
      StreetMode.WALK,
      StreetMode.WALK,
      Duration.ofSeconds(0),
      Duration.ofSeconds(0),
      -1,
      2.0,
      1.0,
      false
    );
    var id = ItineraryReferenceSerializer.encode(reference);

    var itinerary = SUBJECT.refetchItinerary().get(
      environment(id, itineraryRefetchService(), routeRequest())
    );

    assertNull(itinerary);
  }

  private ScheduledTransitLegReference legRef() {
    var tripData = TRANSIT_ENV.tripData("tripX");
    var stops = tripData.tripPattern().getStops();
    return new ScheduledTransitLegReference(
      tripData.trip().getId(),
      SERVICE_DATE,
      stops.indexOf(STOP_A),
      stops.indexOf(STOP_B),
      STOP_A.getId(),
      STOP_B.getId(),
      null
    );
  }

  private static ItineraryRefetchService itineraryRefetchService() {
    var vertexCreationService = new VertexCreationService(
      new VertexLinker(
        GRAPH,
        GeofencingZoneService.EMPTY,
        VisibilityMode.TRAVERSE_AREA_EDGES,
        10,
        false
      )
    );
    var linkingContextFactory = new LinkingContextFactory(
      GRAPH,
      vertexCreationService,
      new TransitServiceResolver(TRANSIT_ENV.transitService())
    );
    return new ItineraryRefetchService(
      GRAPH,
      TRANSIT_ENV.transitService(),
      TRANSIT_ENV.shapeService(),
      new TransitAlertServiceImpl(),
      FixedRegularTransfers.of().snapshot(),
      null,
      linkingContextFactory,
      StreetLimitationParametersService.DEFAULT,
      GeofencingZoneService.EMPTY
    );
  }

  private static RouteRequest routeRequest() {
    return RouteRequest.of()
      .withFrom(GenericLocation.fromStopId(STOP_A.getId()))
      .withTo(GenericLocation.fromStopId(STOP_B.getId()))
      .buildRequest();
  }

  private static DataFetchingEnvironment environment(
    String id,
    ItineraryRefetchService itineraryRefetchService,
    RouteRequest defaultRouteRequest
  ) {
    return environment(
      id,
      itineraryRefetchService,
      defaultRouteRequest,
      defaultRouteRequest.preferences().locale()
    );
  }

  private static DataFetchingEnvironment environment(
    String id,
    ItineraryRefetchService itineraryRefetchService,
    RouteRequest defaultRouteRequest,
    Locale requestLocale
  ) {
    return DataFetchingEnvironmentImpl.newDataFetchingEnvironment(executionContext())
      .arguments(Map.of("id", id))
      .locale(requestLocale)
      .context(
        new TestGtfsGraphQLRequestContext(
          null,
          null,
          null,
          null,
          null,
          null,
          null,
          null,
          null,
          null,
          null,
          null,
          null,
          defaultRouteRequest,
          itineraryRefetchService
        )
      )
      .build();
  }
}
