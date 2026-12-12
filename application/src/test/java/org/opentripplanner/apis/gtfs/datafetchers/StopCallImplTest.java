package org.opentripplanner.apis.gtfs.datafetchers;

import static com.google.transit.realtime.GtfsRealtime.TripDescriptor.ScheduleRelationship.ADDED;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.opentripplanner.core.model.id.FeedScopedIdForTestFactory.id;
import static org.opentripplanner.updater.spi.UpdateResultAssertions.assertSuccess;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.Geometry;
import org.locationtech.jts.geom.LineString;
import org.opentripplanner.apis.gtfs.model.CallSchedule;
import org.opentripplanner.apis.gtfs.model.CallScheduledTime.ArrivalDepartureTime;
import org.opentripplanner.apis.gtfs.model.CallScheduledTime.TimeWindow;
import org.opentripplanner.apis.support.graphql.DataFetchingSupport;
import org.opentripplanner.core.model.deduplicator.DeduplicatorService;
import org.opentripplanner.core.model.i18n.TranslatedString;
import org.opentripplanner.framework.application.OTPFeature;
import org.opentripplanner.model.PickDrop;
import org.opentripplanner.model.TripTimeOnDate;
import org.opentripplanner.service.shape.ShapeService;
import org.opentripplanner.service.shape.ShapeTestFactory;
import org.opentripplanner.service.shape.model.TripShapeFactory;
import org.opentripplanner.standalone.api.TestServerContext;
import org.opentripplanner.street.geometry.GeometryUtils;
import org.opentripplanner.transit.model.TransitTestEnvironment;
import org.opentripplanner.transit.model.TransitTestEnvironmentBuilder;
import org.opentripplanner.transit.model.TripInput;
import org.opentripplanner.transit.model.network.StopPattern;
import org.opentripplanner.transit.model.network.TripPattern;
import org.opentripplanner.transit.model.site.AreaStop;
import org.opentripplanner.transit.model.site.RegularStop;
import org.opentripplanner.transit.service.TransitService;
import org.opentripplanner.updater.trip.gtfs.GtfsRtTestHelper;
import org.opentripplanner.utils.time.ServiceDateUtils;

class StopCallImplTest {

  private static final LocalDate SERVICE_DATE = LocalDate.of(2023, 6, 3);
  private static final ZoneId TIME_ZONE = ZoneId.of("Europe/Paris");
  private static final Instant MIDNIGHT = ServiceDateUtils.asStartOfService(
    SERVICE_DATE,
    TIME_ZONE
  ).toInstant();
  private static final String TRIP_ID = "Trip1";
  private static final String FLEX_TRIP_ID = "FlexTrip1";
  private static final String MODIFIED_TRIP_ID = "ModifiedTrip1";
  private static final String HEADSIGN_TRIP_ID = "HeadsignTrip1";
  private static final String ADDED_TRIP_ID = "AddedTrip1";
  private static final double TOLERANCE = 1e-6;

  private static final OffsetDateTime NOON = OffsetDateTime.parse("2023-06-03T12:00+02:00");
  private static final OffsetDateTime TEN_AM = NOON.minusHours(2);
  private final TransitTestEnvironmentBuilder envBuilder = TransitTestEnvironment.of(SERVICE_DATE);
  private final RegularStop STOP_A = envBuilder.stop("A");
  private final RegularStop STOP_B = envBuilder.stop("B");
  private final RegularStop STOP_C = envBuilder.stop("C");
  private final AreaStop STOP_D = envBuilder.areaStop("D");
  private final AreaStop STOP_E = envBuilder.areaStop("E");
  private final RegularStop STOP_B_OTHER_PLATFORM = envBuilder.stop("B2");

  private final TripInput TRIP_INPUT = TripInput.of(TRIP_ID)
    .addStop(STOP_A, "12:00:00", "12:00:00")
    .addStop(STOP_B, "12:30:00", "12:30:00")
    .addStop(STOP_C, "13:00:00", "13:00:00");

  private final TripInput HEADSIGN_TRIP_INPUT = TripInput.of(HEADSIGN_TRIP_ID)
    .withHeadsign(TranslatedString.getI18NString("Ring", "de", "Ringlinie"))
    .addStop(STOP_A, "12:00:00", "12:00:00")
    .addStopWithHeadsign(
      STOP_B,
      "12:30:00",
      "12:30:00",
      TranslatedString.getI18NString("Ring via C", "de", "Ringlinie über C")
    )
    .addStop(STOP_C, "13:00:00", "13:00:00");

  private final TripInput FLEX_TRIP_INPUT = TripInput.flex(FLEX_TRIP_ID)
    .addStop(STOP_D, "10:00", "10:30")
    .addStop(STOP_E, "11:00", "11:30");

  @Test
  void fixedTrip() throws Exception {
    var realtimeEnv = envBuilder.addTrip(TRIP_INPUT).build();
    var tripData = realtimeEnv.tripData(TRIP_ID);
    var tripTimes = tripData.tripTimes();
    var pattern = tripData.tripPattern();

    var call = new TripTimeOnDate(tripTimes, 0, pattern, SERVICE_DATE, MIDNIGHT);

    var impl = new StopCallImpl();
    var env = DataFetchingSupport.dataFetchingEnvironment(
      call,
      Map.of(),
      realtimeEnv.transitService(),
      realtimeEnv.shapeService()
    );

    var schedule = impl.schedule().get(env);
    assertEquals(
      new CallSchedule(
        new ArrivalDepartureTime(NOON, NOON, false),
        PickDrop.SCHEDULED,
        PickDrop.SCHEDULED,
        STOP_A
      ),
      schedule
    );
  }

  /**
   * A real-time update moves the second call to another platform. The call's stop location should
   * be the new platform, while the scheduled stop location should still be the original one.
   */
  @Test
  void platformChange() throws Exception {
    var realtimeEnv = envBuilder.addTrip(TRIP_INPUT).build();
    var rt = GtfsRtTestHelper.of(realtimeEnv);
    var platformChange = rt
      .tripUpdateScheduled(TRIP_ID)
      .addStopTime(0, "12:00:00")
      .addAssignedStopTime(1, "12:30:00", STOP_B_OTHER_PLATFORM.getId().getId())
      .addStopTime(2, "13:00:00")
      .build();
    assertSuccess(rt.applyTripUpdate(platformChange));

    var tripData = realtimeEnv.tripData(TRIP_ID);
    var call = new TripTimeOnDate(
      tripData.tripTimes(),
      1,
      tripData.tripPattern(),
      SERVICE_DATE,
      MIDNIGHT
    );

    var impl = new StopCallImpl();
    var env = DataFetchingSupport.dataFetchingEnvironment(
      call,
      Map.of(),
      realtimeEnv.transitService(),
      realtimeEnv.shapeService()
    );

    assertEquals(STOP_B_OTHER_PLATFORM, impl.stopLocation().get(env));
    assertEquals(STOP_B, impl.schedule().get(env).stopLocation());
  }

  /** A trip added by a real-time update has scheduled times, but no scheduled stop location. */
  @Test
  void addedTrip() throws Exception {
    var realtimeEnv = envBuilder.addTrip(TRIP_INPUT).build();
    var rt = GtfsRtTestHelper.of(realtimeEnv);
    var addedTrip = rt
      .tripUpdate(ADDED_TRIP_ID, ADDED)
      .addStopTime(STOP_A.getId().getId(), "12:00")
      .addStopTime(STOP_B.getId().getId(), "12:30")
      .build();
    assertSuccess(rt.applyTripUpdate(addedTrip));

    var tripData = realtimeEnv.tripData(ADDED_TRIP_ID);
    var call = new TripTimeOnDate(
      tripData.tripTimes(),
      0,
      tripData.tripPattern(),
      SERVICE_DATE,
      MIDNIGHT
    );

    var impl = new StopCallImpl();
    var env = DataFetchingSupport.dataFetchingEnvironment(
      call,
      Map.of(),
      realtimeEnv.transitService(),
      realtimeEnv.shapeService()
    );

    assertEquals(STOP_A, impl.stopLocation().get(env));
    var schedule = impl.schedule().get(env);
    assertNotNull(schedule.time());
    assertNull(schedule.stopLocation());
  }

  @Test
  void geometryToNextCall() throws Exception {
    var realtimeEnv = envBuilder.addTrip(TRIP_INPUT).build();
    var tripData = realtimeEnv.tripData(TRIP_ID);
    var tripTimes = tripData.tripTimes();
    var pattern = tripData.tripPattern();

    var impl = new StopCallImpl();
    var stops = List.of(STOP_A, STOP_B, STOP_C);
    for (int stopPos = 0; stopPos < 2; stopPos++) {
      var call = new TripTimeOnDate(tripTimes, stopPos, pattern, SERVICE_DATE, MIDNIGHT);
      var env = DataFetchingSupport.dataFetchingEnvironment(
        call,
        Map.of(),
        realtimeEnv.transitService(),
        realtimeEnv.shapeService()
      );
      // Without a shape, the path is a straight line from this stop to the next one
      var coordinates = impl.geometryToNextCall().get(env).getCoordinates();
      assertEquals(2, coordinates.length);
      assertCoordinate(coordinate(stops.get(stopPos)), coordinates[0]);
      assertCoordinate(coordinate(stops.get(stopPos + 1)), coordinates[1]);
    }

    var lastCall = new TripTimeOnDate(tripTimes, 2, pattern, SERVICE_DATE, MIDNIGHT);
    var env = DataFetchingSupport.dataFetchingEnvironment(
      lastCall,
      Map.of(),
      realtimeEnv.transitService(),
      realtimeEnv.shapeService()
    );
    assertNull(impl.geometryToNextCall().get(env));
  }

  @Test
  void geometryToNextCallOfTripWithOwnShape() throws Exception {
    var realtimeEnv = envBuilder.addTrip(TRIP_INPUT).build();
    var tripData = realtimeEnv.tripData(TRIP_ID);
    var pattern = tripData.tripPattern();
    var shapeDataImport = ShapeTestFactory.shapeDataImport(List.of(pattern));
    var tripShape = TripShapeFactory.fromLineStrings(
      List.of(bentLine(STOP_A, STOP_B), bentLine(STOP_B, STOP_C)),
      DeduplicatorService.NOOP
    );
    shapeDataImport.setTripShape(pattern, tripData.trip().getId(), tripShape);
    var shapeService = TestServerContext.createShapeService(shapeDataImport);

    var calls = realtimeEnv
      .transitService()
      .findTripTimesOnDate(tripData.trip(), SERVICE_DATE)
      .orElseThrow();
    var geometries = geometriesToNextCall(calls, realtimeEnv.transitService(), shapeService);

    assertEquals(3, geometries.size());
    assertTrue(geometries.get(0).equalsExact(tripShape.get(0), TOLERANCE));
    assertTrue(geometries.get(1).equalsExact(tripShape.get(1), TOLERANCE));
    assertNull(geometries.get(2));
  }

  /**
   * A real-time update replaces the last two stops of the trip: the first hop is unchanged, the
   * second ends at another stop of the same station and the third ends at a stop that is not in the
   * schedule.
   */
  @Test
  void geometryToNextCallOfRealTimeModifiedTrip() throws Exception {
    var stopC1 = envBuilder.stopAtStation("C1", "StationC");
    var stopC2 = envBuilder.stopAtStation("C2", "StationC");
    var stopX = envBuilder.stop("X");
    var stopY = envBuilder.stop("Y");
    var realtimeEnv = envBuilder
      .addTrip(
        TripInput.of(MODIFIED_TRIP_ID)
          .addStop(STOP_A, "12:00:00", "12:00:00")
          .addStop(STOP_B, "12:10:00", "12:10:00")
          .addStop(stopC1, "12:20:00", "12:20:00")
          .addStop(stopX, "12:30:00", "12:30:00")
          // Bent hops can be told apart from the straight lines of hops without a scheduled shape
          .withHopShapes(
            bentLine(STOP_A, STOP_B),
            bentLine(STOP_B, stopC1),
            bentLine(stopC1, stopX)
          )
      )
      .build();
    realtimeEnv.applyStopPatternUpdate(MODIFIED_TRIP_ID, STOP_A, STOP_B, stopC2, stopY);
    var tripData = realtimeEnv.tripData(MODIFIED_TRIP_ID);
    var scheduledPattern = tripData.scheduledTripPattern();
    var transitService = realtimeEnv.transitService();
    var shapeService = realtimeEnv.shapeService();
    var scheduledShape = shapeService.getTripPatternShape(scheduledPattern);

    var calls = transitService.findTripTimesOnDate(tripData.trip(), SERVICE_DATE).orElseThrow();
    var geometries = geometriesToNextCall(calls, transitService, shapeService);
    assertEquals(4, geometries.size());

    // Unchanged hop: the scheduled shape is kept
    assertTrue(geometries.get(0).equalsExact(scheduledShape.get(0), TOLERANCE));

    // Hop to another stop of the same station: the scheduled shape is moved to the new stop
    var scheduledHop = scheduledShape.get(1).getCoordinates();
    var stationHop = geometries.get(1).getCoordinates();
    assertEquals(scheduledHop.length, stationHop.length);
    assertCoordinate(scheduledHop[0], stationHop[0]);
    assertCoordinate(scheduledHop[1], stationHop[1]);
    assertCoordinate(coordinate(stopC2), stationHop[2]);

    // Hop to a stop that is not in the schedule: a straight line between the stops
    var newHop = geometries.get(2).getCoordinates();
    assertEquals(2, newHop.length);
    assertCoordinate(coordinate(stopC2), newHop[0]);
    assertCoordinate(coordinate(stopY), newHop[1]);

    assertNull(geometries.get(3));
  }

  /**
   * The path of a flexible trip is not known, whether its stops are areas or regular stops.
   */
  @ParameterizedTest
  @ValueSource(booleans = { true, false })
  void noGeometryToNextCallForFlexibleTrips(boolean regularStopFirst) {
    var flexTripInput = regularStopFirst
      ? TripInput.flex(FLEX_TRIP_ID)
          .addStop(STOP_A, "10:00", "10:00")
          .addStop(STOP_E, "11:00", "11:30")
      : TripInput.flex(FLEX_TRIP_ID)
          .addStop(STOP_D, "10:00", "10:30")
          .addStop(STOP_B, "11:00", "11:00");
    OTPFeature.FlexRouting.testOn(() -> {
      var realtimeEnv = envBuilder.addTrip(flexTripInput).build();
      var tripData = realtimeEnv.tripData(FLEX_TRIP_ID);
      var call = new TripTimeOnDate(
        tripData.tripTimes(),
        0,
        tripData.tripPattern(),
        SERVICE_DATE,
        MIDNIGHT
      );
      var env = DataFetchingSupport.dataFetchingEnvironment(
        call,
        Map.of(),
        realtimeEnv.transitService(),
        realtimeEnv.shapeService()
      );
      try {
        assertNull(new StopCallImpl().geometryToNextCall().get(env));
      } catch (Exception e) {
        throw new RuntimeException(e);
      }
    });
  }

  @Test
  void headsign() throws Exception {
    var transitEnv = envBuilder.addTrip(HEADSIGN_TRIP_INPUT).build();

    assertEquals("Ring", headsign(transitEnv, 0, Map.of()));
    assertEquals("Ring via C", headsign(transitEnv, 1, Map.of()));
    assertEquals("Ring", headsign(transitEnv, 2, Map.of()));
  }

  @Test
  void noDestinationDisplayWithoutHeadsign() throws Exception {
    var transitEnv = envBuilder.addTrip(TRIP_INPUT).build();
    var tripData = transitEnv.tripData(TRIP_ID);
    var call = new TripTimeOnDate(
      tripData.tripTimes(),
      0,
      tripData.tripPattern(),
      SERVICE_DATE,
      MIDNIGHT
    );
    var env = DataFetchingSupport.dataFetchingEnvironment(
      call,
      Map.of(),
      transitEnv.transitService(),
      transitEnv.shapeService()
    );

    assertNull(new StopCallImpl().destinationDisplay().get(env));
  }

  @Test
  void translatedHeadsign() throws Exception {
    var transitEnv = envBuilder.addTrip(HEADSIGN_TRIP_INPUT).build();

    assertEquals("Ringlinie", headsign(transitEnv, 0, Map.of("language", "de")));
    assertEquals("Ringlinie über C", headsign(transitEnv, 1, Map.of("language", "de")));
  }

  @Test
  void canceledStop() throws Exception {
    var realtimeEnv = envBuilder.addTrip(TRIP_INPUT).build();
    var tripData = realtimeEnv.tripData(TRIP_ID);
    var pattern = tripData.tripPattern();
    var tripTimes = tripData
      .tripTimes()
      .createRealTimeFromScheduledTimes()
      .withRealTimeUpdated()
      .withCanceled(2)
      .build();

    // Only the last stop is canceled
    var expectedCanceled = List.of(false, false, true);
    for (int stopPos = 0; stopPos < expectedCanceled.size(); stopPos++) {
      var call = new TripTimeOnDate(tripTimes, stopPos, pattern, SERVICE_DATE, MIDNIGHT);
      assertCanceledInRealTime(expectedCanceled.get(stopPos), call, realtimeEnv);
    }
  }

  /** Canceling the trip alone does not cancel its calls. */
  @Test
  void canceledTripDoesNotCancelCalls() throws Exception {
    var realtimeEnv = envBuilder.addTrip(TRIP_INPUT).build();
    var tripData = realtimeEnv.tripData(TRIP_ID);
    var pattern = tripData.tripPattern();
    var tripTimes = tripData.tripTimes().createRealTimeFromScheduledTimes().withCanceled().build();

    for (int stopPos = 0; stopPos < 3; stopPos++) {
      var call = new TripTimeOnDate(tripTimes, stopPos, pattern, SERVICE_DATE, MIDNIGHT);
      assertCanceledInRealTime(false, call, realtimeEnv);
    }
  }

  /**
   * A real-time pattern can cancel a stop by setting its pickup and drop-off to cancelled, without
   * the trip times marking the stop as canceled. The cancellation is reported in {@code realTime},
   * even if the trip times are not marked as updated.
   */
  @Test
  void stopCanceledByPattern() throws Exception {
    var realtimeEnv = envBuilder.addTrip(TRIP_INPUT).build();
    var tripData = realtimeEnv.tripData(TRIP_ID);
    var scheduledPattern = tripData.tripPattern();
    // Only the middle stop is canceled
    var canceled = List.of(false, true, false);
    var stops = List.of(STOP_A, STOP_B, STOP_C);
    var stopPattern = StopPattern.create(stops.size());
    for (int i = 0; i < stops.size(); i++) {
      var pickDrop = canceled.get(i) ? PickDrop.CANCELLED : PickDrop.SCHEDULED;
      stopPattern.stops.with(i, stops.get(i));
      stopPattern.pickups.with(i, pickDrop);
      stopPattern.dropoffs.with(i, pickDrop);
    }
    var pattern = TripPattern.of(id("PatternWithCanceledStop"))
      .withRoute(scheduledPattern.getRoute())
      .withMode(scheduledPattern.getMode())
      .withStopPattern(stopPattern.build())
      .build();

    for (int stopPos = 0; stopPos < stops.size(); stopPos++) {
      var call = new TripTimeOnDate(tripData.tripTimes(), stopPos, pattern, SERVICE_DATE, MIDNIGHT);
      assertCanceledInRealTime(canceled.get(stopPos), call, realtimeEnv);
    }
  }

  @Test
  void flexTrip() {
    OTPFeature.FlexRouting.testOn(() -> {
      var realtimeEnv = envBuilder.addTrip(FLEX_TRIP_INPUT).build();
      var tripData = realtimeEnv.tripData(FLEX_TRIP_ID);
      var tripTimes = tripData.tripTimes();
      var pattern = tripData.tripPattern();

      var call = new TripTimeOnDate(tripTimes, 0, pattern, SERVICE_DATE, MIDNIGHT);

      var impl = new StopCallImpl();
      var env = DataFetchingSupport.dataFetchingEnvironment(
        call,
        Map.of(),
        realtimeEnv.transitService(),
        realtimeEnv.shapeService()
      );

      // using try-catch is not very nice here - ideally we would just add it to the method signature.
      // however, this test is run with the flex feature enabled in a runnable which prevents this.
      try {
        CallSchedule schedule = impl.schedule().get(env);
        assertEquals(
          new CallSchedule(
            new TimeWindow(TEN_AM, TEN_AM.plusMinutes(30)),
            PickDrop.SCHEDULED,
            PickDrop.SCHEDULED,
            STOP_D
          ),
          schedule
        );
      } catch (Exception e) {
        throw new RuntimeException(e);
      }
    });
  }

  private static List<Geometry> geometriesToNextCall(
    Iterable<TripTimeOnDate> calls,
    TransitService transitService,
    ShapeService shapeService
  ) throws Exception {
    var impl = new StopCallImpl();
    var geometries = new ArrayList<Geometry>();
    for (var call : calls) {
      var env = DataFetchingSupport.dataFetchingEnvironment(
        call,
        Map.of(),
        transitService,
        shapeService
      );
      geometries.add(impl.geometryToNextCall().get(env));
    }
    return geometries;
  }

  /** A line from one stop to another that bends away from the straight line between them. */
  private static LineString bentLine(RegularStop from, RegularStop to) {
    var start = coordinate(from);
    var end = coordinate(to);
    var bend = new Coordinate((start.x + end.x) / 2, (start.y + end.y) / 2 + 0.001);
    return GeometryUtils.getGeometryFactory().createLineString(new Coordinate[] {
      start,
      bend,
      end,
    });
  }

  private static Coordinate coordinate(RegularStop stop) {
    return stop.getCoordinate().asJtsCoordinate();
  }

  private static void assertCoordinate(Coordinate expected, Coordinate actual) {
    assertTrue(
      expected.equals2D(actual, TOLERANCE),
      "Expected %s, but was %s".formatted(expected, actual)
    );
  }

  private String headsign(
    TransitTestEnvironment transitEnv,
    int stopPosition,
    Map<String, Object> arguments
  ) throws Exception {
    var tripData = transitEnv.tripData(HEADSIGN_TRIP_ID);
    var call = new TripTimeOnDate(
      tripData.tripTimes(),
      stopPosition,
      tripData.tripPattern(),
      SERVICE_DATE,
      MIDNIGHT
    );
    var callEnv = DataFetchingSupport.dataFetchingEnvironment(
      call,
      Map.of(),
      transitEnv.transitService(),
      transitEnv.shapeService()
    );
    var destinationDisplay = new StopCallImpl().destinationDisplay().get(callEnv);
    var env = DataFetchingSupport.dataFetchingEnvironment(destinationDisplay, arguments);
    return new DestinationDisplayImpl().headsign().get(env);
  }

  /**
   * Assert whether a call is canceled by a real-time update. A call without real-time data is not
   * canceled by a real-time update.
   */
  private static void assertCanceledInRealTime(
    boolean expected,
    TripTimeOnDate call,
    TransitTestEnvironment transitEnv
  ) throws Exception {
    var env = DataFetchingSupport.dataFetchingEnvironment(
      call,
      Map.of(),
      transitEnv.transitService(),
      transitEnv.shapeService()
    );
    var realTime = new StopCallImpl().realTime().get(env);
    assertEquals(expected, realTime != null && realTime.canceled());
  }
}
