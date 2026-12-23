package org.opentripplanner.updater.vehicle_position;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.opentripplanner.standalone.config.routerconfig.updaters.VehiclePositionsUpdaterConfig.VehiclePositionFeature.OCCUPANCY;
import static org.opentripplanner.standalone.config.routerconfig.updaters.VehiclePositionsUpdaterConfig.VehiclePositionFeature.POSITION;
import static org.opentripplanner.standalone.config.routerconfig.updaters.VehiclePositionsUpdaterConfig.VehiclePositionFeature.STOP_POSITION;
import static org.opentripplanner.updater.spi.UpdateErrorType.AMBIGIOUS_TRIP_REFERENCE;
import static org.opentripplanner.updater.spi.UpdateErrorType.TRIP_NOT_FOUND_IN_PATTERN;
import static org.opentripplanner.utils.time.TimeUtils.time;

import com.google.transit.realtime.GtfsRealtime;
import com.google.transit.realtime.GtfsRealtime.TripDescriptor;
import com.google.transit.realtime.GtfsRealtime.VehiclePosition;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.opentripplanner._support.time.ZoneIds;
import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.core.model.id.FeedScopedIdForTestFactory;
import org.opentripplanner.model.StopTime;
import org.opentripplanner.service.realtimevehicles.RealtimeVehicleRepository;
import org.opentripplanner.service.realtimevehicles.internal.DefaultRealtimeVehicleRepository;
import org.opentripplanner.service.realtimevehicles.internal.RealtimeVehicleRepositoryLifecycle;
import org.opentripplanner.service.realtimevehicles.model.RealtimeVehicle;
import org.opentripplanner.standalone.config.routerconfig.updaters.VehiclePositionsUpdaterConfig;
import org.opentripplanner.street.geometry.WgsCoordinate;
import org.opentripplanner.transit.model._data.TransitRepositoryForTest;
import org.opentripplanner.transit.model.framework.Deduplicator;
import org.opentripplanner.transit.model.network.Route;
import org.opentripplanner.transit.model.network.StopPattern;
import org.opentripplanner.transit.model.network.TripPattern;
import org.opentripplanner.transit.model.timetable.FrequencyEntry;
import org.opentripplanner.transit.model.timetable.OccupancyStatus;
import org.opentripplanner.transit.model.timetable.ScheduledTripTimes;
import org.opentripplanner.transit.model.timetable.Timetable;
import org.opentripplanner.transit.model.timetable.Trip;
import org.opentripplanner.transit.model.timetable.TripTimesFactory;

public class RealtimeVehicleMatcherTest {

  private final TransitRepositoryForTest testModel = TransitRepositoryForTest.of();

  private static final Route ROUTE = TransitRepositoryForTest.route("1").build();
  private static final Set<VehiclePositionsUpdaterConfig.VehiclePositionFeature> FEATURES = Set.of(
    POSITION,
    STOP_POSITION,
    OCCUPANCY
  );
  ZoneId zoneId = ZoneIds.BERLIN;
  String tripId = "trip1";
  FeedScopedId scopedTripId = FeedScopedIdForTestFactory.id(tripId);

  @Test
  public void matchRealtimeVehiclesToTrip() {
    var pos = vehiclePosition(tripId);
    testVehiclePositions(pos);
  }

  @Test
  public void testOccupancy() {
    var pos = vehiclePosition(tripId);
    var posWithOccupancy = pos
      .toBuilder()
      .setOccupancyStatus(VehiclePosition.OccupancyStatus.FEW_SEATS_AVAILABLE)
      .build();
    testVehiclePositionOccupancy(posWithOccupancy);
  }

  @Test
  @DisplayName("If the vehicle position has no start_date we need to guess the service day")
  public void inferStartDate() {
    var posWithoutServiceDate = VehiclePosition.newBuilder()
      .setTrip(TripDescriptor.newBuilder().setTripId(tripId).build())
      .setStopId("stop-1")
      .setPosition(
        GtfsRealtime.Position.newBuilder().setLatitude(1).setLongitude(1).setBearing(30).build()
      )
      .build();
    testVehiclePositions(posWithoutServiceDate);
  }

  @ParameterizedTest
  @ValueSource(booleans = { true, false })
  void tripNotFoundInPattern(boolean hasStopTimes) {
    var repository = new DefaultRealtimeVehicleRepository();

    final String secondTripId = "trip2";

    var trip1 = TransitRepositoryForTest.trip(tripId).build();
    var trip2 = TransitRepositoryForTest.trip(secondTripId).build();

    List<StopTime> stopTimes = hasStopTimes
      ? testModel.stopTimesEvery5Minutes(3, trip1, "11:00")
      : List.of();
    var pattern = tripPattern(trip1, stopTimes);

    var matcher = matcher(
      ignored -> trip2,
      ignored -> pattern,
      repository,
      (tripPattern, ignored) -> tripPattern.getScheduledTimetable()
    );

    var positions = hasStopTimes
      ? List.of(vehiclePosition(secondTripId))
      : List.of(vehiclePosition(secondTripId, null));
    var result = matcher.applyRealtimeVehicleUpdates(positions);

    assertEquals(1, result.failed());
    assertEquals(Set.of(TRIP_NOT_FOUND_IN_PATTERN), result.failures().keySet());
  }

  @Test
  void matchTripTimesFromRealtimeTimetable() {
    var repository = new DefaultRealtimeVehicleRepository();
    var trip = TransitRepositoryForTest.trip(tripId).build();
    var stopTimes = List.of(
      testModel.stopTime(trip, 0),
      testModel.stopTime(trip, 1),
      testModel.stopTime(trip, 2)
    );
    var stopPattern = new StopPattern(stopTimes);
    var pattern = TripPattern.of(trip.getId())
      .withStopPattern(stopPattern)
      .withRoute(ROUTE)
      .build();
    var realtimeTimetable = Timetable.of()
      .withTripPattern(pattern)
      .addTripTimes(TripTimesFactory.tripTimes(trip, stopTimes, new Deduplicator()))
      .build();

    var matcher = matcher(
      ignored -> trip,
      ignored -> pattern,
      repository,
      (ignoredPattern, ignoredDate) -> realtimeTimetable
    );

    var result = matcher.applyRealtimeVehicleUpdates(List.of(vehiclePosition(tripId)));

    assertEquals(1, result.successful());
    assertEquals(0, result.failed());
    var realtimeVehicles = vehicles(repository, pattern);
    assertThat(realtimeVehicles).hasSize(1);
    assertEquals(tripId, realtimeVehicles.get(0).trip().getId().getId());
  }

  @Test
  void matchStopSequenceFromRealtimeTimetable() {
    var repository = new DefaultRealtimeVehicleRepository();
    var trip = TransitRepositoryForTest.trip(tripId).build();
    var scheduledStopTimes = List.of(
      testModel.stopTime(trip, 1),
      testModel.stopTime(trip, 2),
      testModel.stopTime(trip, 3)
    );
    var realtimeStopTimes = List.of(
      testModel.stopTime(trip, 10, scheduledStopTimes.get(0).getStop()),
      testModel.stopTime(trip, 20, scheduledStopTimes.get(1).getStop()),
      testModel.stopTime(trip, 30, scheduledStopTimes.get(2).getStop())
    );
    var pattern = tripPattern(trip, scheduledStopTimes);
    var realtimeTimetable = Timetable.of()
      .withTripPattern(pattern)
      .addTripTimes(TripTimesFactory.tripTimes(trip, realtimeStopTimes, new Deduplicator()))
      .build();

    var matcher = matcher(
      ignored -> trip,
      ignored -> pattern,
      repository,
      (ignoredPattern, ignoredDate) -> realtimeTimetable
    );

    var pos = VehiclePosition.newBuilder()
      .setTrip(TripDescriptor.newBuilder().setTripId(tripId).build())
      .setCurrentStopSequence(20)
      .build();

    var result = matcher.applyRealtimeVehicleUpdates(List.of(pos));

    assertEquals(1, result.successful());
    assertEquals(
      "F:stop-2",
      vehicles(repository, pattern).get(0).stop().orElseThrow().stop().getId().toString()
    );
  }

  @ParameterizedTest
  @ValueSource(ints = { 10, 20, 30 })
  void matchCurrentStopSequence(int stopSequence) {
    var repository = new DefaultRealtimeVehicleRepository();

    var tripId = "trip1";
    var scopedTripId = FeedScopedIdForTestFactory.id(tripId);
    var trip1 = TransitRepositoryForTest.trip(tripId).build();

    var stopTimes = List.of(
      testModel.stopTime(trip1, 10),
      testModel.stopTime(trip1, 20),
      testModel.stopTime(trip1, 30)
    );
    var pattern1 = tripPattern(trip1, stopTimes);

    var tripForId = Map.of(scopedTripId, trip1);
    var patternForTrip = Map.of(trip1, pattern1);

    var matcher = matcher(tripForId::get, patternForTrip::get, repository, (tripPattern, ignored) ->
      tripPattern.getScheduledTimetable()
    );

    var pos = VehiclePosition.newBuilder()
      .setTrip(TripDescriptor.newBuilder().setTripId(tripId).build())
      .setCurrentStopSequence(stopSequence)
      .build();

    var positions = List.of(pos);

    // Execute the same match-to-pattern step as the runner
    matcher.applyRealtimeVehicleUpdates(positions);

    // ensure that gtfs-rt was matched to an OTP pattern correctly
    assertThat(vehicles(repository, pattern1)).hasSize(1);
    var nextStop = vehicles(repository, pattern1).get(0).stop();
    assertThat(nextStop).isPresent();
    assertEquals("F:stop-" + stopSequence, nextStop.orElseThrow().stop().getId().toString());
  }

  @Test
  void invalidStopSequence() {
    var posWithInvalidSequence = VehiclePosition.newBuilder()
      .setTrip(TripDescriptor.newBuilder().setTripId(tripId).build())
      .setCurrentStopSequence(99)
      .setPosition(
        GtfsRealtime.Position.newBuilder().setLatitude(1).setLongitude(1).setBearing(30).build()
      )
      .build();
    testVehiclePositions(posWithInvalidSequence);
  }

  @Test
  @DisplayName("A vehicle position for a frequency-based trip is matched using its start_time")
  void matchFrequencyBasedTrip() {
    var repository = new DefaultRealtimeVehicleRepository();

    var trip = TransitRepositoryForTest.trip(tripId).build();
    var stopTimes = List.of(
      testModel.stopTime(trip, 0, time("10:00:00")),
      testModel.stopTime(trip, 1, time("10:05:00")),
      testModel.stopTime(trip, 2, time("10:10:00"))
    );
    var frequencyTripTimes = TripTimesFactory.tripTimes(trip, stopTimes, new Deduplicator());
    var frequencyEntry = new FrequencyEntry(
      time("10:00:00"),
      time("12:00:00"),
      (int) Duration.ofMinutes(10).toSeconds(),
      false,
      frequencyTripTimes
    );

    var stopPattern = new StopPattern(stopTimes);
    var pattern = TripPattern.of(trip.getId())
      .withStopPattern(stopPattern)
      .withRoute(ROUTE)
      .withScheduledTimeTableBuilder(builder -> builder.addFrequencyEntry(frequencyEntry))
      .build();

    var tripForId = Map.of(scopedTripId, trip);
    var patternForTrip = Map.of(trip, pattern);

    // an untouched pattern has no vehicle positions
    assertThat(vehicles(repository, pattern)).isEmpty();

    var matcher = matcher(tripForId::get, patternForTrip::get, repository, (tripPattern, ignored) ->
      tripPattern.getScheduledTimetable()
    );

    var pos = VehiclePosition.newBuilder()
      .setTrip(
        TripDescriptor.newBuilder()
          .setTripId(tripId)
          .setStartDate("20220314")
          .setStartTime("10:00:00")
          .build()
      )
      .setStopId("stop-1")
      .setPosition(
        GtfsRealtime.Position.newBuilder().setLatitude(1).setLongitude(1).setBearing(30).build()
      )
      .build();

    matcher.applyRealtimeVehicleUpdates(List.of(pos));

    var realtimeVehicles = vehicles(repository, pattern);
    assertThat(realtimeVehicles).hasSize(1);

    var parsedVehicle = realtimeVehicles.get(0);
    assertEquals(tripId, parsedVehicle.trip().getId().getId());
    assertEquals("F:stop-1", parsedVehicle.stop().get().stop().getId().toString());
  }

  @Test
  @DisplayName(
    "A vehicle position matching several frequency entries at the same start_time is rejected as ambiguous"
  )
  void matchAmbiguousFrequencyBasedTrip() {
    var repository = new DefaultRealtimeVehicleRepository();

    var trip = TransitRepositoryForTest.trip(tripId).build();
    var stopTimes = List.of(
      testModel.stopTime(trip, 0, time("10:00:00")),
      testModel.stopTime(trip, 1, time("10:05:00")),
      testModel.stopTime(trip, 2, time("10:10:00"))
    );
    var frequencyTripTimes = TripTimesFactory.tripTimes(trip, stopTimes, new Deduplicator());

    // two overlapping frequency entries that both start at 10:00:00, e.g. a peak and an
    // off-peak headway defined for the same time window
    var frequencyEntry1 = new FrequencyEntry(
      time("10:00:00"),
      time("12:00:00"),
      (int) Duration.ofMinutes(10).toSeconds(),
      false,
      frequencyTripTimes
    );
    var frequencyEntry2 = new FrequencyEntry(
      time("10:00:00"),
      time("11:00:00"),
      (int) Duration.ofMinutes(5).toSeconds(),
      false,
      frequencyTripTimes
    );

    var stopPattern = new StopPattern(stopTimes);
    var pattern = TripPattern.of(trip.getId())
      .withStopPattern(stopPattern)
      .withRoute(ROUTE)
      .withScheduledTimeTableBuilder(builder ->
        builder.addFrequencyEntry(frequencyEntry1).addFrequencyEntry(frequencyEntry2)
      )
      .build();

    var tripForId = Map.of(scopedTripId, trip);
    var patternForTrip = Map.of(trip, pattern);

    var matcher = matcher(tripForId::get, patternForTrip::get, repository, (tripPattern, ignored) ->
      tripPattern.getScheduledTimetable()
    );

    var pos = VehiclePosition.newBuilder()
      .setTrip(
        TripDescriptor.newBuilder()
          .setTripId(tripId)
          .setStartDate("20220314")
          .setStartTime("10:00:00")
          .build()
      )
      .setStopId("stop-1")
      .setPosition(
        GtfsRealtime.Position.newBuilder().setLatitude(1).setLongitude(1).setBearing(30).build()
      )
      .build();

    var result = matcher.applyRealtimeVehicleUpdates(List.of(pos));

    assertEquals(1, result.failed());
    assertEquals(Set.of(AMBIGIOUS_TRIP_REFERENCE), result.failures().keySet());
    assertThat(vehicles(repository, pattern)).isEmpty();
  }

  private void testVehiclePositions(VehiclePosition pos) {
    var repository = new DefaultRealtimeVehicleRepository();
    var trip = TransitRepositoryForTest.trip(tripId).build();
    var stopTimes = List.of(
      testModel.stopTime(trip, 0),
      testModel.stopTime(trip, 1),
      testModel.stopTime(trip, 2)
    );

    TripPattern pattern = tripPattern(trip, stopTimes);

    var tripForId = Map.of(scopedTripId, trip);
    var patternForTrip = Map.of(trip, pattern);

    // an untouched pattern has no vehicle positions
    assertThat(vehicles(repository, pattern)).isEmpty();

    var matcher = matcher(tripForId::get, patternForTrip::get, repository, (tripPattern, ignored) ->
      tripPattern.getScheduledTimetable()
    );

    var positions = List.of(pos);

    // Execute the same match-to-pattern step as the runner
    matcher.applyRealtimeVehicleUpdates(positions);

    // ensure that gtfs-rt was matched to an OTP pattern correctly
    var realtimeVehicles = vehicles(repository, pattern);
    assertThat(realtimeVehicles).hasSize(1);

    var parsedVehicle = realtimeVehicles.get(0);
    assertEquals(tripId, parsedVehicle.trip().getId().getId());
    assertEquals(new WgsCoordinate(1, 1), parsedVehicle.coordinates().get());
    assertEquals(30, parsedVehicle.heading().get());

    // if we have an empty list of updates then clear the positions from the previous update
    matcher.applyRealtimeVehicleUpdates(List.of());
    assertThat(vehicles(repository, pattern)).isEmpty();
  }

  private void testVehiclePositionOccupancy(VehiclePosition pos) {
    var repository = new DefaultRealtimeVehicleRepository();
    var trip = TransitRepositoryForTest.trip(tripId).build();
    var stopTimes = List.of(
      testModel.stopTime(trip, 0),
      testModel.stopTime(trip, 1),
      testModel.stopTime(trip, 2)
    );

    TripPattern pattern = tripPattern(trip, stopTimes);

    var tripForId = Map.of(scopedTripId, trip);
    var patternForTrip = Map.of(trip, pattern);

    // an untouched pattern has no vehicle positions
    assertThat(vehicles(repository, pattern)).isEmpty();

    var matcher = matcher(tripForId::get, patternForTrip::get, repository, (tripPattern, ignored) ->
      tripPattern.getScheduledTimetable()
    );

    var positions = List.of(pos);

    // Execute the same match-to-pattern step as the runner
    matcher.applyRealtimeVehicleUpdates(positions);

    // Check that occupancy for the trip is as set in original position
    var realtimeVehicles = vehicles(repository, pattern);
    assertThat(realtimeVehicles).hasSize(1);
    assertEquals(
      OccupancyStatus.FEW_SEATS_AVAILABLE,
      realtimeVehicles.get(0).occupancyStatus().orElseThrow()
    );
  }

  @Test
  public void clearOldTrips() {
    var repository = new DefaultRealtimeVehicleRepository();

    var tripId1 = "trip1";
    var tripId2 = "trip2";
    var scopedTripId1 = FeedScopedIdForTestFactory.id(tripId1);
    var scopedTripId2 = FeedScopedIdForTestFactory.id(tripId2);

    var trip1 = TransitRepositoryForTest.trip(tripId1).build();
    var trip2 = TransitRepositoryForTest.trip(tripId2).build();

    var stopTimes1 = List.of(
      testModel.stopTime(trip1, 0),
      testModel.stopTime(trip1, 1),
      testModel.stopTime(trip1, 2)
    );

    var stopTime2 = List.of(
      testModel.stopTime(trip1, 0),
      testModel.stopTime(trip1, 1),
      testModel.stopTime(trip2, 2)
    );

    var pattern1 = tripPattern(trip1, stopTimes1);
    var pattern2 = tripPattern(trip2, stopTime2);

    var tripForId = Map.of(scopedTripId1, trip1, scopedTripId2, trip2);

    var patternForTrip = Map.of(trip1, pattern1, trip2, pattern2);

    // an untouched pattern has no vehicles
    assertThat(vehicles(repository, pattern1)).isEmpty();

    var matcher = matcher(tripForId::get, patternForTrip::get, repository, (tripPattern, ignored) ->
      tripPattern.getScheduledTimetable()
    );

    var pos1 = vehiclePosition(tripId1);

    var pos2 = vehiclePosition(tripId2);

    var positions = List.of(pos1, pos2);

    // Execute the same match-to-pattern step as the runner
    matcher.applyRealtimeVehicleUpdates(positions);

    // ensure that gtfs-rt was matched to an OTP pattern correctly
    assertThat(vehicles(repository, pattern1)).hasSize(1);
    assertThat(vehicles(repository, pattern2)).hasSize(1);

    matcher.applyRealtimeVehicleUpdates(List.of(pos1));
    assertThat(vehicles(repository, pattern1)).hasSize(1);
    // because there are no more updates for pattern2 we remove all positions
    assertThat(vehicles(repository, pattern2)).isEmpty();
  }

  static Stream<Arguments> inferenceTestCases() {
    return Stream.of(
      Arguments.of("2022-04-05T15:26:04+02:00", null, "2022-04-05"),
      Arguments.of("2022-04-06T00:26:04+02:00", null, "2022-04-05"),
      Arguments.of("2022-04-06T10:26:04+02:00", null, "2022-04-06"),
      Arguments.of("2022-04-05T15:26:04+02:00", Set.of("2022-04-05"), "2022-04-05"),
      Arguments.of("2022-04-06T00:26:04+02:00", Set.of(), null),
      Arguments.of("2022-04-06T00:26:04+02:00", Set.of("2022-04-05"), "2022-04-05"),
      Arguments.of("2022-04-06T00:26:04+02:00", Set.of("2022-04-05", "2022-04-06"), null),
      Arguments.of("2022-04-06T00:26:04+02:00", Set.of("2022-04-06"), "2022-04-06")
    );
  }

  @ParameterizedTest(name = "{0} + serviceDates={1} should resolve to {2}")
  @MethodSource("inferenceTestCases")
  void inferServiceDayOfTripAt6(String time, Set<String> serviceDateStrings, String expectedDate) {
    var trip = TransitRepositoryForTest.trip(tripId).build();
    var hasTripTimes = serviceDateStrings == null;

    ScheduledTripTimes tripTimes = null;
    Set<LocalDate> serviceDates = null;
    if (hasTripTimes) {
      var sixOclock = (int) Duration.ofHours(18).toSeconds();
      var fivePast6 = sixOclock + 300;
      var stopTimes = List.of(
        testModel.stopTime(trip, 0, sixOclock),
        testModel.stopTime(trip, 1, fivePast6)
      );
      tripTimes = TripTimesFactory.tripTimes(trip, stopTimes, new Deduplicator());
    } else {
      serviceDates = serviceDateStrings.stream().map(LocalDate::parse).collect(Collectors.toSet());
    }
    var instant = OffsetDateTime.parse(time).toInstant();

    var inferredDate = RealtimeVehiclePatternMatcher.inferServiceDate(
      tripTimes,
      serviceDates,
      zoneId,
      instant
    );

    assertEquals(expectedDate == null ? null : LocalDate.parse(expectedDate), inferredDate);
  }

  @Test
  void inferServiceDateCloseToMidnight() {
    var trip = TransitRepositoryForTest.trip(tripId).build();

    var fiveToMidnight = LocalTime.parse("23:55").toSecondOfDay();
    var fivePastMidnight = fiveToMidnight + 10 * 60;
    var stopTimes = List.of(
      testModel.stopTime(trip, 0, fiveToMidnight),
      testModel.stopTime(trip, 1, fivePastMidnight)
    );

    var tripTimes = TripTimesFactory.tripTimes(trip, stopTimes, new Deduplicator());

    var time = OffsetDateTime.parse("2022-04-05T00:04:00+02:00").toInstant();

    // because the trip "crosses" midnight and we are already on the next day, we infer the service date to be
    // yesterday
    var inferredDate = RealtimeVehiclePatternMatcher.inferServiceDate(tripTimes, zoneId, time);

    assertEquals(LocalDate.parse("2022-04-04"), inferredDate);
  }

  private RealtimeVehiclePatternMatcher matcher(
    Function<FeedScopedId, Trip> tripForId,
    Function<Trip, TripPattern> patternForTrip,
    RealtimeVehicleRepository repository,
    BiFunction<TripPattern, LocalDate, Timetable> getTimetable
  ) {
    return new RealtimeVehiclePatternMatcher(
      TransitRepositoryForTest.FEED_ID,
      tripForId,
      getTimetable,
      (trip, ignored) -> patternForTrip.apply(trip),
      ignored -> Set.of(),
      repository,
      zoneId,
      null,
      FEATURES
    );
  }

  private static TripPattern tripPattern(Trip trip, List<StopTime> stopTimes) {
    var stopPattern = new StopPattern(stopTimes);
    return TripPattern.of(trip.getId())
      .withStopPattern(stopPattern)
      .withRoute(ROUTE)
      .withScheduledTimeTableBuilder(builder ->
        stopTimes.isEmpty()
          ? builder
          : builder.addTripTimes(TripTimesFactory.tripTimes(trip, stopTimes, new Deduplicator()))
      )
      .build();
  }

  private static VehiclePosition vehiclePosition(String tripId1, String startDate) {
    TripDescriptor.Builder tripBuilder = TripDescriptor.newBuilder().setTripId(tripId1);
    if (startDate != null) {
      tripBuilder.setStartDate(startDate);
    }
    return VehiclePosition.newBuilder()
      .setTrip(tripBuilder.build())
      .setStopId("stop-1")
      .setPosition(
        GtfsRealtime.Position.newBuilder().setLatitude(1).setLongitude(1).setBearing(30).build()
      )
      .build();
  }

  private static VehiclePosition vehiclePosition(String tripId1) {
    return vehiclePosition(tripId1, "20220314");
  }

  /** Look up the vehicles for the pattern in a fresh snapshot of the repository state. */
  private static List<RealtimeVehicle> vehicles(
    RealtimeVehicleRepository repository,
    TripPattern pattern
  ) {
    return new RealtimeVehicleRepositoryLifecycle().freeze(repository).getRealtimeVehicles(pattern);
  }
}
