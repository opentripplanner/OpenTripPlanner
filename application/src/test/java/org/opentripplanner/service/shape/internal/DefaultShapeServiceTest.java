package org.opentripplanner.service.shape.internal;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.opentripplanner.core.model.id.FeedScopedIdForTestFactory.id;
import static org.opentripplanner.service.shape.ShapeAssertions.assertStraightLines;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.service.shape.ScheduledShapeData;
import org.opentripplanner.service.shape.ShapeTestFactory;
import org.opentripplanner.service.shape.model.CompactLineStringSequence;
import org.opentripplanner.transit.model._data.TransitRepositoryForTest;
import org.opentripplanner.transit.model.network.Route;
import org.opentripplanner.transit.model.network.StopPattern;
import org.opentripplanner.transit.model.network.TripPattern;
import org.opentripplanner.transit.model.site.RegularStop;

class DefaultShapeServiceTest {

  private static final TransitRepositoryForTest TEST_MODEL = TransitRepositoryForTest.of();
  private static final Route ROUTE = TransitRepositoryForTest.route("route").build();
  private static final RegularStop STOP_A = TEST_MODEL.stop("A").build();
  private static final RegularStop STOP_B = TEST_MODEL.stop("B").build();
  private static final StopPattern STOP_PATTERN = TransitRepositoryForTest.stopPattern(
    STOP_A,
    STOP_B
  );

  private static final TripPattern SCHEDULED_PATTERN = TransitRepositoryForTest.tripPattern(
    "scheduled",
    ROUTE
  )
    .withStopPattern(STOP_PATTERN)
    .build();
  private static final TripPattern RT_PATTERN = TransitRepositoryForTest.tripPattern("rt", ROUTE)
    .withStopPattern(STOP_PATTERN)
    .withRealTimeAddedTrip()
    .build();
  private static final TripPattern MISSING_SCHEDULED_PATTERN = TransitRepositoryForTest.tripPattern(
    "missing-scheduled",
    ROUTE
  )
    .withStopPattern(STOP_PATTERN)
    .build();
  private static final FeedScopedId TRIP_WITH_OWN_SHAPE = id("tripWithShape");
  private static final FeedScopedId TRIP_WITHOUT_OWN_SHAPE = id("trip");

  private static final CompactLineStringSequence SCHEDULED_TRIP_PATTERN_SHAPE =
    ShapeTestFactory.straightLine(60.0, 2);
  private static final CompactLineStringSequence RT_TRIP_PATTERN_SHAPE =
    ShapeTestFactory.straightLine(61.0, 2);
  private static final CompactLineStringSequence OVERRIDING_TRIP_PATTERN_SHAPE =
    ShapeTestFactory.straightLine(62.0, 2);
  private static final CompactLineStringSequence TRIP_SHAPE = ShapeTestFactory.straightLine(
    63.0,
    2
  );

  private final DefaultShapeRepository repository = new DefaultShapeRepository(
    ScheduledShapeData.of(
      Map.of(SCHEDULED_PATTERN.getId(), SCHEDULED_TRIP_PATTERN_SHAPE),
      Map.of(SCHEDULED_PATTERN.getId(), Map.of(TRIP_WITH_OWN_SHAPE, TRIP_SHAPE))
    )
  );

  @Test
  void scheduledTripPatternShapeIsServed() {
    var service = new DefaultShapeService(repository.createSnapshot());

    assertSame(SCHEDULED_TRIP_PATTERN_SHAPE, service.getTripPatternShape(SCHEDULED_PATTERN));
  }

  @Test
  void realTimeTripPatternShapeIsServed() {
    repository.setTripPatternShape(RT_PATTERN, RT_TRIP_PATTERN_SHAPE);
    var service = new DefaultShapeService(repository.createSnapshot());

    assertSame(RT_TRIP_PATTERN_SHAPE, service.getTripPatternShape(RT_PATTERN));
  }

  @Test
  void realTimeTripPatternShapeTakesPrecedenceOverScheduled() {
    repository.setTripPatternShape(SCHEDULED_PATTERN, OVERRIDING_TRIP_PATTERN_SHAPE);
    var service = new DefaultShapeService(repository.createSnapshot());

    assertSame(OVERRIDING_TRIP_PATTERN_SHAPE, service.getTripPatternShape(SCHEDULED_PATTERN));
  }

  @Test
  void serviceOverTheMutableRepositorySeesUncommittedWrites() {
    var service = new DefaultShapeService(repository);
    repository.setTripPatternShape(RT_PATTERN, RT_TRIP_PATTERN_SHAPE);

    assertSame(RT_TRIP_PATTERN_SHAPE, service.getTripPatternShape(RT_PATTERN));
  }

  @Test
  void serviceUsesStraightLinesForAMissingRealTimeShape() {
    var service = new DefaultShapeService(repository.createSnapshot());

    repository.setTripPatternShape(RT_PATTERN, RT_TRIP_PATTERN_SHAPE);

    assertStraightLines(RT_PATTERN, service.getTripPatternShape(RT_PATTERN));
  }

  @Test
  void serviceUsesStraightLinesForAMissingScheduledShape() {
    var service = new DefaultShapeService(repository.createSnapshot());

    assertStraightLines(
      MISSING_SCHEDULED_PATTERN,
      service.getTripPatternShape(MISSING_SCHEDULED_PATTERN)
    );
  }

  @Test
  void tripShapeTakesPrecedenceOverTripPatternShape() {
    var service = new DefaultShapeService(repository.createSnapshot());

    assertSame(TRIP_SHAPE, service.getTripShape(SCHEDULED_PATTERN, TRIP_WITH_OWN_SHAPE));
  }

  @Test
  void tripWithoutOwnShapeGetsTripPatternShape() {
    var service = new DefaultShapeService(repository.createSnapshot());

    assertSame(
      SCHEDULED_TRIP_PATTERN_SHAPE,
      service.getTripShape(SCHEDULED_PATTERN, TRIP_WITHOUT_OWN_SHAPE)
    );
  }

  @Test
  void tripShapeIsNotUsedOnAnotherTripPattern() {
    repository.setTripPatternShape(RT_PATTERN, RT_TRIP_PATTERN_SHAPE);
    var service = new DefaultShapeService(repository.createSnapshot());

    assertSame(RT_TRIP_PATTERN_SHAPE, service.getTripShape(RT_PATTERN, TRIP_WITH_OWN_SHAPE));
  }
}
