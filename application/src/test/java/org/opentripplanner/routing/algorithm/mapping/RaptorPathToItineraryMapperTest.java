package org.opentripplanner.routing.algorithm.mapping;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.opentripplanner.core.model.id.FeedScopedIdForTestFactory.id;
import static org.opentripplanner.raptorlegacy._data.RaptorTestConstants.BOARD_SLACK;
import static org.opentripplanner.street.model.StreetModelForTest.intersectionVertex;
import static org.opentripplanner.street.model.StreetModelForTest.streetEdge;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.Month;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.opentripplanner._support.time.ZoneIds;
import org.opentripplanner.core.model.accessibility.Accessibility;
import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.ext.flex.FlexAccessEgress;
import org.opentripplanner.ext.flex.FlexPathDurations;
import org.opentripplanner.framework.application.OTPFeature;
import org.opentripplanner.model.PickDrop;
import org.opentripplanner.model.StopTime;
import org.opentripplanner.model.plan.Leg;
import org.opentripplanner.model.plan.leg.ScheduledTransitLeg;
import org.opentripplanner.model.plan.leg.StreetLeg;
import org.opentripplanner.raptor.api.model.RaptorAccessEgress;
import org.opentripplanner.raptor.api.path.AccessPathLeg;
import org.opentripplanner.raptor.api.path.EgressPathLeg;
import org.opentripplanner.raptor.api.path.PathLeg;
import org.opentripplanner.raptor.api.path.RaptorPath;
import org.opentripplanner.raptor.api.path.TransferPathLeg;
import org.opentripplanner.raptor.path.Path;
import org.opentripplanner.raptor.spi.RaptorCostCalculator;
import org.opentripplanner.raptor.spi.RaptorCostConverter;
import org.opentripplanner.raptor.spi.RaptorTransfer;
import org.opentripplanner.raptor.spi.RaptorTripSchedule;
import org.opentripplanner.raptorlegacy._data.api.TestPathBuilder;
import org.opentripplanner.raptorlegacy._data.transit.TestAccessEgress;
import org.opentripplanner.raptorlegacy._data.transit.TestRoute;
import org.opentripplanner.raptorlegacy._data.transit.TestTransitData;
import org.opentripplanner.raptorlegacy._data.transit.TestTripPattern;
import org.opentripplanner.raptorlegacy._data.transit.TestTripSchedule;
import org.opentripplanner.routing.algorithm.raptoradapter.transit.DefaultAccessEgress;
import org.opentripplanner.routing.algorithm.raptoradapter.transit.FlexAccessEgressAdapter;
import org.opentripplanner.routing.algorithm.raptoradapter.transit.RaptorTransitData;
import org.opentripplanner.routing.algorithm.raptoradapter.transit.cost.DefaultCostCalculator;
import org.opentripplanner.routing.api.request.RouteRequest;
import org.opentripplanner.routing.linking.TransitStopVertexBuilderFactory;
import org.opentripplanner.routing.via.model.ViaCoordinateTransfer;
import org.opentripplanner.service.shape.ShapeTestFactory;
import org.opentripplanner.service.shape.dataimport.ShapeDataImport;
import org.opentripplanner.service.shape.model.CompactLineStringSequence;
import org.opentripplanner.standalone.api.TestServerContext;
import org.opentripplanner.street.api.path.SerializableStreetPath;
import org.opentripplanner.street.api.path.TestVertexArrival;
import org.opentripplanner.street.geometry.WgsCoordinate;
import org.opentripplanner.street.graph.Graph;
import org.opentripplanner.street.model.StreetTraversalPermission;
import org.opentripplanner.street.model.edge.Edge;
import org.opentripplanner.street.model.edge.ElevatorHopEdge;
import org.opentripplanner.street.model.edge.StreetTransitStopLink;
import org.opentripplanner.street.path.DefaultSerializableStreetPath;
import org.opentripplanner.street.service.streetdetails.internal.DefaultStreetDetailsRepository;
import org.opentripplanner.street.service.streetdetails.internal.DefaultStreetDetailsService;
import org.opentripplanner.transit.dataimport.TimetableDataImport;
import org.opentripplanner.transit.model._data.TransitRepositoryForTest;
import org.opentripplanner.transit.model.framework.Deduplicator;
import org.opentripplanner.transit.model.network.Route;
import org.opentripplanner.transit.model.network.StopPattern;
import org.opentripplanner.transit.model.network.TripPattern;
import org.opentripplanner.transit.model.site.RegularStop;
import org.opentripplanner.transit.model.timetable.TripTimes;
import org.opentripplanner.transit.model.timetable.TripTimesFactory;
import org.opentripplanner.transit.model.timetable.booking.RoutingBookingInfo;
import org.opentripplanner.transit.repository.DefaultTimetableRepository;
import org.opentripplanner.transit.service.DefaultTransitService;
import org.opentripplanner.transit.service.TransitRepository;
import org.opentripplanner.transit.transfer.regular.FixedRegularTransfers;
import org.opentripplanner.transit.transfer.regular.NoRegularTransfers;
import org.opentripplanner.transit.transfer.regular.api.RegularTransfersService;
import org.opentripplanner.utils.time.TimeUtils;

public class RaptorPathToItineraryMapperTest {

  private static final TransitRepositoryForTest TEST_MODEL = TransitRepositoryForTest.of();
  private static final int BOARD_COST_SEC = 60;
  private static final int TRANSFER_COST_SEC = 120;
  private static final double[] TRANSIT_RELUCTANCE = new double[] { 1.0 };
  public static final double WAIT_RELUCTANCE = 0.8;
  private static final int[] STOP_COSTS = { 0, 0, 3_000, 0, 6_000, 0, 0, 0, 0, 0 };

  private static final int TRANSIT_START = TimeUtils.time("10:00");
  private static final int TRANSIT_END = TimeUtils.time("11:00");
  private static final Route ROUTE = TEST_MODEL.route("route").build();

  public static final RaptorCostCalculator<TestTripSchedule> COST_CALCULATOR =
    new DefaultCostCalculator<>(
      BOARD_COST_SEC,
      TRANSFER_COST_SEC,
      WAIT_RELUCTANCE,
      TRANSIT_RELUCTANCE,
      STOP_COSTS
    );

  private static final RegularStop S1 = TEST_MODEL.stop("STOP1").build();
  private static final RegularStop S2 = TEST_MODEL.stop("STOP2").build();
  private static final RegularStop S3 = TEST_MODEL.stop("STOP3").build();
  private static final TestTripPattern TWO_STOP_PATTERN = TestTripPattern.pattern(
    "TestPattern",
    1,
    2
  ).withRoute(ROUTE);
  private static final TestTripPattern FIVE_STOP_PATTERN = TestTripPattern.pattern(
    "TestPattern",
    1,
    2,
    3,
    2,
    1
  ).withRoute(ROUTE);

  private final ShapeDataImport shapeDataImport = ShapeTestFactory.shapeDataImport(
    List.of(getOriginalPattern(TWO_STOP_PATTERN), getOriginalPattern(FIVE_STOP_PATTERN))
  );

  @ParameterizedTest
  @ValueSource(ints = { 0, 3000, -3000 })
  void createItineraryTestZeroDurationEgress(int lastLegCost) {
    // Arrange
    RaptorPathToItineraryMapper<TestTripSchedule> mapper = getRaptorPathToItineraryMapper();

    RaptorPath<TestTripSchedule> path = createTestTripSchedulePath(getTestTripSchedule()).egress(
      TestAccessEgress.free(2, RaptorCostConverter.toRaptorCost(lastLegCost))
    );

    int transitLegCost = path.accessLeg().nextLeg().c1();
    int egressLegCost = path.accessLeg().nextLeg().nextLeg().c1();

    // Act
    var itinerary = mapper.createItinerary(path);

    // Assert
    assertNotNull(itinerary);
    assertEquals(1, itinerary.legs().size(), "The wrong number of legs was returned");
    assertEquals(
      RaptorCostConverter.toOtpDomainCost(transitLegCost + egressLegCost),
      itinerary.legs().get(0).generalizedCost(),
      "Incorrect cost returned"
    );
  }

  @Test
  void noExtraLegWhenTransferringAtSameStop() {
    var mapper = getRaptorPathToItineraryMapper();

    var path = transferAtSameStopPath();
    var itinerary = mapper.createItinerary(path);
    assertThat(itinerary.legs().stream().map(Object::getClass)).doesNotContain(StreetLeg.class);
  }

  @Test
  void extraLegWhenTransferringAtSameStop() {
    RaptorPathToItineraryMapper<TestTripSchedule> mapper = getRaptorPathToItineraryMapper();

    var schedule = getTestTripSchedule2();
    var path = new TestPathBuilder(COST_CALCULATOR)
      .access(TRANSIT_START - BOARD_SLACK, 1)
      .bus(schedule, 2)
      .bus(schedule, 1)
      .egress(TestAccessEgress.free(1, RaptorCostConverter.toRaptorCost(100)));

    OTPFeature.ExtraTransferLegOnSameStop.testOn(() -> {
      var itinerary = mapper.createItinerary(path);
      assertEquals(
        List.of(ScheduledTransitLeg.class, StreetLeg.class, ScheduledTransitLeg.class),
        itinerary.legs().stream().map(Leg::getClass).toList()
      );
    });
  }

  @Test
  @Disabled("Need to write a general test framework to enable this.")
  void penalty() {
    // Arrange
    RaptorPathToItineraryMapper<TestTripSchedule> mapper = getRaptorPathToItineraryMapper();

    // var penalty = new TimeAndCost(Duration.ofMinutes(10), Cost.costOfMinutes(10));
    // TODO - The TestAccessEgress is an internal Raptor test dummy class and is not allowed
    //        to be used outside raptor and optimized transfers. Also, the Itinerary mapper
    //        expect the generic type DefaultTripSchedule and not TestTripSchedule - it is pure
    //        luck that it works..
    // RaptorPath<TestTripSchedule> path = createTestTripSchedulePath(getTestTripSchedule())
    //   .egress(TestAccessEgress.car(2, RaptorCostConverter.toRaptorCost(1000), penalty));

    // Act
    var itinerary = mapper.createItinerary(null);

    // Assert
    assertNotNull(itinerary);
    assertEquals(4708, itinerary.generalizedCost());
    assertNotEquals(4708, itinerary.generalizedCostIncludingPenalty().toSeconds());
  }

  @Test
  void transferWithTraversableEdges() {
    var a = intersectionVertex("A", 0.0, 0.0);
    var b = intersectionVertex("B", 0.0, 0.001);
    var c = intersectionVertex("C", 0.0, 0.002);
    var edges = List.<Edge>of(streetEdge(a, b), streetEdge(b, c));

    var legs = mapTransferLegs(edges);

    assertThat(legs).hasSize(1);
    var leg = legs.getFirst();
    assertThat(leg.listWalkSteps()).isNotEmpty();
    assertThat(leg.legGeometry().getCoordinates()).hasLength(3);
  }

  /**
   * Two platforms may be linked to the same place in the street network. The path between them is
   * then only made up of link edges, which are not walked, so it has no street legs. The transfer
   * must still be part of the itinerary.
   */
  @Test
  void transferBetweenStopsLinkedToTheSameVertex() {
    var stop1 = TransitStopVertexBuilderFactory.ofStop(S1).build();
    var stop2 = TransitStopVertexBuilderFactory.ofStop(S2).build();
    var street = intersectionVertex("A", 0.0, 0.0);
    var edges = List.<Edge>of(
      StreetTransitStopLink.createStreetTransitStopLink(stop1, street),
      StreetTransitStopLink.createStreetTransitStopLink(street, stop2)
    );

    var legs = mapTransferLegs(edges);

    assertThat(legs).hasSize(1);
    var leg = legs.getFirst();
    assertEquals(S1, leg.from().stop);
    assertEquals(S2, leg.to().stop);
    assertThat(leg.listWalkSteps()).isEmpty();
  }

  /**
   * The path of a regular transfer may contain an edge the transfer request can not traverse, for
   * example if the path was found under other preferences. The leg is then created from the times
   * of the Raptor path.
   */
  @Test
  void transferWithAnEdgeTheRequestCanNotTraverse() {
    var a = intersectionVertex("A", 0.0, 0.0);
    var b = intersectionVertex("B", 0.0, 0.001);
    var c = intersectionVertex("C", 0.0, 0.002);
    var d = intersectionVertex("D", 0.0, 0.003);
    var edges = List.<Edge>of(
      streetEdge(a, b),
      streetEdge(b, c, StreetTraversalPermission.CAR),
      streetEdge(c, d)
    );

    var legs = mapTransferLegs(edges);

    assertThat(legs).hasSize(1);
    var leg = legs.getFirst();
    assertEquals(S1, leg.from().stop);
    assertEquals(S2, leg.to().stop);
    assertEquals(Duration.ofSeconds(TRANSIT_END - TRANSIT_START), leg.duration());
    assertThat(leg.listWalkSteps()).isEmpty();
    assertThat(leg.legGeometry().getCoordinates()).hasLength(4);
  }

  /**
   * An elevator on the path of a regular transfer may go out of service before the transfers are
   * updated. The leg is then created from the times of the Raptor path.
   */
  @Test
  void transferThroughAnElevatorOutOfService() {
    var a = intersectionVertex("A", 0.0, 0.0);
    var b = intersectionVertex("B", 0.0, 0.001);
    var c = intersectionVertex("C", 0.0, 0.002);
    var elevator = ElevatorHopEdge.createElevatorHopEdge(
      b,
      c,
      StreetTraversalPermission.ALL,
      Accessibility.POSSIBLE
    );
    elevator.setOutOfService(true);
    var edges = List.<Edge>of(streetEdge(a, b), elevator);

    var legs = mapTransferLegs(edges);

    assertThat(legs).hasSize(1);
    var leg = legs.getFirst();
    assertEquals(Duration.ofSeconds(TRANSIT_END - TRANSIT_START), leg.duration());
    assertThat(leg.listWalkSteps()).isEmpty();
  }

  /**
   * An elevator on the way to or from a via coordinate may go out of service after the transfer
   * was found. The transfer is then a single leg with the times of the Raptor path.
   */
  @Test
  void viaCoordinateTransferThroughAnElevatorOutOfService() {
    var a = intersectionVertex("A", 0.0, 0.0);
    var b = intersectionVertex("B", 0.0, 0.001);
    var c = intersectionVertex("C", 0.0, 0.002);
    var elevator = ElevatorHopEdge.createElevatorHopEdge(
      b,
      c,
      StreetTraversalPermission.ALL,
      Accessibility.POSSIBLE
    );
    elevator.setOutOfService(true);
    var transfer = new ViaCoordinateTransfer(
      WgsCoordinate.GREENWICH,
      S1.getIndex(),
      S2.getIndex(),
      new DefaultSerializableStreetPath(List.of(streetEdge(a, b))),
      new DefaultSerializableStreetPath(List.of(elevator)),
      TRANSIT_END - TRANSIT_START,
      300
    );

    var legs = mapTransferLegs(getRaptorPathToItineraryMapper(), transfer);

    assertThat(legs).hasSize(1);
    var leg = legs.getFirst();
    assertEquals(S1, leg.from().stop);
    assertEquals(S2, leg.to().stop);
    assertEquals(Duration.ofSeconds(TRANSIT_END - TRANSIT_START), leg.duration());
    assertThat(leg.listWalkSteps()).isEmpty();
  }

  /**
   * Map a path with a regular transfer from S1 to S2 along the given edges, from
   * {@link #TRANSIT_START} to {@link #TRANSIT_END}. The access and the egress are free, so the
   * legs of the itinerary are the legs of the transfer.
   */
  private List<Leg> mapTransferLegs(List<Edge> edges) {
    var mapper = getRaptorPathToItineraryMapper(
      FixedRegularTransfers.of()
        .add(S1, S2, new DefaultSerializableStreetPath(edges))
        .snapshot()
        .forRequest(RouteRequest.defaultValue())
    );
    return mapTransferLegs(mapper, null);
  }

  /**
   * Map a path with a transfer from S1 to S2, from {@link #TRANSIT_START} to
   * {@link #TRANSIT_END}: the via transfer, or a regular transfer if it is {@code null}. The access
   * and the egress are free, so the legs of the itinerary are the legs of the transfer.
   */
  private List<Leg> mapTransferLegs(
    RaptorPathToItineraryMapper<TestTripSchedule> mapper,
    @Nullable RaptorTransfer viaTransfer
  ) {
    var egressLeg = new EgressPathLeg<TestTripSchedule>(
      TestAccessEgress.free(S2.getIndex()),
      TRANSIT_END,
      TRANSIT_END,
      0
    );
    var transferLeg = new TransferPathLeg<TestTripSchedule>(
      S1.getIndex(),
      TRANSIT_START,
      S2.getIndex(),
      TRANSIT_END,
      RaptorCostConverter.toRaptorCost(300),
      TRANSIT_END - TRANSIT_START,
      viaTransfer,
      egressLeg
    );
    var accessLeg = new AccessPathLeg<TestTripSchedule>(
      TestAccessEgress.free(S1.getIndex()),
      TRANSIT_START,
      TRANSIT_START,
      0,
      transferLeg
    );

    return mapper.createItinerary(new Path<>(TRANSIT_START, accessLeg, 0)).legs();
  }

  /**
   * Create a minimalist path FlexAccess-->Transfer-->Egress (without transit) and check that the 3
   * legs are properly mapped in the itinerary.
   */
  @Test
  void createItineraryWithOnBoardFlexAccess() {
    RaptorPathToItineraryMapper<TestTripSchedule> mapper = getRaptorPathToItineraryMapper(
      FixedRegularTransfers.of()
        .add(S1, S2, SerializableStreetPath.straightLine(0))
        .snapshot()
        .forRequest(RouteRequest.defaultValue())
    );

    var flexTrip = TEST_MODEL.unscheduledTrip(
      "flex",
      TEST_MODEL.stop("A:Stop:1").build(),
      TEST_MODEL.stop("A:Stop:2").build()
    );

    int durationSeconds = 600;
    var arrival = TestVertexArrival.ofWalking().withDurationSeconds(durationSeconds).build();
    FlexAccessEgress flexAccessEgress = new FlexAccessEgress(
      S1,
      new FlexPathDurations(0, durationSeconds, 0, 0),
      0,
      1,
      flexTrip,
      arrival,
      true,
      RoutingBookingInfo.NOT_SET
    );
    RaptorAccessEgress access = new FlexAccessEgressAdapter(flexAccessEgress);
    RaptorAccessEgress egress = new DefaultAccessEgress(S2.getIndex(), arrival);
    PathLeg<RaptorTripSchedule> egressLeg = new EgressPathLeg<>(egress, 0, 0, 0);
    PathLeg<RaptorTripSchedule> transferLeg = new TransferPathLeg<>(
      S1.getIndex(),
      0,
      S2.getIndex(),
      0,
      0,
      0,
      null,
      egressLeg
    );
    AccessPathLeg<TestTripSchedule> accessLeg = new AccessPathLeg(access, 0, 0, 0, transferLeg);
    RaptorPath<TestTripSchedule> path = new Path<>(0, accessLeg, 0);
    // Act
    var itinerary = mapper.createItinerary(path);

    // Assert
    assertNotNull(itinerary);
    assertEquals(3, itinerary.legs().size(), "The wrong number of legs was returned");
  }

  private RaptorPath<TestTripSchedule> transferAtSameStopPath() {
    var schedule = transferAtSameStopSchedule();
    return new TestPathBuilder(COST_CALCULATOR)
      .access(TRANSIT_START, 1)
      .bus(schedule, 2)
      .bus(schedule, 1)
      .egress(TestAccessEgress.free(1, RaptorCostConverter.toRaptorCost(100)));
  }

  private TestTripSchedule transferAtSameStopSchedule() {
    TestTransitData data = new TestTransitData();
    var pattern = FIVE_STOP_PATTERN;
    var originalPattern = getOriginalPattern(pattern);

    var timetable = new TestTripSchedule.Builder()
      .times(
        TimeUtils.time("10:00"),
        TimeUtils.time("10:05"),
        TimeUtils.time("10:10"),
        TimeUtils.time("10:15"),
        TimeUtils.time("10:20")
      )
      .pattern(pattern)
      .originalPattern(originalPattern)
      .withTripTimes(buildTripTimes(originalPattern))
      .build();

    data.withRoutes(TestRoute.route("TransferAtSameStop", 1, 2, 3, 2, 1).withTimetable(timetable));

    return data.getRoute(0).getTripSchedule(0);
  }

  @Test
  void isSearchWindowAware() {
    var mapper = getRaptorPathToItineraryMapper();

    var path = createTestTripSchedulePath(getTestTripSchedule()).egress(
      TestAccessEgress.free(2, RaptorCostConverter.toRaptorCost(100))
    );
    var itinerary = mapper.createItinerary(path);
    assertTrue(itinerary.isSearchWindowAware());
  }

  @Test
  void legUsesTheShapeOfItsTrip() {
    TestTripSchedule tripSchedule = getTestTripSchedule();
    CompactLineStringSequence tripShape = ShapeTestFactory.straightLine(70.0, 2);
    shapeDataImport.setTripShape(
      tripSchedule.getOriginalTripPattern(),
      tripSchedule.getOriginalTripTimes().getTrip().getId(),
      tripShape
    );
    var mapper = getRaptorPathToItineraryMapper();

    var path = createTestTripSchedulePath(tripSchedule).egress(TestAccessEgress.free(2));
    var itinerary = mapper.createItinerary(path);

    var leg = (ScheduledTransitLeg) itinerary.legs().getFirst();
    assertEquals(tripShape, leg.tripShape());
  }

  private TripTimes<?> buildTripTimes(TripPattern originalPattern) {
    var trip = TransitRepositoryForTest.trip("test").build();
    var stopTimes = new ArrayList<StopTime>();
    for (int i = 0; i < originalPattern.numberOfStops(); i++) {
      var st = new StopTime();
      st.setTrip(trip);
      st.setStop(originalPattern.getStop(i));
      st.setStopSequence(i);
      st.setArrivalTime(TRANSIT_START + i * 300);
      st.setDepartureTime(TRANSIT_START + i * 300);
      stopTimes.add(st);
    }
    return TripTimesFactory.tripTimes(trip, stopTimes, new Deduplicator());
  }

  private TripPattern getOriginalPattern(TestTripPattern pattern) {
    var siteRepositoryBuilder = TEST_MODEL.siteRepositoryBuilder();
    ArrayList<StopTime> stopTimes = new ArrayList<>();

    for (int i = 0; i < pattern.numberOfStopsInPattern(); i++) {
      var stop = siteRepositoryBuilder
        .regularStop(new FeedScopedId("TestFeed", i + ""))
        .withCoordinate(0.0, 0.0)
        .build();
      var stopTime = new StopTime();
      stopTime.setPickupType(PickDrop.SCHEDULED);
      stopTime.setDropOffType(PickDrop.SCHEDULED);
      stopTime.setStop(stop);
      stopTimes.add(stopTime);
    }

    var builder = TripPattern.of(id("TestId" + pattern.numberOfStopsInPattern()))
      .withRoute(pattern.route())
      .withStopPattern(new StopPattern(stopTimes));
    return builder.build();
  }

  private TestPathBuilder createTestTripSchedulePath(TestTripSchedule testTripSchedule) {
    TestPathBuilder pathBuilder = new TestPathBuilder(COST_CALCULATOR);
    return pathBuilder.access(TRANSIT_START - BOARD_SLACK, 1).bus(testTripSchedule, 2);
  }

  private RaptorPathToItineraryMapper<TestTripSchedule> getRaptorPathToItineraryMapper() {
    return getRaptorPathToItineraryMapper(NoRegularTransfers.transfers());
  }

  private RaptorPathToItineraryMapper<TestTripSchedule> getRaptorPathToItineraryMapper(
    RegularTransfersService<SerializableStreetPath> regularTransfers
  ) {
    Instant dateTime = LocalDateTime.of(2022, Month.OCTOBER, 10, 12, 0, 0)
      .atZone(ZoneIds.STOCKHOLM)
      .toInstant();
    TransitRepository transitRepository = new TransitRepository();
    TimetableDataImport timetableDataImport = new TimetableDataImport();
    transitRepository.initTimeZone(ZoneIds.CET);
    transitRepository.index();
    return new RaptorPathToItineraryMapper<>(
      new Graph(),
      new DefaultTransitService(
        transitRepository,
        DefaultTimetableRepository.scheduledOnly(timetableDataImport.toScheduledTimetableData())
      ),
      TestServerContext.createShapeService(shapeDataImport),
      new DefaultStreetDetailsService(new DefaultStreetDetailsRepository()),
      getRaptorTransitData(),
      regularTransfers,
      dateTime.atZone(ZoneIds.CET),
      RouteRequest.defaultValue(),
      null
    );
  }

  private static RaptorTransitData getRaptorTransitData() {
    return new RaptorTransitData(
      new HashMap<>(),
      null,
      TEST_MODEL.siteRepositoryBuilder()
        .withRegularStop(S1)
        .withRegularStop(S2)
        .withRegularStop(S3)
        .build(),
      null,
      null,
      null
    );
  }

  private TestTripSchedule getTestTripSchedule2() {
    TestTransitData data = new TestTransitData();
    var pattern = FIVE_STOP_PATTERN;
    var originalPattern = getOriginalPattern(pattern);

    var timetable = new TestTripSchedule.Builder()
      .times(
        TimeUtils.time("10:00"),
        TimeUtils.time("10:05"),
        TimeUtils.time("10:10"),
        TimeUtils.time("10:15"),
        TimeUtils.time("10:20")
      )
      .pattern(pattern)
      .originalPattern(originalPattern)
      .withTripTimes(buildTripTimes(originalPattern))
      .build();

    data.withRoutes(TestRoute.route("TestRoute_1", 1, 2, 3, 2, 1).withTimetable(timetable));

    return data.getRoute(0).getTripSchedule(0);
  }

  private TestTripSchedule getTestTripSchedule() {
    TestTransitData data = new TestTransitData();
    var pattern = TWO_STOP_PATTERN;
    var originalPattern = getOriginalPattern(pattern);

    var timetable = new TestTripSchedule.Builder()
      .times(TRANSIT_START, TRANSIT_END)
      .pattern(pattern)
      .originalPattern(originalPattern)
      .withTripTimes(buildTripTimes(originalPattern))
      .build();

    data.withRoutes(TestRoute.route("TestRoute_1", 1, 2).withTimetable(timetable));

    return data.getRoute(0).getTripSchedule(0);
  }
}
