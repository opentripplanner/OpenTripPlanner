package org.opentripplanner.model.plan.legreference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.opentripplanner.core.model.id.FeedScopedIdForTestFactory.id;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.core.model.id.FeedScopedIdForTestFactory;
import org.opentripplanner.model.calendar.CalendarServiceData;
import org.opentripplanner.model.plan.leg.ScheduledTransitLeg;
import org.opentripplanner.service.shape.ShapeService;
import org.opentripplanner.service.shape.ShapeTestFactory;
import org.opentripplanner.service.shape.dataimport.ShapeDataImport;
import org.opentripplanner.service.shape.model.CompactLineStringSequence;
import org.opentripplanner.service.transitalert.TransitAlertServiceTestFactory;
import org.opentripplanner.standalone.api.TestServerContext;
import org.opentripplanner.transit.dataimport.TimetableDataImport;
import org.opentripplanner.transit.model._data.TransitRepositoryForTest;
import org.opentripplanner.transit.model.framework.Deduplicator;
import org.opentripplanner.transit.model.network.TripPattern;
import org.opentripplanner.transit.model.site.RegularStop;
import org.opentripplanner.transit.model.site.Station;
import org.opentripplanner.transit.model.timetable.Trip;
import org.opentripplanner.transit.model.timetable.TripOnServiceDate;
import org.opentripplanner.transit.model.timetable.TripTimesFactory;
import org.opentripplanner.transit.repository.DefaultTimetableRepository;
import org.opentripplanner.transit.service.DefaultTransitService;
import org.opentripplanner.transit.service.SiteRepository;
import org.opentripplanner.transit.service.TransitRepository;
import org.opentripplanner.transit.service.TransitService;
import org.opentripplanner.updater.GraphUpdaterManager;
import org.opentripplanner.updater.spi.WriteToGraphCallbacks;
import org.opentripplanner.utils.lang.RunnableUtils;

class ScheduledTransitLegReferenceTest {

  private static final TransitRepositoryForTest TEST_MODEL = TransitRepositoryForTest.of();
  private static final LocalDate SERVICE_DATE = LocalDate.of(2023, 1, 1);
  private static final int NUMBER_OF_STOPS = 3;
  private static FeedScopedId TRIP_ON_SERVICE_DATE_ID;
  public static final FeedScopedId STOP_1_ID = id("STOP1");
  public static final FeedScopedId STOP_2_ID = id("STOP2");

  public static final FeedScopedId STOP_3_A_ID = id("STOP3A");
  public static final FeedScopedId STOP_3_B_ID = id("STOP3B");
  private static TransitService transitService;
  private static ShapeService shapeService;
  private static final FeedScopedId SIMPLE_TRIP_ID = id("trip");
  private static final FeedScopedId TRIP_ID_WITH_MULTIPLE_CALLS = id("multiple_calls");
  private static final FeedScopedId LOOP_TRIP_ID = id("loop");
  private static final CompactLineStringSequence SIMPLE_TRIP_SHAPE = ShapeTestFactory.straightLine(
    60.0,
    3
  );

  @BeforeAll
  static void buildTransitService() {
    Station parentStation = TEST_MODEL.station("PARENT_STATION").build();

    RegularStop stop1 = TEST_MODEL.stop(STOP_1_ID.getId(), 0, 0).build();
    RegularStop stop2 = TEST_MODEL.stop(STOP_2_ID.getId(), 0, 0).build();
    RegularStop stop3a = TEST_MODEL.stop(STOP_3_A_ID.getId(), 0, 0)
      .withParentStation(parentStation)
      .build();
    RegularStop stop3b = TEST_MODEL.stop(STOP_3_B_ID.getId(), 0, 0)
      .withParentStation(parentStation)
      .build();

    // build transit model
    SiteRepository siteRepository = TEST_MODEL.siteRepositoryBuilder()
      .withRegularStop(stop1)
      .withRegularStop(stop2)
      .withRegularStop(stop3a)
      .withRegularStop(stop3b)
      .build();
    TransitRepository transitRepository = new TransitRepository(siteRepository);
    TimetableDataImport timetableDataImport = new TimetableDataImport();
    transitRepository.initUpdaterManager(
      new GraphUpdaterManager(new WriteToGraphCallbacks(), RunnableUtils.NOOP, List.of())
    );
    // build transit data
    CalendarServiceData calendarServiceData = new CalendarServiceData();
    timetableDataImport.updateCalendarServiceData(calendarServiceData);
    for (var item : Map.of(
      SIMPLE_TRIP_ID,
      TransitRepositoryForTest.stopPattern(stop1, stop2, stop3a),
      TRIP_ID_WITH_MULTIPLE_CALLS,
      TransitRepositoryForTest.stopPattern(stop1, stop2, stop3a, stop3b),
      LOOP_TRIP_ID,
      TransitRepositoryForTest.stopPattern(stop1, stop2, stop3a, stop1, stop2, stop3b)
    ).entrySet()) {
      Trip trip = TransitRepositoryForTest.trip(item.getKey().getId()).build();
      var patternId = id("TRIP_PATTERN_" + item.getKey().getId());
      timetableDataImport.addNextServiceCodes(List.of(patternId));
      int serviceCode = timetableDataImport.getServiceCodes().get(patternId);
      var tripTimes = TripTimesFactory.tripTimes(
        trip,
        TEST_MODEL.stopTimesEvery5Minutes(item.getValue().getSize(), trip, "11:00"),
        new Deduplicator()
      ).withServiceCode(serviceCode);
      TripPattern tripPattern = TransitRepositoryForTest.tripPattern(
        patternId.getId(),
        TransitRepositoryForTest.route(id("1")).build()
      )
        .withStopPattern(item.getValue())
        .withScheduledTimeTableBuilder(builder -> builder.addTripTimes(tripTimes))
        .build();
      timetableDataImport.addTripPattern(tripPattern.getId(), tripPattern);
      FeedScopedId tripOnServiceDateId = id("TRIP_ON_SERVICE_DATE" + item.getKey().getId());
      timetableDataImport.addTripOnServiceDate(
        TripOnServiceDate.of(tripOnServiceDateId)
          .withTrip(trip)
          .withServiceDate(SERVICE_DATE)
          .build()
      );
      if (item.getKey() == SIMPLE_TRIP_ID) {
        TRIP_ON_SERVICE_DATE_ID = tripOnServiceDateId;
      }
      calendarServiceData.putServiceDatesForServiceId(tripPattern.getId(), List.of(SERVICE_DATE));
    }

    timetableDataImport.updateCalendarServiceData(calendarServiceData);

    transitRepository.index();

    // build transit service
    transitService = new DefaultTransitService(
      transitRepository,
      DefaultTimetableRepository.scheduledOnly(timetableDataImport.toScheduledTimetableData())
    );

    // build shape service
    ShapeDataImport shapeDataImport = ShapeTestFactory.shapeDataImport(
      timetableDataImport.getAllTripPatterns()
    );
    Trip simpleTrip = transitService.getTrip(SIMPLE_TRIP_ID);
    TripPattern simpleTripPattern = transitService.findPattern(simpleTrip);
    shapeDataImport.setTripShape(simpleTripPattern, SIMPLE_TRIP_ID, SIMPLE_TRIP_SHAPE);
    shapeService = TestServerContext.createShapeService(shapeDataImport);
  }

  @Test
  void getLegFromReference() {
    int boardAtStopPos = 0;
    int alightAtStopPos = 1;
    ScheduledTransitLegReference scheduledTransitLegReference = new ScheduledTransitLegReference(
      SIMPLE_TRIP_ID,
      SERVICE_DATE,
      boardAtStopPos,
      alightAtStopPos,
      STOP_1_ID,
      STOP_2_ID,
      null
    );
    ScheduledTransitLeg leg = scheduledTransitLegReference.getLeg(
      transitService,
      shapeService,
      TransitAlertServiceTestFactory.empty()
    );
    assertNotNull(leg);
    assertEquals(SIMPLE_TRIP_ID, leg.trip().getId());
    assertEquals(SERVICE_DATE, leg.serviceDate());
    assertEquals(boardAtStopPos, leg.boardStopPosInPattern());
    assertEquals(alightAtStopPos, leg.alightStopPosInPattern());
    assertEquals(SIMPLE_TRIP_SHAPE, leg.tripShape());
  }

  @Test
  void getLegFromReferenceUnknownTrip() {
    ScheduledTransitLegReference scheduledTransitLegReference = new ScheduledTransitLegReference(
      FeedScopedId.ofNullable("XXX", "YYY"),
      SERVICE_DATE,
      0,
      1,
      STOP_1_ID,
      STOP_2_ID,
      null
    );
    assertNull(
      scheduledTransitLegReference.getLeg(
        transitService,
        shapeService,
        TransitAlertServiceTestFactory.empty()
      )
    );
  }

  @Test
  void getLegFromReferenceInvalidServiceDate() {
    ScheduledTransitLegReference scheduledTransitLegReference = new ScheduledTransitLegReference(
      SIMPLE_TRIP_ID,
      LocalDate.EPOCH,
      0,
      1,
      STOP_1_ID,
      STOP_2_ID,
      null
    );
    assertNull(
      scheduledTransitLegReference.getLeg(
        transitService,
        shapeService,
        TransitAlertServiceTestFactory.empty()
      )
    );
  }

  @Test
  void getLegFromReferenceMismatchOnBoardingStop() {
    ScheduledTransitLegReference scheduledTransitLegReference = new ScheduledTransitLegReference(
      SIMPLE_TRIP_ID,
      SERVICE_DATE,
      0,
      1,
      FeedScopedIdForTestFactory.id("invalid stop id"),
      STOP_2_ID,
      null
    );
    assertNull(
      scheduledTransitLegReference.getLeg(
        transitService,
        shapeService,
        TransitAlertServiceTestFactory.empty()
      )
    );
  }

  @Test
  void getLegFromReferenceMismatchOnAlightingStopSameParentStation() {
    // this tests substitutes the actual alighting stop (stop3a) by another stop (stop3b) that
    // belongs to the same parent station
    ScheduledTransitLegReference scheduledTransitLegReference = new ScheduledTransitLegReference(
      SIMPLE_TRIP_ID,
      SERVICE_DATE,
      0,
      2,
      STOP_1_ID,
      STOP_3_B_ID,
      null
    );
    assertNotNull(
      scheduledTransitLegReference.getLeg(
        transitService,
        shapeService,
        TransitAlertServiceTestFactory.empty()
      )
    );
  }

  @Test
  void getLegFromReferenceMultipleCallsInSameStationConsecutive() {
    ScheduledTransitLegReference scheduledTransitLegReference = new ScheduledTransitLegReference(
      TRIP_ID_WITH_MULTIPLE_CALLS,
      SERVICE_DATE,
      0,
      2,
      STOP_1_ID,
      STOP_3_B_ID,
      null
    );
    var leg = scheduledTransitLegReference.getLeg(
      transitService,
      shapeService,
      TransitAlertServiceTestFactory.empty()
    );
    assertNotNull(leg);
    assertEquals(TRIP_ID_WITH_MULTIPLE_CALLS, leg.trip().getId());
    assertEquals(SERVICE_DATE, leg.serviceDate());
    assertEquals(0, leg.boardStopPosInPattern());
    // a call at stop 3a is inserted into position 2, we prefer the exact match immediately
    // afterward
    assertEquals(3, leg.alightStopPosInPattern());
  }

  @Test
  void getLegFromReferenceMultipleCallsInSameStationNotConsecutive() {
    ScheduledTransitLegReference scheduledTransitLegReference = new ScheduledTransitLegReference(
      LOOP_TRIP_ID,
      SERVICE_DATE,
      0,
      2,
      STOP_1_ID,
      STOP_3_B_ID,
      null
    );
    var leg = scheduledTransitLegReference.getLeg(
      transitService,
      shapeService,
      TransitAlertServiceTestFactory.empty()
    );
    assertNotNull(leg);
    assertEquals(LOOP_TRIP_ID, leg.trip().getId());
    assertEquals(SERVICE_DATE, leg.serviceDate());
    assertEquals(0, leg.boardStopPosInPattern());
    // we assume that it is a platform change from stop 3B to stop 3A, rather than a loop added
    // into the trip
    assertEquals(2, leg.alightStopPosInPattern());
  }

  @Test
  void getLegFromReferenceWithAddedCall() {
    ScheduledTransitLegReference scheduledTransitLegReference = new ScheduledTransitLegReference(
      SIMPLE_TRIP_ID,
      SERVICE_DATE,
      0,
      1,
      STOP_1_ID,
      STOP_3_A_ID,
      null
    );
    var leg = scheduledTransitLegReference.getLeg(
      transitService,
      shapeService,
      TransitAlertServiceTestFactory.empty()
    );
    assertNotNull(leg);
    assertEquals(SIMPLE_TRIP_ID, leg.trip().getId());
    assertEquals(SERVICE_DATE, leg.serviceDate());
    assertEquals(0, leg.boardStopPosInPattern());
    assertEquals(2, leg.alightStopPosInPattern());
  }

  @Test
  void getLegFromReferenceWithAddedCallAndPlatformChange() {
    ScheduledTransitLegReference scheduledTransitLegReference = new ScheduledTransitLegReference(
      SIMPLE_TRIP_ID,
      SERVICE_DATE,
      0,
      1,
      STOP_1_ID,
      STOP_3_B_ID,
      null
    );
    var leg = scheduledTransitLegReference.getLeg(
      transitService,
      shapeService,
      TransitAlertServiceTestFactory.empty()
    );
    assertNotNull(leg);
    assertEquals(SIMPLE_TRIP_ID, leg.trip().getId());
    assertEquals(SERVICE_DATE, leg.serviceDate());
    assertEquals(0, leg.boardStopPosInPattern());
    assertEquals(2, leg.alightStopPosInPattern());
  }

  @Test
  void getLegFromReferenceWithRemovedCall() {
    ScheduledTransitLegReference scheduledTransitLegReference = new ScheduledTransitLegReference(
      SIMPLE_TRIP_ID,
      SERVICE_DATE,
      0,
      2,
      STOP_1_ID,
      STOP_2_ID,
      null
    );
    var leg = scheduledTransitLegReference.getLeg(
      transitService,
      shapeService,
      TransitAlertServiceTestFactory.empty()
    );
    assertNotNull(leg);
    assertEquals(SIMPLE_TRIP_ID, leg.trip().getId());
    assertEquals(SERVICE_DATE, leg.serviceDate());
    assertEquals(0, leg.boardStopPosInPattern());
    assertEquals(1, leg.alightStopPosInPattern());
  }

  @Test
  void getLegFromReferenceWithReversedCall() {
    ScheduledTransitLegReference scheduledTransitLegReference = new ScheduledTransitLegReference(
      SIMPLE_TRIP_ID,
      SERVICE_DATE,
      0,
      2,
      STOP_3_A_ID,
      STOP_1_ID,
      null
    );
    assertNull(
      scheduledTransitLegReference.getLeg(
        transitService,
        shapeService,
        TransitAlertServiceTestFactory.empty()
      )
    );
  }

  @Test
  void getLegFromReferenceOutOfRangeAlightingStop() {
    ScheduledTransitLegReference scheduledTransitLegReference = new ScheduledTransitLegReference(
      SIMPLE_TRIP_ID,
      SERVICE_DATE,
      0,
      // last stop + 1
      NUMBER_OF_STOPS,
      STOP_1_ID,
      STOP_2_ID,
      null
    );
    var leg = scheduledTransitLegReference.getLeg(
      transitService,
      shapeService,
      TransitAlertServiceTestFactory.empty()
    );
    assertNotNull(leg);
    assertEquals(SIMPLE_TRIP_ID, leg.trip().getId());
    assertEquals(SERVICE_DATE, leg.serviceDate());
    assertEquals(0, leg.boardStopPosInPattern());
    // we assume that the timetable has changed and all intermediate stops have been removed
    assertEquals(1, leg.alightStopPosInPattern());
  }

  @Test
  void legReferenceCannotReferToBothTripAndTripOnServiceDate() {
    assertThrows(IllegalArgumentException.class, () ->
      new ScheduledTransitLegReference(
        SIMPLE_TRIP_ID,
        SERVICE_DATE,
        0,
        NUMBER_OF_STOPS,
        STOP_1_ID,
        STOP_2_ID,
        FeedScopedIdForTestFactory.id("trip on date id")
      )
    );
  }

  @Test
  void legReferenceMustContainEitherTripOrTripOnServiceDate() {
    assertThrows(IllegalArgumentException.class, () ->
      new ScheduledTransitLegReference(
        null,
        SERVICE_DATE,
        0,
        NUMBER_OF_STOPS,
        STOP_1_ID,
        STOP_2_ID,
        null
      )
    );
  }

  @Test
  void legReferenceCannotReferToInconsistentServiceDateAndTripOnServiceDate() {
    ScheduledTransitLegReference scheduledTransitLegReference = new ScheduledTransitLegReference(
      null,
      SERVICE_DATE.plusDays(1),
      0,
      1,
      STOP_1_ID,
      STOP_2_ID,
      TRIP_ON_SERVICE_DATE_ID
    );
    assertNull(
      scheduledTransitLegReference.getLeg(
        transitService,
        shapeService,
        TransitAlertServiceTestFactory.empty()
      )
    );
  }

  @Test
  void getLegFromReferenceWithUnknownTripOnDate() {
    ScheduledTransitLegReference scheduledTransitLegReference = new ScheduledTransitLegReference(
      null,
      SERVICE_DATE,
      0,
      NUMBER_OF_STOPS,
      STOP_1_ID,
      STOP_2_ID,
      FeedScopedIdForTestFactory.id("unknown trip on date id")
    );
    assertNull(
      scheduledTransitLegReference.getLeg(
        transitService,
        shapeService,
        TransitAlertServiceTestFactory.empty()
      )
    );
  }

  @Test
  void getLegFromReferenceWithValidTripOnDate() {
    ScheduledTransitLegReference scheduledTransitLegReference = new ScheduledTransitLegReference(
      null,
      SERVICE_DATE,
      0,
      1,
      STOP_1_ID,
      STOP_2_ID,
      TRIP_ON_SERVICE_DATE_ID
    );
    ScheduledTransitLeg leg = scheduledTransitLegReference.getLeg(
      transitService,
      shapeService,
      TransitAlertServiceTestFactory.empty()
    );
    assertNotNull(leg);
    assertEquals(SIMPLE_TRIP_ID, leg.trip().getId());
    assertEquals(SERVICE_DATE, leg.serviceDate());
  }

  @Test
  void getLegFromReferenceWayOutOfRangeBoardingStop() {
    // Test for issue #6999: ArrayIndexOutOfBoundsException when stop position is way beyond
    // the number of stops in the pattern. The algorithm should gracefully search backwards
    // to find a match without throwing an exception.
    ScheduledTransitLegReference scheduledTransitLegReference = new ScheduledTransitLegReference(
      SIMPLE_TRIP_ID,
      SERVICE_DATE,
      // Way beyond the 3 stops in the pattern
      15,
      16,
      STOP_1_ID,
      STOP_2_ID,
      null
    );
    // Should handle gracefully by finding the closest matching stops, not throw ArrayIndexOutOfBoundsException
    var leg = scheduledTransitLegReference.getLeg(
      transitService,
      shapeService,
      TransitAlertServiceTestFactory.empty()
    );
    assertNotNull(leg);
    assertEquals(0, leg.boardStopPosInPattern());
    assertEquals(1, leg.alightStopPosInPattern());
  }

  @Test
  void getLegFromReferenceWayOutOfRangeAlightingStop() {
    // Test for issue #6999: ArrayIndexOutOfBoundsException when stop position is way beyond
    // the number of stops in the pattern
    ScheduledTransitLegReference scheduledTransitLegReference = new ScheduledTransitLegReference(
      SIMPLE_TRIP_ID,
      SERVICE_DATE,
      0,
      // Way beyond the 3 stops in the pattern
      15,
      STOP_1_ID,
      STOP_2_ID,
      null
    );
    // Should handle gracefully by finding the closest matching stop, or return null
    var leg = scheduledTransitLegReference.getLeg(
      transitService,
      shapeService,
      TransitAlertServiceTestFactory.empty()
    );
    assertNotNull(leg);
    assertEquals(0, leg.boardStopPosInPattern());
    assertEquals(1, leg.alightStopPosInPattern());
  }
}
