package org.opentripplanner.apis.gtfs.datafetchers;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.opentripplanner.apis.support.graphql.DataFetchingSupport.dataFetchingEnvironment;
import static org.opentripplanner.core.model.id.FeedScopedIdForTestFactory.id;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.Test;
import org.opentripplanner.apis.gtfs.generated.GraphQLTypes;
import org.opentripplanner.apis.gtfs.model.RealTimeTripStateModel;
import org.opentripplanner.core.model.deduplicator.DeduplicatorService;
import org.opentripplanner.model.plan.PlanTestConstants;
import org.opentripplanner.model.plan.leg.ScheduledTransitLeg;
import org.opentripplanner.model.plan.leg.ScheduledTransitLegBuilder;
import org.opentripplanner.model.plan.leg.StopArrival;
import org.opentripplanner.model.plan.leg.StreetLeg;
import org.opentripplanner.service.shape.model.CompactLineStringSequence;
import org.opentripplanner.service.shape.model.TripShapeFactory;
import org.opentripplanner.street.search.TraverseMode;
import org.opentripplanner.transit.model.TransitTestEnvironment;
import org.opentripplanner.transit.model.TripInput;
import org.opentripplanner.transit.model._data.TransitRepositoryForTest;
import org.opentripplanner.transit.model.network.StopPattern;
import org.opentripplanner.transit.model.network.TripPattern;
import org.opentripplanner.transit.model.site.AreaStop;
import org.opentripplanner.transit.model.site.GroupStop;
import org.opentripplanner.transit.model.site.RegularStop;
import org.opentripplanner.transit.model.site.StopLocation;
import org.opentripplanner.transit.model.timetable.ScheduledTripTimes;
import org.opentripplanner.transit.model.timetable.Trip;

class LegImplTest implements PlanTestConstants {

  private static final TransitRepositoryForTest MODEL = TransitRepositoryForTest.of();
  private static final AreaStop AREA_STOP = MODEL.areaStop("a1").build();
  private static final RegularStop REGULAR_STOP = MODEL.stop("r1", 60.0, 10.0).build();
  private static final GroupStop GROUP_STOP = MODEL.groupStop("g1", REGULAR_STOP);
  private static final StopPattern STOP_PATTERN = TransitRepositoryForTest.stopPattern(
    REGULAR_STOP,
    REGULAR_STOP,
    AREA_STOP,
    GROUP_STOP,
    REGULAR_STOP
  );
  private static final Trip TRIP = TransitRepositoryForTest.trip("trip1").build();
  private static final TripPattern PATTERN = TransitRepositoryForTest.tripPattern(
    "p",
    TRIP.getRoute()
  )
    .withStopPattern(STOP_PATTERN)
    .build();
  private static final CompactLineStringSequence PATTERN_GEOMETRY = TripShapeFactory.straightLines(
    PATTERN.getStopPattern(),
    DeduplicatorService.NOOP
  );

  private static final ScheduledTripTimes TRIP_TIMES = ScheduledTripTimes.of()
    .withArrivalTimes("10:00 11:00 12:00 13:00 14:00")
    .withGtfsSequenceOfStopIndex(new int[] { 0, 1, 2, 3 })
    .withTrip(TRIP)
    .build();
  private static final ZonedDateTime TIME = ZonedDateTime.parse("2025-06-26T10:25:28+02:00");
  private static final ScheduledTransitLeg LEG = new ScheduledTransitLegBuilder<>()
    .withStartTime(TIME)
    .withEndTime(TIME)
    .withZoneId(TIME.getZone())
    .withServiceDate(TIME.toLocalDate())
    .withTripTimes(TRIP_TIMES)
    .withBoardStopIndexInPattern(0)
    .withAlightStopIndexInPattern(4)
    .withTripPattern(PATTERN)
    .withTripShape(PATTERN_GEOMETRY)
    .build();
  private static final LegImpl IMPL = new LegImpl();
  private static final Map<String, Object> INCLUDE_STOP_ONLY = Map.of(
    "include",
    List.of(GraphQLTypes.GraphQLStopType.STOP)
  );
  private static final ZonedDateTime ANY_TIME = ZonedDateTime.of(
    2025,
    10,
    21,
    13,
    59,
    45,
    0,
    ZoneId.of("UTC")
  );
  private static final StreetLeg WALK_LEG = StreetLeg.of()
    .withStartTime(ANY_TIME)
    .withEndTime(ANY_TIME.plusMinutes(23))
    .withMode(TraverseMode.WALK)
    .build();

  @Test
  void intermediateStops() throws Exception {
    var env = dataFetchingEnvironment(LEG);
    var stops = IMPL.intermediateStops().get(env);
    assertThat(stops).containsExactly(REGULAR_STOP, AREA_STOP, GROUP_STOP);
  }

  @Test
  void intermediateStopsWithFilter() throws Exception {
    var env = dataFetchingEnvironment(LEG, INCLUDE_STOP_ONLY);
    var stops = IMPL.intermediateStops().get(env);
    assertThat(stops).containsExactly(REGULAR_STOP);
  }

  @Test
  void intermediatePlaces() throws Exception {
    var env = dataFetchingEnvironment(LEG);
    var stops = toStops(IMPL.intermediatePlaces().get(env));
    assertThat(stops).containsExactly(REGULAR_STOP, AREA_STOP, GROUP_STOP);
  }

  @Test
  void walkLeg() throws Exception {
    var env = dataFetchingEnvironment(WALK_LEG);
    assertNull(IMPL.intermediatePlaces().get(env));
  }

  @Test
  void walkLegWithFilter() throws Exception {
    var env = dataFetchingEnvironment(WALK_LEG, INCLUDE_STOP_ONLY);
    assertNull(IMPL.intermediateStops().get(env));
  }

  @Test
  void tripOnServiceDate() throws Exception {
    var serviceDate = LocalDate.of(2024, 1, 15);
    var envBuilder = TransitTestEnvironment.of(serviceDate);
    var stopA = envBuilder.stop("A");
    var stopB = envBuilder.stop("B");
    var tripInput = TripInput.of("Trip1")
      .withWithTripOnServiceDate("Tosd1")
      .addStop(stopA, "10:00:00", "10:00:00")
      .addStop(stopB, "11:00:00", "11:00:00");
    var env = envBuilder.addTrip(tripInput).build();
    var transitService = env.transitService();

    var tripData = env.tripData("Trip1");
    var patternGeometry = TripShapeFactory.straightLines(
      tripData.scheduledTripPattern().getStopPattern(),
      DeduplicatorService.NOOP
    );
    var leg = new ScheduledTransitLegBuilder<>()
      .withStartTime(ZonedDateTime.of(serviceDate, LocalTime.of(10, 0), env.timeZone()))
      .withEndTime(ZonedDateTime.of(serviceDate, LocalTime.of(11, 0), env.timeZone()))
      .withZoneId(env.timeZone())
      .withServiceDate(serviceDate)
      .withTripTimes(tripData.scheduledTripTimes())
      .withTripPattern(tripData.scheduledTripPattern())
      .withTripShape(patternGeometry)
      .withBoardStopIndexInPattern(0)
      .withAlightStopIndexInPattern(1)
      .build();

    var dfEnv = dataFetchingEnvironment(leg, Map.of(), transitService, env.shapeService());
    var tripOnServiceDate = IMPL.tripOnServiceDate().get(dfEnv);
    assertEquals(transitService.getTripOnServiceDate(id("Tosd1")), tripOnServiceDate);

    // The TripOnServiceDate returned by the leg is the same one TripOnServiceDateImpl resolves
    // realTimeTripState over, so the real-time state is reachable from the leg.
    var tosdEnv = dataFetchingEnvironment(
      tripOnServiceDate,
      Map.of(),
      transitService,
      env.shapeService()
    );
    assertEquals(
      new RealTimeTripStateModel(false, false, false, false, false),
      new TripOnServiceDateImpl().realTimeTripState().get(tosdEnv)
    );
  }

  @Test
  void tripOnServiceDateNullForWalkLeg() throws Exception {
    var env = dataFetchingEnvironment(WALK_LEG);
    assertNull(IMPL.tripOnServiceDate().get(env));
  }

  private static Stream<StopLocation> toStops(Iterable<StopArrival> stopArrivals) {
    return StreamSupport.stream(stopArrivals.spliterator(), false).map(s -> s.place.stop);
  }
}
