package org.opentripplanner.street.search.direct;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.opentripplanner.street.model.StreetModelFactory.intersectionVertex;
import static org.opentripplanner.street.model.StreetModelFactory.streetEdge;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.locationtech.jts.geom.Coordinate;
import org.opentripplanner.service.vehiclerental.GeofencingZoneService;
import org.opentripplanner.service.vehiclerental.model.GeofencingZone;
import org.opentripplanner.street.api.path.StreetLeg;
import org.opentripplanner.street.api.path.StreetPath;
import org.opentripplanner.street.api.request.StreetSearchRequest;
import org.opentripplanner.street.api.search.DirectStreetSearchRequest;
import org.opentripplanner.street.api.search.StreetVia;
import org.opentripplanner.street.model.StreetMode;
import org.opentripplanner.street.model.StreetTraversalPermission;
import org.opentripplanner.street.model.vertex.IntersectionVertex;
import org.opentripplanner.street.model.vertex.Vertex;
import org.opentripplanner.street.search.TraverseMode;
import org.opentripplanner.street.service.StreetLimitationParametersService;
import org.opentripplanner.street.service.streetdetails.NoopStreetDetailsService;

class DefaultDirectStreetSearchTest {

  private static final Instant TIME = Instant.parse("2026-05-12T20:30:00Z");
  private static final Duration MAX_DURATION = Duration.ofMinutes(45);
  private static final Duration SECOND_VIA_WAIT = Duration.ofMinutes(30);
  private static final Duration TEN_MINUTES = Duration.ofMinutes(10);

  private static final IntersectionVertex FROM = intersectionVertex("from", 59.9000, 10.7000);
  private static final IntersectionVertex VIA_1 = intersectionVertex("via1", 59.9005, 10.7005);
  private static final IntersectionVertex VIA_2 = intersectionVertex("via2", 59.9008, 10.7008);
  private static final IntersectionVertex TO = intersectionVertex("to", 59.9010, 10.7010);

  // The parts are long enough (> 500 m) for driving to be clearly faster than walking
  private static final IntersectionVertex CAR_FROM = intersectionVertex("carFrom", 59.9, 10.7);
  private static final IntersectionVertex CAR_VIA = intersectionVertex("carVia", 59.905, 10.7);
  private static final IntersectionVertex CAR_TO = intersectionVertex("carTo", 59.905, 10.72);

  private static final IntersectionVertex DETOUR_FROM = intersectionVertex(
    "detourFrom",
    59.92,
    10.7
  );
  private static final IntersectionVertex DETOUR_VIA_1 = intersectionVertex(
    "detourVia1",
    59.9201,
    10.7
  );
  private static final IntersectionVertex DETOUR_VIA_2 = intersectionVertex(
    "detourVia2",
    59.9202,
    10.7
  );
  private static final IntersectionVertex DETOUR_TO = intersectionVertex("detourTo", 59.9203, 10.7);

  private static final IntersectionVertex FAR_FROM = intersectionVertex("farFrom", 59.93, 10.7);
  private static final IntersectionVertex FAR_VIA = intersectionVertex("farVia", 59.9301, 10.7);
  private static final IntersectionVertex FAR_TO = intersectionVertex("farTo", 59.948, 10.7);

  static {
    streetEdge(FAR_FROM, FAR_VIA, 10, StreetTraversalPermission.ALL);
    streetEdge(FAR_VIA, FAR_TO, 10, StreetTraversalPermission.ALL);
    streetEdge(DETOUR_FROM, DETOUR_VIA_1, 300, StreetTraversalPermission.ALL);
    streetEdge(DETOUR_VIA_1, DETOUR_VIA_2, 300, StreetTraversalPermission.ALL);
    streetEdge(DETOUR_VIA_2, DETOUR_TO, 300, StreetTraversalPermission.ALL);
    connect(FROM, VIA_1);
    connect(VIA_1, VIA_2);
    connect(VIA_2, TO);
    connect(CAR_FROM, CAR_VIA);
    connect(CAR_VIA, CAR_TO);
  }

  private final DefaultDirectStreetSearch subject = new DefaultDirectStreetSearch(
    StreetLimitationParametersService.DEFAULT,
    GeofencingZoneService.EMPTY,
    () -> {}
  );

  @Test
  void withoutViasTheSearchGoesStraightToTheDestination() {
    var path = subject.findPath(request(StreetMode.WALK, false, FROM, List.of(), TO)).orElseThrow();

    assertEquals(FROM, path.fromVertex());
    assertEquals(TO, path.toVertex());
    assertEquals(TIME, path.startTime());
  }

  /// Each part continues from the via location after its minimum wait time. A departure search
  /// starts at the requested time, an arriveBy search ends at it.
  @ParameterizedTest
  @ValueSource(booleans = { false, true })
  void partsFollowEachOtherWithTheMinimumWaitTime(boolean arriveBy) {
    var vias = List.of(via(VIA_1, Duration.ZERO), via(VIA_2, SECOND_VIA_WAIT));

    var path = subject.findPath(request(StreetMode.WALK, arriveBy, FROM, vias, TO)).orElseThrow();

    var legs = legs(path);
    assertThat(legs).hasSize(3);
    assertThat(legs.stream().map(l -> l.from().vertex()))
      .containsExactly(FROM, VIA_1, VIA_2)
      .inOrder();
    assertThat(legs.stream().map(l -> l.to().vertex()))
      .containsExactly(VIA_1, VIA_2, TO)
      .inOrder();
    assertEquals(legs.get(0).endTime(), legs.get(1).startTime());
    assertEquals(legs.get(1).endTime().plus(SECOND_VIA_WAIT), legs.get(2).startTime());
    assertEquals(TIME, arriveBy ? legs.getLast().endTime() : legs.getFirst().startTime());
  }

  /// A vehicle driven by someone else is only used to the first via location, the rest is walked.
  @ParameterizedTest
  @CsvSource({
    "CAR_PICKUP, false",
    "CAR_PICKUP, true",
    "CAR_HAILING, false",
    "CAR_HAILING, true",
    "TAXI, false",
    "TAXI, true",
  })
  void pickupModeIsOnlyUsedToTheFirstVia(StreetMode mode, boolean arriveBy) {
    var vias = List.of(via(CAR_VIA, Duration.ZERO));

    var path = subject.findPath(request(mode, arriveBy, CAR_FROM, vias, CAR_TO)).orElseThrow();

    var legs = legs(path);
    var carLegDestinations = legs
      .stream()
      .filter(l -> l.computeMode() == TraverseMode.CAR)
      .map(l -> l.to().vertex());
    assertThat(carLegDestinations).containsExactly(CAR_VIA);
    var lastLeg = legs.getLast();
    assertEquals(TraverseMode.WALK, lastLeg.computeMode());
    assertEquals(CAR_VIA, lastLeg.from().vertex());
    assertEquals(CAR_TO, lastLeg.to().vertex());
  }

  @ParameterizedTest
  @CsvSource({
    "WALK, WALK",
    "BIKE, BIKE",
    "CAR, CAR",
    "BIKE_TO_PARK, WALK",
    "CAR_TO_PARK, WALK",
    "BIKE_RENTAL, WALK",
    "SCOOTER_RENTAL, WALK",
    "CAR_RENTAL, WALK",
    "CAR_PICKUP, WALK",
    "CAR_HAILING, WALK",
    "TAXI, WALK",
  })
  void modeAfterFirstVia(StreetMode mode, StreetMode expected) {
    assertEquals(expected, DefaultDirectStreetSearch.modeAfterFirstVia(mode));
  }

  @Test
  void pathWithinTheMaxDuration() {
    assertThat(subject.findPath(detourRequest(Duration.ofMinutes(15)))).isPresent();
  }

  /// The time spent traveling is limited for the whole way, not for each part. Each part takes
  /// about 4 minutes, so each of them would be within the limit on its own.
  @Test
  void maxDurationLimitsAllPartsTogether() {
    assertThat(subject.findPath(detourRequest(Duration.ofMinutes(7)))).isEmpty();
  }

  /// The vertices are far apart, but connected by short edges, so only the straight-line distance
  /// check can reject the search.
  @Test
  void straightLineDistanceGoesThroughTheVias() {
    var from = intersectionVertex("lineFrom", 59.9, 10.7);
    var via = intersectionVertex("lineVia", 59.95, 10.7);
    var to = intersectionVertex("lineTo", 59.9, 10.7001);
    streetEdge(from, via, 10, StreetTraversalPermission.ALL);
    streetEdge(via, to, 10, StreetTraversalPermission.ALL);

    assertThat(subject.findPath(request(StreetMode.WALK, false, from, List.of(), to))).isPresent();
    assertThat(
      subject.findPath(request(StreetMode.WALK, false, from, List.of(via(via, Duration.ZERO)), to))
    ).isEmpty();
  }

  /// Locations which can't be linked are reported to the user before the search.
  @Test
  void locationsMustBeLinked() {
    assertThrows(IllegalArgumentException.class, () -> new StreetVia(Set.of(), Duration.ZERO));
    assertThrows(IllegalArgumentException.class, () ->
      DirectStreetSearchRequest.of()
        .withRequest(streetRequest(StreetMode.WALK, false))
        .withFrom(Set.of())
        .withTo(Set.of(TO))
        .withMaxDuration(MAX_DURATION)
        .build()
    );
  }

  @ParameterizedTest
  @CsvSource({ "WALK, 1.5", "BIKE, 5", "BIKE_RENTAL, 5", "SCOOTER_RENTAL, 7" })
  void maxSpeedIsTheSpeedOfTheMode(StreetMode mode, double expectedSpeed) {
    assertEquals(expectedSpeed, subject.maxSpeed(speedRequest(mode), mode));
  }

  @Test
  void maxSpeedForDrivingIsTheMaxCarSpeed() {
    var maxCarSpeed = StreetLimitationParametersService.DEFAULT.maxCarSpeed();

    assertEquals(
      maxCarSpeed,
      subject.maxSpeed(speedRequest(StreetMode.CAR_TO_PARK), StreetMode.CAR_TO_PARK),
      1e-6
    );
  }

  /// The car is kept for the whole way, so the straight-line check uses the car speed for all
  /// the parts.
  @Test
  void straightLineCheckUsesTheCarSpeedWhenTheCarIsKept() {
    assertThat(subject.findPath(farApartRequest(StreetMode.CAR))).isPresent();
  }

  /// The parts after the first via location are walked with a pickup mode, so the straight-line
  /// check uses the walk speed for them.
  @Test
  void straightLineCheckUsesTheWalkSpeedAfterThePickup() {
    assertThat(subject.findPath(farApartRequest(StreetMode.CAR_PICKUP))).isEmpty();
  }

  /// The search may start at any vertex of the origin, so the straight-line check uses the one
  /// closest to the destination. The vertex far away is first, so the check would reject the search
  /// if it only used the first vertex.
  @Test
  void straightLineCheckUsesTheClosestVertices() {
    var far = intersectionVertex("closestFar", 59.95, 10.7);
    var near = intersectionVertex("closestNear", 59.9, 10.7);
    var to = intersectionVertex("closestTo", 59.9001, 10.7);
    streetEdge(near, to);
    var from = new LinkedHashSet<Vertex>(List.of(far, near));
    var request = DirectStreetSearchRequest.of()
      .withRequest(streetRequest(StreetMode.WALK, false))
      .withFrom(from)
      .withTo(Set.of(to))
      .withMaxDuration(TEN_MINUTES)
      .build();

    assertThat(subject.findPath(request)).isPresent();
  }

  @Test
  void closenessEnvelopeCoversAllTheVertices() {
    var first = intersectionVertex("envelopeFirst", 59.9, 10.7);
    var second = intersectionVertex("envelopeSecond", 59.95, 10.8);

    var envelope = DefaultDirectStreetSearch.closenessEnvelope(Set.of(first, second));

    assertThat(envelope.contains(first.getCoordinate())).isTrue();
    assertThat(envelope.contains(second.getCoordinate())).isTrue();
  }

  /// All the parts together are limited by the timeout of the request, not each part on its own.
  @Test
  void timeoutLimitsAllPartsTogether() {
    var vias = List.of(via(VIA_1, Duration.ZERO));
    var request = DirectStreetSearchRequest.of()
      .withRequest(
        StreetSearchRequest.copyOf(streetRequest(StreetMode.WALK, false))
          .withTimeout(Duration.ZERO)
          .build()
      )
      .withFrom(Set.of(FROM))
      .withVias(vias)
      .withTo(Set.of(TO))
      .withMaxDuration(MAX_DURATION)
      .build();

    assertThat(subject.findPath(request)).isEmpty();
    assertThat(subject.findPath(request(StreetMode.WALK, false, FROM, vias, TO))).isPresent();
  }

  /// A vehicle of the traveler's own is used for the whole way.
  @ParameterizedTest
  @ValueSource(booleans = { false, true })
  void carIsUsedPastTheVia(boolean arriveBy) {
    var vias = List.of(via(CAR_VIA, Duration.ZERO));

    var path = subject.findPath(request(StreetMode.CAR, arriveBy, CAR_FROM, vias, CAR_TO));

    var modes = legs(path.orElseThrow()).stream().map(StreetLeg::computeMode);
    assertThat(modes).containsExactly(TraverseMode.CAR, TraverseMode.CAR);
  }

  /// The rental vehicle is dropped off before the first via location, so an arriveBy search needs
  /// the geofencing zones there, not at the destination.
  @Test
  void arriveByRentalSearchUsesTheZonesAtTheFirstVia() {
    var zoneService = new RecordingGeofencingZoneService();
    var search = new DefaultDirectStreetSearch(
      StreetLimitationParametersService.DEFAULT,
      zoneService,
      () -> {}
    );
    var vias = List.of(via(VIA_1, Duration.ZERO), via(VIA_2, Duration.ZERO));

    search.findPath(request(StreetMode.BIKE_RENTAL, true, FROM, vias, TO));

    assertThat(zoneService.queried).containsExactly(VIA_1.getCoordinate());
  }

  private static StreetSearchRequest speedRequest(StreetMode mode) {
    return StreetSearchRequest.of()
      .withMode(mode)
      .withWalk(w -> w.withSpeed(1.5))
      .withBike(b -> b.withSpeed(5))
      .withScooter(s -> s.withSpeed(7))
      .build();
  }

  private static DirectStreetSearchRequest request(
    StreetMode mode,
    boolean arriveBy,
    Vertex from,
    List<StreetVia> vias,
    Vertex to
  ) {
    return DirectStreetSearchRequest.of()
      .withRequest(streetRequest(mode, arriveBy))
      .withFrom(Set.of(from))
      .withVias(vias)
      .withTo(Set.of(to))
      .withMaxDuration(MAX_DURATION)
      .build();
  }

  /// A request through vertices which are far apart, but connected by short edges, so only the
  /// straight-line check can reject the search. The via location is close to the origin.
  private static DirectStreetSearchRequest farApartRequest(StreetMode mode) {
    return DirectStreetSearchRequest.of()
      .withRequest(streetRequest(mode, false))
      .withFrom(Set.of(FAR_FROM))
      .withVias(List.of(via(FAR_VIA, Duration.ZERO)))
      .withTo(Set.of(FAR_TO))
      .withMaxDuration(TEN_MINUTES)
      .build();
  }

  /// A request through vertices which are close to each other, but connected by long edges, so the
  /// straight-line distance check doesn't reject the search.
  private static DirectStreetSearchRequest detourRequest(Duration maxDuration) {
    return DirectStreetSearchRequest.of()
      .withRequest(streetRequest(StreetMode.WALK, false))
      .withFrom(Set.of(DETOUR_FROM))
      .withVias(List.of(via(DETOUR_VIA_1, Duration.ZERO), via(DETOUR_VIA_2, SECOND_VIA_WAIT)))
      .withTo(Set.of(DETOUR_TO))
      .withMaxDuration(maxDuration)
      .build();
  }

  private static StreetSearchRequest streetRequest(StreetMode mode, boolean arriveBy) {
    return StreetSearchRequest.of()
      .withStartTime(TIME)
      .withArriveBy(arriveBy)
      .withMode(mode)
      .build();
  }

  private static StreetVia via(Vertex vertex, Duration minimumWaitTime) {
    return new StreetVia(Set.of(vertex), minimumWaitTime);
  }

  private static List<StreetLeg> legs(StreetPath path) {
    return path.computeLegs(0, new NoopStreetDetailsService());
  }

  /// No zones anywhere, but the coordinates queried for zones are recorded.
  private static class RecordingGeofencingZoneService implements GeofencingZoneService {

    private final List<Coordinate> queried = new ArrayList<>();

    @Override
    public Set<GeofencingZone> findZonesContaining(Coordinate coord) {
      queried.add(coord);
      return Set.of();
    }

    @Override
    public Set<GeofencingZone> findZonesContaining(Coordinate coord, String network) {
      return findZonesContaining(coord);
    }

    @Override
    public boolean hasIndexedZones() {
      return true;
    }

    @Override
    public Set<GeofencingZone> listZones() {
      return Set.of();
    }
  }

  private static void connect(IntersectionVertex a, IntersectionVertex b) {
    streetEdge(a, b);
    streetEdge(b, a);
  }
}
