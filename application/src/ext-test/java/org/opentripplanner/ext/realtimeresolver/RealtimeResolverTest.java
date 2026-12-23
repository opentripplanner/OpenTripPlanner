package org.opentripplanner.ext.realtimeresolver;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.opentripplanner.routing.refetch.ItineraryRefetchServiceTest.createRegularTransfers;
import static org.opentripplanner.routing.refetch.ItineraryRefetchServiceTest.staySeated;

import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.opentripplanner.core.model.basic.Cost;
import org.opentripplanner.model.GenericLocation;
import org.opentripplanner.model.plan.Itinerary;
import org.opentripplanner.model.plan.Leg;
import org.opentripplanner.model.plan.Place;
import org.opentripplanner.model.plan.leg.ScheduledTransitLeg;
import org.opentripplanner.model.plan.leg.StreetLeg;
import org.opentripplanner.place.api.NearbyStop;
import org.opentripplanner.routing.alertpatch.AlertCalendar;
import org.opentripplanner.routing.alertpatch.EntitySelector;
import org.opentripplanner.routing.alertpatch.TransitAlert;
import org.opentripplanner.routing.api.request.RouteRequest;
import org.opentripplanner.routing.linking.LinkingContextFactory;
import org.opentripplanner.routing.linking.internal.VertexCreationService;
import org.opentripplanner.routing.refetch.ItineraryRefetchService;
import org.opentripplanner.routing.refetch.ItineraryRefetchServiceTest;
import org.opentripplanner.service.transitalert.TransitAlertService;
import org.opentripplanner.service.transitalert.TransitAlertServiceTestFactory;
import org.opentripplanner.service.vehiclerental.GeofencingZoneService;
import org.opentripplanner.street.graph.Graph;
import org.opentripplanner.street.linking.VertexLinker;
import org.opentripplanner.street.linking.VisibilityMode;
import org.opentripplanner.street.model.edge.Edge;
import org.opentripplanner.street.search.TraverseMode;
import org.opentripplanner.street.service.StreetLimitationParametersService;
import org.opentripplanner.street.service.streetdetails.StreetDetailsService;
import org.opentripplanner.street.service.streetdetails.model.InclinedEdgeLevelInfo;
import org.opentripplanner.street.service.streetdetails.model.Level;
import org.opentripplanner.transit.model.TransitTestEnvironment;
import org.opentripplanner.transit.model.TransitTestEnvironmentBuilder;
import org.opentripplanner.transit.model.TripInput;
import org.opentripplanner.transit.model.TripOnDateDataFetcher;
import org.opentripplanner.transit.model.site.RegularStop;
import org.opentripplanner.transit.repository.DefaultTimetableRepository;
import org.opentripplanner.transit.repository.ScheduledTimetableData;
import org.opentripplanner.transit.service.DefaultTransitService;
import org.opentripplanner.transit.service.NoopSiteResolver;
import org.opentripplanner.transit.service.TransitRepository;
import org.opentripplanner.transit.transfer.regular.RegularTransferRepositorySnapshot;
import org.opentripplanner.updater.spi.UpdateResult;
import org.opentripplanner.updater.trip.siri.SiriTestHelper;
import org.opentripplanner.utils.time.TimeUtils;

class RealtimeResolverTest {

  // Setup transit
  private static final LocalDate SERVICE_DATE = LocalDate.of(2020, 3, 3);
  private static final TransitTestEnvironmentBuilder ENV_BUILDER = TransitTestEnvironment.of(
    SERVICE_DATE
  );
  private static final RegularStop STOP_A = ENV_BUILDER.stopAtStation("A", "StationA");
  private static final RegularStop STOP_B = ENV_BUILDER.stop("B");
  private static final RegularStop STOP_C = ENV_BUILDER.stop("C");
  private static final RegularStop STOP_D = ENV_BUILDER.stop("D");
  private static final RegularStop STOP_E = ENV_BUILDER.stop("E");

  private static final TransitTestEnvironmentBuilder TRANSIT_ENV = ENV_BUILDER.addTrip(
    TripInput.of("trip1")
      .withWithTripOnServiceDate("trip1")
      .addStop(STOP_A, "10:00")
      .addStop(STOP_B, "11:00")
      .addStop(STOP_D, "12:00")
  )
    .addTrip(
      TripInput.of("trip2")
        .withWithTripOnServiceDate("trip2")
        .addStop(STOP_B, "12:00")
        .addStop(STOP_C, "13:00")
        .addStop(STOP_D, "14:00")
    )
    .addTrip(TripInput.of("trip3").addStop(STOP_C, "12:30").addStop(STOP_D, "13:30"))
    .addTrip(
      TripInput.of("trip4")
        .withWithTripOnServiceDate("trip4")
        .addStop(STOP_C, "08:30")
        .addStop(STOP_D, "09:30")
    )
    .addTrip(
      TripInput.of("trip5")
        .withWithTripOnServiceDate("trip5")
        .addStop(STOP_A, "11:05")
        .addStop(STOP_B, "11:20")
    )
    .addTrip(
      TripInput.of("trip6")
        .withWithTripOnServiceDate("trip6")
        .addStop(STOP_B, "11:20")
        .addStop(STOP_C, "11:40")
    )
    .addTrip(
      TripInput.of("trip7")
        .withWithTripOnServiceDate("trip7")
        .addStop(STOP_D, "15:00")
        .addStop(STOP_E, "16:00")
    );

  // Setup street
  private static final ItineraryRefetchServiceTest.GraphBuilder G =
    ItineraryRefetchServiceTest.GraphBuilder.of();

  private static final ItineraryRefetchServiceTest.VertexRef V1 = G.vertex();
  private static final ItineraryRefetchServiceTest.VertexRef VA = G.linkStop(STOP_A);
  private static final ItineraryRefetchServiceTest.VertexRef VB = G.linkStop(STOP_B);
  private static final ItineraryRefetchServiceTest.VertexRef VC = G.linkStop(STOP_C);
  private static final ItineraryRefetchServiceTest.VertexRef VD = G.linkStop(STOP_D);
  private static final ItineraryRefetchServiceTest.VertexRef V2 = G.vertex();

  static {
    V1.street(VA).meters(10);
    V2.street(VD).meters(10);

    VB.street(VC).meters(20);
  }

  private static final Graph GRAPH = G.build();

  // Setup transfers
  private static final RegularTransferRepositorySnapshot<
    NearbyStop,
    RouteRequest
  > REGULAR_TRANSFERS = createRegularTransfers(STOP_B, STOP_C, GRAPH);

  @Test
  void populateLegsWithNoRealTime() {
    var transitEnv = TRANSIT_ENV.build();
    var refetchService = createRefetchService(TransitAlertServiceTestFactory.empty(), transitEnv);
    TripOnDateDataFetcher trip1 = transitEnv.tripData("trip1");
    TripOnDateDataFetcher trip2 = transitEnv.tripData("trip4");

    ScheduledTransitLeg busLeg = buildScheduledTransitLeg(trip1, 0, 1, transitEnv);

    ScheduledTransitLeg trainLeg = buildScheduledTransitLeg(trip2, 0, 1, transitEnv);

    var from = Place.forStop(STOP_B);
    var to = Place.forStop(STOP_C);

    var walkLeg = walkLeg(
      from,
      to,
      busLeg.endTime().plusMinutes(1),
      busLeg.endTime().plusMinutes(10)
    );

    var itinerary = Itinerary.ofScheduledTransit(List.of(busLeg, walkLeg, trainLeg))
      .withGeneralizedCost(Cost.ZERO)
      .build();

    List<Itinerary> itineraries = RealtimeResolver.populateLegsWithRealtime(
      List.of(itinerary),
      refetchService,
      transitEnv.transitService(),
      transitEnv.shapeService(),
      TransitAlertServiceTestFactory.empty(),
      routeRequest()
    );

    List<Leg> legs = itineraries.getFirst().legs();
    assertEquals(3, legs.size());
    assertEquals("2020-03-03T10:00+01:00[Europe/Paris]", legs.getFirst().startTime().toString());
    assertEquals("2020-03-03T11:00+01:00[Europe/Paris]", legs.getFirst().endTime().toString());
    assertEquals("2020-03-03T08:30+01:00[Europe/Paris]", legs.getLast().startTime().toString());
    assertEquals("2020-03-03T09:30+01:00[Europe/Paris]", legs.getLast().endTime().toString());
  }

  @Test
  void populateLegsWithRealTimeAndChangeQuay() {
    var transitEnv = TRANSIT_ENV.build();
    var refetchService = createRefetchService(TransitAlertServiceTestFactory.empty(), transitEnv);
    TripOnDateDataFetcher trip1 = transitEnv.tripData("trip1");
    TripOnDateDataFetcher trip2 = transitEnv.tripData("trip4");

    var siri = SiriTestHelper.of(transitEnv);

    var updates = siri
      .etBuilder()
      .withDatedVehicleJourneyRef("trip1")
      .withEstimatedCalls(builder ->
        builder
          .call(STOP_A)
          .departAimedExpected("10:00", "10:10")
          .call(STOP_B)
          .arriveAimedExpected("11:00", "11:12")
          .departAimedExpected("11:00", "11:12")
          .call(STOP_D)
          .arriveAimedExpected("12:00", "12:15")
      )
      .buildEstimatedTimetableDeliveries();
    UpdateResult updateResult = siri.applyEstimatedTimetable(updates);
    assertEquals(1, updateResult.successful());

    ScheduledTransitLeg busLeg = buildScheduledTransitLeg(trip1, 0, 1, transitEnv);

    ScheduledTransitLeg trainLeg = buildScheduledTransitLeg(trip2, 0, 1, transitEnv);

    var from = Place.forStop(STOP_B);
    var to = Place.forStop(STOP_D);

    var walkLeg = walkLeg(
      from,
      to,
      busLeg.startTime().plusMinutes(1),
      busLeg.endTime().plusMinutes(10)
    );

    var itinerary = Itinerary.ofScheduledTransit(List.of(busLeg, walkLeg, trainLeg))
      .withGeneralizedCost(Cost.ZERO)
      .build();

    List<Itinerary> itineraries = RealtimeResolver.populateLegsWithRealtime(
      List.of(itinerary),
      refetchService,
      transitEnv.transitService(),
      transitEnv.shapeService(),
      TransitAlertServiceTestFactory.empty(),
      routeRequest()
    );

    List<Leg> legs = itineraries.getFirst().legs();
    assertEquals(3, legs.size());

    //Realtime on first leg
    assertEquals("2020-03-03T10:10+01:00[Europe/Paris]", legs.getFirst().startTime().toString());
    assertEquals("2020-03-03T11:12+01:00[Europe/Paris]", legs.getFirst().endTime().toString());
    assertEquals(STOP_A.getId(), legs.getFirst().from().stop.getId());
    assertEquals(STOP_B.getId(), legs.getFirst().to().stop.getId());

    //Assert that refetch has updated leg data with realtime data
    assertEquals(
      "2020-03-03T11:12+01:00[Europe/Paris]",
      Objects.requireNonNull(legs.get(1)).startTime().toString()
    );
    assertEquals(
      "2020-03-03T11:12:10+01:00[Europe/Paris]",
      Objects.requireNonNull(legs.get(1)).endTime().toString()
    );

    assertEquals(STOP_B.getId(), legs.get(1).from().stop.getId());
    assertEquals(STOP_C.getId(), legs.get(1).to().stop.getId());

    //No realtime on last leg
    assertEquals("2020-03-03T08:30+01:00[Europe/Paris]", legs.getLast().startTime().toString());
    assertEquals("2020-03-03T09:30+01:00[Europe/Paris]", legs.getLast().endTime().toString());
    assertEquals(STOP_C.getId(), legs.getLast().from().stop.getId());
    assertEquals(STOP_D.getId(), legs.getLast().to().stop.getId());
  }

  /**
   * A stop change makes the resolver refetch the itinerary. If the refetch fails, here because
   * there is no transfer from B to D, the itinerary keeps its legs, with realtime data on its
   * transit legs, instead of failing the whole plan.
   */
  @Test
  void keepsTheItineraryIfItCannotBeRefetched() {
    var transitEnv = TRANSIT_ENV.build();
    var refetchService = createRefetchService(TransitAlertServiceTestFactory.empty(), transitEnv);
    var siri = SiriTestHelper.of(transitEnv);
    var updates = siri
      .etBuilder()
      .withDatedVehicleJourneyRef("trip1")
      .withEstimatedCalls(builder ->
        builder
          .call(STOP_A)
          .departAimedExpected("10:00", "10:10")
          .call(STOP_B)
          .arriveAimedExpected("11:00", "11:12")
          .departAimedExpected("11:00", "11:12")
          .call(STOP_D)
          .arriveAimedExpected("12:00", "12:15")
      )
      .buildEstimatedTimetableDeliveries();
    assertEquals(1, siri.applyEstimatedTimetable(updates).successful());
    var busLeg = buildScheduledTransitLeg(transitEnv.tripData("trip1"), 0, 1, transitEnv);
    var nextLeg = buildScheduledTransitLeg(transitEnv.tripData("trip7"), 0, 1, transitEnv);
    var walkLeg = walkLeg(
      Place.forStop(STOP_B),
      Place.forStop(STOP_C),
      busLeg.endTime(),
      busLeg.endTime().plusMinutes(5)
    );
    var itinerary = Itinerary.ofScheduledTransit(List.of(busLeg, walkLeg, nextLeg))
      .withGeneralizedCost(Cost.ZERO)
      .build();

    var itineraries = RealtimeResolver.populateLegsWithRealtime(
      List.of(itinerary),
      refetchService,
      transitEnv.transitService(),
      transitEnv.shapeService(),
      TransitAlertServiceTestFactory.empty(),
      routeRequest()
    );

    var legs = itineraries.getFirst().legs();
    assertEquals(3, legs.size());
    assertEquals("2020-03-03T10:10+01:00[Europe/Paris]", legs.getFirst().startTime().toString());
    assertEquals(walkLeg, legs.get(1));
    assertEquals(STOP_D.getId(), legs.getLast().from().stop.getId());
  }

  @Test
  void populateLegsWithRealtime() {
    var transitEnv = TRANSIT_ENV.build();
    TripOnDateDataFetcher trip5 = transitEnv.tripData("trip5");
    TripOnDateDataFetcher trip6 = transitEnv.tripData("trip6");

    ScheduledTransitLeg busOneLeg = buildScheduledTransitLeg(trip5, 0, 1, transitEnv);
    ScheduledTransitLeg busTwoLeg = buildScheduledTransitLeg(trip6, 0, 1, transitEnv);

    var itinerary = Itinerary.ofScheduledTransit(List.of(busOneLeg, busTwoLeg))
      .withGeneralizedCost(Cost.ZERO)
      .build();

    var siri = SiriTestHelper.of(transitEnv);

    var updates = siri
      .etBuilder()
      .withDatedVehicleJourneyRef("trip5")
      .withEstimatedCalls(builder ->
        builder
          .call(STOP_A)
          .departAimedExpected("11:05", "11:07:03")
          .call(STOP_B)
          .arriveAimedExpected("11:20", "11:22:03")
      )
      .buildEstimatedTimetableDeliveries();
    UpdateResult updateResult = siri.applyEstimatedTimetable(updates);
    assertEquals(1, updateResult.successful());

    // Put an alert on stopA
    var alert = TransitAlert.of(STOP_A.getId())
      .addEntity(new EntitySelector.Stop(STOP_A.getId()))
      .withCalendar(AlertCalendar.ofAlwaysActive())
      .build();
    var transitAlertService = TransitAlertServiceTestFactory.of(List.of(alert));

    var itinerariesWithRealtime = RealtimeResolver.populateLegsWithRealtime(
      List.of(itinerary),
      createRefetchService(transitAlertService, transitEnv),
      transitEnv.transitService(),
      transitEnv.shapeService(),
      transitAlertService,
      routeRequest()
    );

    assertFalse(itinerariesWithRealtime.isEmpty());

    var legs = itinerariesWithRealtime.getFirst().legs();
    var leg1ArrivalTime = legs.getFirst().asScheduledTransitLeg().endTime();

    assertEquals("2020-03-03T11:22:03+01:00[Europe/Paris]", leg1ArrivalTime.toString());
    assertEquals(1, legs.get(0).listTransitAlerts().size());
    assertEquals(0, legs.get(1).listTransitAlerts().size());
    assertEquals(1, itinerariesWithRealtime.size());
  }

  @Test
  void populateLegsWithRealtimeNonTransit() {
    // Test walk leg and transit leg that can't be found in the transit service
    var transitEnv = TRANSIT_ENV.build();
    TripOnDateDataFetcher trip1 = transitEnv.tripData("trip1");

    ScheduledTransitLeg busLeg = buildScheduledTransitLeg(trip1, 0, 1, transitEnv);

    Place from = Place.forStop(STOP_B);
    Place to = Place.forStop(STOP_C);

    var walkLeg = walkLeg(
      from,
      to,
      busLeg.endTime().plusMinutes(1),
      busLeg.endTime().plusMinutes(10)
    );

    var itinerary = Itinerary.ofScheduledTransit(List.of(busLeg, walkLeg))
      .withGeneralizedCost(Cost.ZERO)
      .build();

    var model = new TransitRepository();
    model.index();
    var transitService = new DefaultTransitService(
      model,
      DefaultTimetableRepository.scheduledOnly(ScheduledTimetableData.empty())
    );

    var itineraries = List.of(itinerary);
    itineraries = RealtimeResolver.populateLegsWithRealtime(
      itineraries,
      null,
      transitService,
      transitEnv.shapeService(),
      TransitAlertServiceTestFactory.empty(),
      routeRequest()
    );

    assertEquals(1, itineraries.size());

    var legs = itinerary.legs();
    assertEquals(2, legs.size());
    assertTrue(legs.get(0).isTransitLeg());
    assertTrue(legs.get(1).isWalkingLeg());
  }

  @Test
  void populateLegsKeepStaySeated() {
    var transitEnv = TRANSIT_ENV.build();
    var refetchService = createRefetchService(TransitAlertServiceTestFactory.empty(), transitEnv);
    TripOnDateDataFetcher trip1 = transitEnv.tripData("trip1");
    TripOnDateDataFetcher trip2 = transitEnv.tripData("trip2");

    ScheduledTransitLeg busLeg = buildScheduledTransitLeg(trip1, 0, 1, transitEnv);

    var transfer = staySeated("trip1", 1, "trip2", 0, transitEnv);
    ScheduledTransitLeg updatedBusLeg = busLeg.copyOf().withTransferToNextLeg(transfer).build();

    ScheduledTransitLeg trainLeg = buildScheduledTransitLeg(trip2, 0, 1, transitEnv);
    ScheduledTransitLeg updatedTrainLeg = trainLeg
      .copyOf()
      .withTransferFromPreviousLeg(transfer)
      .build();
    var itinerary = Itinerary.ofScheduledTransit(List.of(updatedBusLeg, updatedTrainLeg))
      .withGeneralizedCost(Cost.ZERO)
      .build();

    List<Itinerary> itineraries = RealtimeResolver.populateLegsWithRealtime(
      List.of(itinerary),
      refetchService,
      transitEnv.transitService(),
      transitEnv.shapeService(),
      TransitAlertServiceTestFactory.empty(),
      routeRequest()
    );

    List<Leg> legs = itineraries.getFirst().legs();
    assertEquals(2, legs.size());
    assertTrue(legs.getFirst().transferToNextLeg().getTransferConstraint().isStaySeated());
    assertNull(legs.getFirst().transferFromPrevLeg());
    assertTrue(legs.get(1).transferFromPrevLeg().getTransferConstraint().isStaySeated());
    assertNull(legs.get(1).transferToNextLeg());
    assertEquals(
      "A ~ BUS trip1 10:00 11:00 ~ B ~ BUS trip2 12:00 13:00 ~ C []",
      itineraries.getFirst().toStr()
    );
  }

  private StreetLeg walkLeg(Place from, Place to, ZonedDateTime startTime, ZonedDateTime endTime) {
    return StreetLeg.of()
      .withFrom(from)
      .withMode(TraverseMode.WALK)
      .withTo(to)
      .withStartTime(startTime)
      .withEndTime(endTime)
      .withGeneralizedCost(Cost.ZERO.toSeconds())
      .withDistanceMeters(500)
      .build();
  }

  private static RouteRequest routeRequest() {
    return RouteRequest.of()
      .withFrom(GenericLocation.fromCoordinate(0, 0))
      .withTo(GenericLocation.fromCoordinate(1, 1))
      .withPreferences(p -> p.withWalk(w -> w.withSpeed(2)))
      .buildRequest();
  }

  private ScheduledTransitLeg buildScheduledTransitLeg(
    TripOnDateDataFetcher trip,
    int boardPos,
    int alightPos,
    TransitTestEnvironment transitEnv
  ) {
    ZonedDateTime startTime = TimeUtils.zonedDateTime(
      SERVICE_DATE,
      trip.scheduledTripTimes().getDepartureTime(boardPos),
      transitEnv.timeZone()
    );

    ZonedDateTime endTime = TimeUtils.zonedDateTime(
      SERVICE_DATE,
      trip.scheduledTripTimes().getDepartureTime(alightPos),
      transitEnv.timeZone()
    );

    return ScheduledTransitLeg.of()
      .withTripTimes(trip.scheduledTripTimes())
      .withTripPattern(trip.tripPattern())
      .withStartTime(startTime)
      .withEndTime(endTime)
      .withServiceDate(SERVICE_DATE)
      .withZoneId(transitEnv.timeZone())
      .withBoardStopIndexInPattern(boardPos)
      .withAlightStopIndexInPattern(alightPos)
      .withGeneralizedCost(Cost.ZERO.toSeconds())
      .withTripShape(
        transitEnv.shapeService().getTripShape(trip.tripPattern(), trip.trip().getId())
      )
      .build();
  }

  private ItineraryRefetchService createRefetchService(
    TransitAlertService transitAlertService,
    TransitTestEnvironment transitEnv
  ) {
    StreetDetailsService streetDetailsService = new StreetDetailsService() {
      @Override
      public Optional<InclinedEdgeLevelInfo> findInclinedEdgeLevelInfo(Edge edge) {
        return Optional.empty();
      }

      @Override
      public Optional<Level> findHorizontalEdgeLevelInfo(Edge edge) {
        return Optional.empty();
      }
    };

    VertexCreationService vertexCreationService = new VertexCreationService(
      new VertexLinker(
        GRAPH,
        GeofencingZoneService.EMPTY,
        VisibilityMode.TRAVERSE_AREA_EDGES,
        100,
        false
      )
    );

    LinkingContextFactory linkingContextFactory = new LinkingContextFactory(
      GRAPH,
      vertexCreationService,
      new NoopSiteResolver()
    );

    var streetLimitationParametersService = new StreetLimitationParametersService() {
      @Override
      public float maxCarSpeed() {
        return 100f;
      }

      @Override
      public int maxAreaNodes() {
        return 0;
      }

      @Override
      public float getBestWalkSafety() {
        return 0;
      }

      @Override
      public float getBestBikeSafety() {
        return 0;
      }
    };

    return new ItineraryRefetchService(
      GRAPH,
      transitEnv.transitService(),
      transitEnv.shapeService(),
      transitAlertService,
      REGULAR_TRANSFERS,
      streetDetailsService,
      linkingContextFactory,
      streetLimitationParametersService
    );
  }
}
