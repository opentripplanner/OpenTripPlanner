package org.opentripplanner.routing.refetch;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.opentripplanner.model.plan.TestItineraryBuilder.newItinerary;

import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.opentripplanner.model.GenericLocation;
import org.opentripplanner.model.plan.Place;
import org.opentripplanner.model.plan.itineraryreference.ItineraryReference;
import org.opentripplanner.model.plan.itineraryreference.ItineraryReferenceSerializer;
import org.opentripplanner.model.plan.legreference.LegReference;
import org.opentripplanner.model.plan.legreference.ScheduledTransitLegReference;
import org.opentripplanner.routing.api.request.RouteRequest;
import org.opentripplanner.routing.api.request.request.StreetRequest;
import org.opentripplanner.routing.api.request.via.PassThroughViaLocation;
import org.opentripplanner.routing.impl.TransitAlertServiceImpl;
import org.opentripplanner.routing.linking.LinkingContextFactory;
import org.opentripplanner.routing.linking.internal.VertexCreationService;
import org.opentripplanner.service.vehiclerental.GeofencingZoneService;
import org.opentripplanner.street.graph.Graph;
import org.opentripplanner.street.linking.VertexLinker;
import org.opentripplanner.street.linking.VisibilityMode;
import org.opentripplanner.street.model.StreetMode;
import org.opentripplanner.street.model.vertex.TransitStopVertex;
import org.opentripplanner.street.service.StreetLimitationParametersService;
import org.opentripplanner.streetadapter.StreetSearchRequestMapper;
import org.opentripplanner.transit.model.TransitTestEnvironment;
import org.opentripplanner.transit.model.TransitTestEnvironmentBuilder;
import org.opentripplanner.transit.model.TripInput;
import org.opentripplanner.transit.model.basic.TransitMode;
import org.opentripplanner.transit.model.site.RegularStop;
import org.opentripplanner.transit.service.TransitServiceResolver;
import org.opentripplanner.transit.transfer.regular.FixedRegularTransfers;

/**
 * UC1 acceptance test for a single scheduled-transit itinerary without access, egress or
 * transfers.
 *
 * <p>Proves the chain:
 * {@code Itinerary -> ItineraryReference -> encode -> decode -> RefetchItineraryService ->
 * same scheduled transit itinerary}.
 */
class ItineraryReferenceMapperTest {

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
    // Register stop vertices (no street edges) so RefetchItineraryService.findVertex(...) can
    // resolve the board/alight stops; access/egress street searches still fail (no edges to
    // reach them), which is what refetchUsesDecodedFromAndToLocations relies on.
    GRAPH.addVertex(
      TransitStopVertex.of().withId(STOP_A.getId()).withCoordinate(STOP_A.getCoordinate()).build()
    );
    GRAPH.addVertex(
      TransitStopVertex.of().withId(STOP_B.getId()).withCoordinate(STOP_B.getCoordinate()).build()
    );
    GRAPH.index();
  }

  @Test
  void roundTripSingleScheduledTransitLeg() {
    var refetchService = createRefetchService();
    var routeRequest = routeRequest();

    var originalItinerary = refetchService.refetchItinerary(
      null,
      null,
      List.of(legRef()),
      routeRequest
    );

    var reference = ItineraryReferenceMapper.toItineraryReference(originalItinerary, routeRequest);

    var encoded = ItineraryReferenceSerializer.encode(reference);
    assertNotNull(encoded);
    var decodedReference = ItineraryReferenceSerializer.decode(encoded);
    assertNotNull(decodedReference);

    var refetchRouteRequest = ItineraryReferenceMapper.toRouteRequest(
      decodedReference,
      routeRequest
    );
    var refetchedItinerary = refetchService.refetchItinerary(
      decodedReference.from(),
      decodedReference.to(),
      decodedReference.legReferences(),
      refetchRouteRequest
    );

    assertEquals(originalItinerary.toStr(), refetchedItinerary.toStr());
    assertEquals("A ~ BUS tripX 10:00 11:00 ~ B []", refetchedItinerary.toStr());
  }

  @ParameterizedTest
  @CsvSource({ "true,true", "true,false", "false,true" })
  void preservesEffectiveWalkPreferencesWhenRefetching(
    boolean wheelchair,
    boolean explicitOverride
  ) {
    var serverDefaults = RouteRequest.defaultValue()
      .copyOf()
      .withPreferences(preferences ->
        preferences
          .withWalk(walk -> walk.withSpeed(1.5).withReluctance(2.0).withSafetyFactor(0.8))
          .withWheelchair(wheelchairWalk ->
            wheelchairWalk.withSpeed(0.9).withReluctance(4.0).withSafetyFactor(0.7)
          )
      )
      .buildDefault();

    var requestBuilder = serverDefaults
      .copyOf()
      .withFrom(GenericLocation.fromStopId(STOP_A.getId()))
      .withTo(GenericLocation.fromStopId(STOP_B.getId()))
      .withJourney(journey -> journey.withWheelchair(wheelchair));

    if (explicitOverride) {
      requestBuilder.withPreferences(preferences ->
        preferences
          .withWalk(walk -> walk.withSpeed(1.2).withReluctance(3.0).withSafetyFactor(0.5))
          .withWheelchair(wheelchairWalk ->
            wheelchairWalk.withSpeed(1.2).withReluctance(3.0).withSafetyFactor(0.5)
          )
      );
    }
    var request = requestBuilder.buildRequest();
    var itinerary = createRefetchService().refetchItinerary(
      null,
      null,
      List.of(legRef()),
      routeRequest()
    );

    var reference = ItineraryReferenceMapper.toItineraryReference(itinerary, request);
    var decoded = ItineraryReferenceSerializer.decode(
      ItineraryReferenceSerializer.encode(reference)
    );
    var rebuilt = ItineraryReferenceMapper.toRouteRequest(decoded, serverDefaults);

    var actualOriginal = StreetSearchRequestMapper.map(request).build().walk();
    var actualRefetch = StreetSearchRequestMapper.map(rebuilt).build().walk();
    assertEquals(wheelchair, rebuilt.journey().wheelchair());
    if (explicitOverride) {
      assertAll(
        () -> assertEquals(1.2, actualOriginal.speed()),
        () -> assertEquals(3.0, actualOriginal.reluctance()),
        () -> assertEquals(0.5, actualOriginal.safetyFactor())
      );
    }
    assertAll(
      () -> assertEquals(actualOriginal.speed(), actualRefetch.speed(), "effective speed"),
      () ->
        assertEquals(
          actualOriginal.reluctance(),
          actualRefetch.reluctance(),
          "effective reluctance"
        ),
      () ->
        assertEquals(
          actualOriginal.safetyFactor(),
          actualRefetch.safetyFactor(),
          "effective safety factor"
        )
    );
  }

  @Test
  void itineraryWithoutTransitLegReferenceIsUnsupported() {
    var from = Place.forStop(STOP_A);
    var to = Place.forStop(STOP_B);

    var streetOnlyItinerary = newItinerary(from, 0).walk(200, to).build();

    assertThrows(UnsupportedItineraryReferenceException.class, () ->
      ItineraryReferenceMapper.toItineraryReference(streetOnlyItinerary, routeRequest())
    );
  }

  @Test
  void ignoresStreetLegsWhenExtractingTransitSpine() {
    var boardPlace = Place.forStop(STOP_A);
    var alightPlace = Place.forStop(STOP_B);

    // WALK -> BUS -> WALK: the walk (access/egress) legs have no LegReference and must be
    // ignored rather than making the whole itinerary unsupported.
    var itinerary = newItinerary(boardPlace, 0)
      .walk(200, boardPlace)
      .bus(1, 200, 300, alightPlace)
      .walk(200, alightPlace)
      .build();

    var expectedLegReference = itinerary.legs().get(1).legReference();
    assertNotNull(expectedLegReference);

    var reference = ItineraryReferenceMapper.toItineraryReference(itinerary, routeRequest());

    assertThat(reference.legReferences()).containsExactly(expectedLegReference);
  }

  @Test
  void toItineraryReferenceCapturesRoutingContextFromRouteRequest() {
    var refetchService = createRefetchService();
    var itinerary = refetchService.refetchItinerary(null, null, List.of(legRef()), routeRequest());

    var customRouteRequest = routeRequest()
      .copyOf()
      .withJourney(journey ->
        journey
          .withAccess(new StreetRequest(StreetMode.WALK))
          .withEgress(new StreetRequest(StreetMode.WALK))
          .withWheelchair(true)
      )
      .withPreferences(preferences ->
        preferences
          .withTransit(transit ->
            transit.withDefaultBoardSlackSec(60).withDefaultAlightSlackSec(30)
          )
          .withWalk(walk -> walk.withSpeed(2.5).withReluctance(3.0).withSafetyFactor(0.5))
      )
      .buildRequest();

    var reference = ItineraryReferenceMapper.toItineraryReference(itinerary, customRouteRequest);

    assertEquals(GenericLocation.fromStopId(STOP_A.getId()), reference.from());
    assertEquals(GenericLocation.fromStopId(STOP_B.getId()), reference.to());
    assertEquals(StreetMode.WALK, reference.accessMode());
    assertEquals(StreetMode.WALK, reference.egressMode());
    assertEquals(StreetMode.WALK, reference.transferMode());
    assertTrue(reference.wheelchair());
    assertEquals(Duration.ofSeconds(60), reference.boardSlack());
    assertEquals(Duration.ofSeconds(30), reference.alightSlack());
    assertEquals(2.5, reference.walkSpeed());
    assertEquals(3.0, reference.walkReluctance());
    assertEquals(0.5, reference.walkSafetyFactor());
  }

  /**
   * Per-mode board/alight slack overrides ({@code TransitMode.BUS}/{@code TransitMode.RAIL}) are
   * server-only: no supported API lets a client set them.
   * {@link ItineraryReference#boardSlack()}/{@link ItineraryReference#alightSlack()} are plain
   * {@link Duration}s, not {@code DurationForEnum}s, so they only capture the client-settable
   * default, per {@link ItineraryReference}'s class doc.
   */
  @Test
  void toItineraryReferenceDropsServerOnlyPerModeSlackOverrides() {
    var refetchService = createRefetchService();
    var itinerary = refetchService.refetchItinerary(null, null, List.of(legRef()), routeRequest());

    var routeRequestWithOverrides = routeRequest()
      .copyOf()
      .withPreferences(preferences ->
        preferences.withTransit(transit ->
          transit
            .withBoardSlack(b -> b.withDefaultSec(60).with(TransitMode.BUS, Duration.ofSeconds(90)))
            .withAlightSlack(b ->
              b.withDefaultSec(30).with(TransitMode.RAIL, Duration.ofSeconds(45))
            )
        )
      )
      .buildRequest();

    var reference = ItineraryReferenceMapper.toItineraryReference(
      itinerary,
      routeRequestWithOverrides
    );

    assertEquals(Duration.ofSeconds(60), reference.boardSlack());
    assertEquals(Duration.ofSeconds(30), reference.alightSlack());

    // Rebuilding with a *different* default request that has its own per-mode overrides proves
    // those overrides - not the ones from routeRequestWithOverrides above - are what ends up on
    // the rebuilt request, i.e. overrides are always read fresh from the current server config.
    var differentDefaultRequest = routeRequest()
      .copyOf()
      .withPreferences(preferences ->
        preferences.withTransit(transit ->
          transit.withBoardSlack(b ->
            b.withDefaultSec(60).with(TransitMode.BUS, Duration.ofSeconds(999))
          )
        )
      )
      .buildRequest();

    var rebuilt = ItineraryReferenceMapper.toRouteRequest(reference, differentDefaultRequest);

    assertEquals(
      Duration.ofSeconds(999),
      rebuilt.preferences().transit().boardSlack().valueOf(TransitMode.BUS)
    );
  }

  /**
   * The encoded values are the ones in effect when the itinerary was planned, so they replace the
   * current server defaults on refetch. Server-only settings that are not encoded, such as
   * {@code maxAccessEgressDuration}, keep the value of the current default request.
   */
  @Test
  void toRouteRequestOverlaysEncodedValuesOnTheCurrentDefaultRequest() {
    var reference = new ItineraryReference(
      List.of(legRef()),
      GenericLocation.fromStopId(STOP_A.getId()),
      GenericLocation.fromStopId(STOP_B.getId()),
      StreetMode.WALK,
      StreetMode.WALK,
      StreetMode.WALK,
      Duration.ofSeconds(60),
      Duration.ofSeconds(30),
      2.5,
      3.0,
      0.5,
      true
    );
    var currentDefault = RouteRequest.defaultValue()
      .copyOf()
      .withJourney(journey -> journey.withWheelchair(false))
      .withPreferences(preferences ->
        preferences
          .withTransit(transit ->
            transit.withDefaultBoardSlackSec(120).withDefaultAlightSlackSec(90)
          )
          .withWalk(walk -> walk.withSpeed(1.0).withReluctance(5.0))
          .withStreet(street ->
            street.withAccessEgress(accessEgress ->
              accessEgress.withMaxDuration(Duration.ofMinutes(12), Map.of())
            )
          )
      )
      .buildDefault();

    var rebuilt = ItineraryReferenceMapper.toRouteRequest(reference, currentDefault);

    var preferences = rebuilt.preferences();
    assertEquals(reference.from(), rebuilt.from());
    assertEquals(reference.to(), rebuilt.to());
    assertTrue(rebuilt.journey().wheelchair());
    assertEquals(Duration.ofSeconds(60), preferences.transit().boardSlack().defaultValue());
    assertEquals(Duration.ofSeconds(30), preferences.transit().alightSlack().defaultValue());
    assertEquals(2.5, preferences.walk().speed());
    assertEquals(3.0, preferences.walk().reluctance());
    assertEquals(0.5, preferences.walk().safetyFactor());
    assertEquals(
      Duration.ofMinutes(12),
      preferences.street().accessEgress().maxDuration().defaultValue()
    );
  }

  @Test
  void refetchUsesDecodedFromAndToLocations() {
    var refetchService = createRefetchService();

    // A coordinate that doesn't match a stop, on the edge-less test GRAPH, forces
    // RefetchItineraryService to attempt (and fail) a real access search - this only happens if
    // the reference's `from` is actually passed through, rather than always passing null as it
    // used to.
    var reference = new ItineraryReference(
      List.of(legRef()),
      GenericLocation.fromCoordinate(0, 0),
      null,
      StreetMode.WALK,
      StreetMode.WALK,
      StreetMode.WALK,
      Duration.ZERO,
      Duration.ZERO,
      1.3,
      2.0,
      1.0,
      false
    );

    var routeRequest = ItineraryReferenceMapper.toRouteRequest(reference, routeRequest());
    var e = assertThrows(RefetchItineraryException.class, () ->
      refetchService.refetchItinerary(
        reference.from(),
        reference.to(),
        reference.legReferences(),
        routeRequest
      )
    );
    assertEquals("Could not calculate access", e.getMessage());
  }

  /**
   * {@code LegReferenceSerializer} only produces {@link ScheduledTransitLegReference} today, but
   * {@code toRouteRequest}'s board/alight-stop fallback must not assume that holds for every
   * possible {@link org.opentripplanner.model.plan.legreference.LegReference} - a mismatch has to
   * make the {@code itinerary(id:)} query result {@code null}, not cause a
   * {@link ClassCastException}.
   */
  @Test
  void toRouteRequestRejectsUnsupportedLegReferenceTypeInsteadOfThrowingClassCastException() {
    var reference = new ItineraryReference(
      List.of((LegReference) (transitService, shapeService, transitAlertService) -> null),
      null,
      null,
      StreetMode.WALK,
      StreetMode.WALK,
      StreetMode.WALK,
      Duration.ZERO,
      Duration.ZERO,
      1.3,
      2.0,
      1.0,
      false
    );

    assertThrows(UnsupportedItineraryReferenceException.class, () ->
      ItineraryReferenceMapper.toRouteRequest(reference, routeRequest())
    );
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

  private RefetchItineraryService createRefetchService() {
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

    return new RefetchItineraryService(
      GRAPH,
      TRANSIT_ENV.transitService(),
      TRANSIT_ENV.shapeService(),
      new TransitAlertServiceImpl(),
      FixedRegularTransfers.of().snapshot(),
      null,
      linkingContextFactory,
      StreetLimitationParametersService.DEFAULT
    );
  }

  /**
   * {@code from}/{@code to} match the trip's board/alight stops exactly, so
   * {@code RefetchItineraryService.stopMatchesLocation} skips access/egress reconstruction - this
   * keeps the UC1 acceptance test independent of the (edge-less) test {@code GRAPH}.
   */
  private RouteRequest routeRequest() {
    return RouteRequest.of()
      .withFrom(GenericLocation.fromStopId(STOP_A.getId()))
      .withTo(GenericLocation.fromStopId(STOP_B.getId()))
      .buildRequest();
  }

  /**
   * In production the "default" request is the router-config default, which has no from/to at all
   * ({@link RouteRequest#defaultValue()}). {@code toRouteRequest} must therefore supply them from
   * the reference, otherwise {@code RouteRequest.validate()} rejects the rebuilt request with
   * {@code LOCATION_NOT_FOUND} and the refetch query fails for every real call.
   */
  @Test
  void toRouteRequestWorksWithARealDefaultRequest() {
    var reference = ItineraryReferenceMapper.toItineraryReference(
      createRefetchService().refetchItinerary(null, null, List.of(legRef()), routeRequest()),
      routeRequest()
    );

    var routeRequest = ItineraryReferenceMapper.toRouteRequest(
      reference,
      RouteRequest.defaultValue()
    );

    assertEquals(reference.from(), routeRequest.from());
    assertEquals(reference.to(), routeRequest.to());
  }

  /**
   * A reference may carry no from/to (they are optional). The rebuilt request still has to be
   * valid, so the board/alight stops of the transit spine are used as a fallback.
   */
  @Test
  void toRouteRequestFallsBackToTheTransitSpineStops() {
    var reference = new ItineraryReference(
      List.of(legRef()),
      null,
      null,
      StreetMode.WALK,
      StreetMode.WALK,
      StreetMode.WALK,
      Duration.ZERO,
      Duration.ZERO,
      1.3,
      2.0,
      1.0,
      false
    );

    var routeRequest = ItineraryReferenceMapper.toRouteRequest(
      reference,
      RouteRequest.defaultValue()
    );

    assertEquals(GenericLocation.fromStopId(STOP_A.getId()), routeRequest.from());
    assertEquals(GenericLocation.fromStopId(STOP_B.getId()), routeRequest.to());
  }

  /**
   * Only walk preferences are encoded, so a refetch with non-walk access, egress or transfer would
   * silently use the server's default bike/car preferences and could differ from the original
   * itinerary. Such itineraries get no reference.
   */
  @ParameterizedTest
  @CsvSource({
    "BIKE, WALK, WALK",
    "WALK, CAR, WALK",
    "WALK, WALK, BIKE",
    "BIKE_RENTAL, WALK, WALK",
  })
  void nonWalkStreetModeIsUnsupported(StreetMode access, StreetMode egress, StreetMode transfer) {
    var itinerary = createRefetchService().refetchItinerary(
      null,
      null,
      List.of(legRef()),
      routeRequest()
    );
    var request = routeRequest()
      .copyOf()
      .withJourney(journey ->
        journey
          .withAccess(new StreetRequest(access))
          .withEgress(new StreetRequest(egress))
          .withTransfer(new StreetRequest(transfer))
      )
      .buildRequest();

    assertThrows(UnsupportedItineraryReferenceException.class, () ->
      ItineraryReferenceMapper.toItineraryReference(itinerary, request)
    );
  }

  /** Via locations are not stored in the reference, so such an itinerary gets no reference. */
  @Test
  void viaLocationsAreUnsupported() {
    var itinerary = createRefetchService().refetchItinerary(
      null,
      null,
      List.of(legRef()),
      routeRequest()
    );
    var request = routeRequest()
      .copyOf()
      .withViaLocations(List.of(new PassThroughViaLocation("Via B", List.of(STOP_B.getId()))))
      .buildRequest();

    assertThrows(UnsupportedItineraryReferenceException.class, () ->
      ItineraryReferenceMapper.toItineraryReference(itinerary, request)
    );
  }

  /**
   * A {@link org.opentripplanner.model.plan.leg.FrequencyTransitLeg} is a
   * {@code ScheduledTransitLeg} and so passes the supported-leg-reference check, but frequency
   * trips are not in the timetable's trip-times index, so the leg could never be looked up again
   * on refetch. Such an itinerary must not get an id at all.
   */
  @Test
  void frequencyLegIsUnsupported() {
    var itinerary = newItinerary(Place.forStop(STOP_A), 0)
      .frequencyBus(1, 200, 300, Place.forStop(STOP_B))
      .build();

    assertThrows(UnsupportedItineraryReferenceException.class, () ->
      ItineraryReferenceMapper.toItineraryReference(itinerary, routeRequest())
    );
  }

  /**
   * Legs without a {@link org.opentripplanner.model.plan.legreference.LegReference} that are not
   * street legs (flex, carpool) must make the itinerary unsupported rather than being silently
   * dropped from the transit spine - a partially-encoded id would refetch a different trip.
   */
  @Test
  void nonStreetLegWithoutAReferenceIsUnsupported() {
    var boardPlace = Place.forStop(STOP_A);
    var alightPlace = Place.forStop(STOP_B);

    var itinerary = newItinerary(boardPlace, 0)
      .bus(1, 200, 300, alightPlace)
      .flex(400, 500, alightPlace)
      .build();

    assertThrows(UnsupportedItineraryReferenceException.class, () ->
      ItineraryReferenceMapper.toItineraryReference(itinerary, routeRequest())
    );
  }

  /**
   * An id with more legs than {@link ItineraryReference#MAX_LEG_REFERENCES} would be rejected when
   * decoded, so such an itinerary must not get an id at all.
   */
  @Test
  void itineraryWithTooManyTransitLegsIsUnsupported() {
    var stopA = Place.forStop(STOP_A);
    var stopB = Place.forStop(STOP_B);
    var builder = newItinerary(stopA, 0);
    for (int i = 0; i <= ItineraryReference.MAX_LEG_REFERENCES; i++) {
      builder.bus(i, i * 100, i * 100 + 50, i % 2 == 0 ? stopB : stopA);
    }
    var itinerary = builder.build();

    assertThrows(UnsupportedItineraryReferenceException.class, () ->
      ItineraryReferenceMapper.toItineraryReference(itinerary, routeRequest())
    );
  }
}
