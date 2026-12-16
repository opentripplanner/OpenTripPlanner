package org.opentripplanner.routing.stoptimes;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.opentripplanner.GtfsTest;
import org.opentripplanner.core.model.basic.Cost;
import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.model.plan.Itinerary;
import org.opentripplanner.model.plan.Leg;
import org.opentripplanner.model.plan.leg.ScheduledTransitLeg;
import org.opentripplanner.model.plan.legreference.ScheduledTransitLegReference;
import org.opentripplanner.routing.alternativelegs.AlternativeLegs;
import org.opentripplanner.routing.alternativelegs.AlternativeLegsFilter;
import org.opentripplanner.routing.alternativelegs.NavigationDirection;
import org.opentripplanner.service.shape.ShapeTestFactory;
import org.opentripplanner.service.shape.dataimport.ShapeDataImport;
import org.opentripplanner.service.shape.model.CompactLineStringSequence;
import org.opentripplanner.service.transitalert.TransitAlertServiceTestFactory;
import org.opentripplanner.standalone.api.TestServerContext;
import org.opentripplanner.transit.model.network.TripPattern;
import org.opentripplanner.transit.model.timetable.Trip;
import org.opentripplanner.transit.repository.DefaultTimetableRepository;
import org.opentripplanner.transit.service.DefaultTransitService;

/**
 * Check that the correct alternative legs are found, and that the search traverses the date
 * boundary correctly
 */
class AlternativeLegsTest extends GtfsTest {

  private static final FeedScopedId STOP_ID_B = new FeedScopedId(FEED_ID, "B");
  private static final FeedScopedId STOP_ID_C = new FeedScopedId(FEED_ID, "C");
  private static final FeedScopedId STOP_ID_X = new FeedScopedId(FEED_ID, "X");
  private static final FeedScopedId STOP_ID_Y = new FeedScopedId(FEED_ID, "Y");

  @Override
  public String getFeedName() {
    return "gtfs/simple";
  }

  @Test
  void testPreviousLegs() {
    var transitService = new DefaultTransitService(
      transitRepository,
      DefaultTimetableRepository.scheduledOnly(timetableDataImport.toScheduledTimetableData())
    );
    var shapeService = TestServerContext.createShapeService(
      ShapeTestFactory.shapeDataImport(timetableDataImport.getAllTripPatterns())
    );

    var originalLeg = new ScheduledTransitLegReference(
      new FeedScopedId(FEED_ID, "1.2"),
      LocalDate.parse("2022-04-02"),
      1,
      2,
      STOP_ID_B,
      STOP_ID_C,
      null
    ).getLeg(transitService, shapeService, TransitAlertServiceTestFactory.empty());

    final List<ScheduledTransitLeg> alternativeLegs = AlternativeLegs.getAlternativeLegs(
      originalLeg,
      3,
      transitService,
      shapeService,
      NavigationDirection.PREVIOUS,
      AlternativeLegsFilter.NO_FILTER
    );

    var legs = toString(alternativeLegs);

    var expected =
      "B ~ BUS 2 0:20 0:30 ~ C [], " +
      "B ~ BUS 1 0:10 0:20 ~ C [], " +
      // Previous day
      "B ~ BUS 1 8:20 8:30 ~ C []";

    assertEquals(expected, legs);
  }

  @Test
  void testNextLegs() {
    var transitService = new DefaultTransitService(
      transitRepository,
      DefaultTimetableRepository.scheduledOnly(timetableDataImport.toScheduledTimetableData())
    );

    ShapeDataImport shapeDataImport = ShapeTestFactory.shapeDataImport(
      timetableDataImport.getAllTripPatterns()
    );
    Trip tripWithOwnShape = transitService.getTrip(new FeedScopedId(FEED_ID, "1.3"));
    TripPattern tripPattern = transitService.findPattern(tripWithOwnShape);
    CompactLineStringSequence tripShape = ShapeTestFactory.straightLine(60.0, 3);
    shapeDataImport.setTripShape(tripPattern, tripWithOwnShape.getId(), tripShape);
    var shapeService = TestServerContext.createShapeService(shapeDataImport);

    var originalLeg = new ScheduledTransitLegReference(
      new FeedScopedId(FEED_ID, "2.2"),
      LocalDate.parse("2022-04-02"),
      0,
      1,
      STOP_ID_B,
      STOP_ID_C,
      null
    ).getLeg(transitService, shapeService, TransitAlertServiceTestFactory.empty());

    final List<ScheduledTransitLeg> alternativeLegs = AlternativeLegs.getAlternativeLegs(
      originalLeg,
      3,
      transitService,
      shapeService,
      NavigationDirection.NEXT,
      AlternativeLegsFilter.NO_FILTER
    );

    var legs = toString(alternativeLegs);

    var expected =
      "B ~ BUS 3 1:00 1:10 ~ C [], " +
      "B ~ BUS 1 8:20 8:30 ~ C [], " +
      // Next day
      "B ~ BUS 1 0:10 0:20 ~ C []";

    assertEquals(expected, legs);
    assertEquals(tripShape, alternativeLegs.get(1).tripShape());
    assertEquals(shapeService.getTripPatternShape(tripPattern), alternativeLegs.get(2).tripShape());
  }

  @Test
  void testCircularRoutes() {
    var transitService = new DefaultTransitService(
      transitRepository,
      DefaultTimetableRepository.scheduledOnly(timetableDataImport.toScheduledTimetableData())
    );
    var shapeService = TestServerContext.createShapeService(
      ShapeTestFactory.shapeDataImport(timetableDataImport.getAllTripPatterns())
    );

    var originalLeg = new ScheduledTransitLegReference(
      new FeedScopedId(FEED_ID, "19.1"),
      LocalDate.parse("2022-04-02"),
      1,
      2,
      STOP_ID_X,
      STOP_ID_Y,
      null
    ).getLeg(transitService, shapeService, TransitAlertServiceTestFactory.empty());

    final List<ScheduledTransitLeg> alternativeLegs = AlternativeLegs.getAlternativeLegs(
      originalLeg,
      2,
      transitService,
      shapeService,
      NavigationDirection.NEXT,
      AlternativeLegsFilter.NO_FILTER
    );

    var legs = toString(alternativeLegs);

    assertEquals("X ~ BUS 19 10:30 10:40 ~ Y [], X ~ BUS 19 10:00 10:10 ~ Y []", legs);
  }

  @Test
  void testComplexCircularRoutes() {
    var transitService = new DefaultTransitService(
      transitRepository,
      DefaultTimetableRepository.scheduledOnly(timetableDataImport.toScheduledTimetableData())
    );
    var shapeService = TestServerContext.createShapeService(
      ShapeTestFactory.shapeDataImport(timetableDataImport.getAllTripPatterns())
    );

    var originalLeg = new ScheduledTransitLegReference(
      new FeedScopedId(FEED_ID, "19.1"),
      LocalDate.parse("2022-04-02"),
      1,
      7,
      STOP_ID_X,
      STOP_ID_B,
      null
    ).getLeg(transitService, shapeService, TransitAlertServiceTestFactory.empty());

    final List<ScheduledTransitLeg> alternativeLegs = AlternativeLegs.getAlternativeLegs(
      originalLeg,
      2,
      transitService,
      shapeService,
      NavigationDirection.NEXT,
      AlternativeLegsFilter.NO_FILTER
    );
    var legs = toString(alternativeLegs);

    var expected = String.join(", ", List.of("X ~ BUS 19 10:30 11:00 ~ B []"));
    assertEquals(expected, legs);
  }

  private static String toString(List<ScheduledTransitLeg> alternativeLegs) {
    return Itinerary.toStr(
      alternativeLegs
        .stream()
        .map(Leg.class::cast)
        .map(List::of)
        .map(it -> Itinerary.ofScheduledTransit(it).withGeneralizedCost(Cost.ZERO).build())
        .toList()
    );
  }
}
