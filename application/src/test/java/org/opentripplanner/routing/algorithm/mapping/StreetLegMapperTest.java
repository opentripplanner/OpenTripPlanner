package org.opentripplanner.routing.algorithm.mapping;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.params.provider.Arguments.argumentSet;
import static org.opentripplanner.core.model.id.FeedScopedIdForTestFactory.id;

import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.opentripplanner._support.time.ZoneIds;
import org.opentripplanner.core.model.accessibility.Accessibility;
import org.opentripplanner.core.model.i18n.I18NString;
import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.ext.flex.FlexParameters;
import org.opentripplanner.ext.flex.FlexibleTransitLeg;
import org.opentripplanner.ext.flex.edgetype.FlexTripEdge;
import org.opentripplanner.ext.flex.flexpathcalculator.FlexPath;
import org.opentripplanner.model.plan.VertexType;
import org.opentripplanner.model.plan.leg.StreetLeg;
import org.opentripplanner.model.plan.leg.ViaLocationType;
import org.opentripplanner.model.plan.walkstep.WalkStep;
import org.opentripplanner.routing.api.request.RouteRequest;
import org.opentripplanner.routing.api.request.via.PassThroughViaLocation;
import org.opentripplanner.routing.api.request.via.ViaLocation;
import org.opentripplanner.routing.api.request.via.VisitViaLocation;
import org.opentripplanner.service.vehiclerental.model.TestVehicleRentalStationBuilder;
import org.opentripplanner.service.vehiclerental.street.VehicleRentalPlaceVertex;
import org.opentripplanner.street.api.path.ExternalEdgeLeg;
import org.opentripplanner.street.api.path.StreetLegPlace;
import org.opentripplanner.street.api.path.StreetPath;
import org.opentripplanner.street.api.path.TestStreetLegBuilder;
import org.opentripplanner.street.api.path.TestStreetPath;
import org.opentripplanner.street.api.path.step.RelativeDirection;
import org.opentripplanner.street.api.path.step.StepEntrance;
import org.opentripplanner.street.api.path.step.StreetStep;
import org.opentripplanner.street.api.path.step.StreetStepBuilder;
import org.opentripplanner.street.api.path.step.VerticalDirection;
import org.opentripplanner.street.api.path.step.VerticalTransportation;
import org.opentripplanner.street.geometry.GeometryUtils;
import org.opentripplanner.street.geometry.WgsCoordinate;
import org.opentripplanner.street.model.StreetModelForTest;
import org.opentripplanner.street.model.vertex.StationEntranceVertex;
import org.opentripplanner.street.model.vertex.TemporaryStreetLocation;
import org.opentripplanner.street.model.vertex.TransitStopVertex;
import org.opentripplanner.street.search.TraverseMode;
import org.opentripplanner.street.service.streetdetails.internal.DefaultStreetDetailsRepository;
import org.opentripplanner.street.service.streetdetails.internal.DefaultStreetDetailsService;
import org.opentripplanner.transit.model._data.TransitRepositoryForTest;
import org.opentripplanner.transit.model.site.Entrance;
import org.opentripplanner.transit.model.site.RegularStop;
import org.opentripplanner.transit.model.site.StopLocation;
import org.opentripplanner.transit.service.NoopSiteResolver;

class StreetLegMapperTest {

  /** The start time of some legs and the target time of the time-shifting tests. */
  private static final ZonedDateTime PATH_START = OffsetDateTime.parse(
    "2026-11-23T12:00:00+02:00"
  ).atZoneSameInstant(ZoneIds.BERLIN);

  private static final TransitRepositoryForTest TEST_MODEL = TransitRepositoryForTest.of();
  private static final RegularStop STOP_A = TEST_MODEL.stop("A", 1, 1).build();
  private static final RegularStop STOP_B = TEST_MODEL.stop("B", 2, 2).build();
  private static final WgsCoordinate ENTRANCE_COORDINATE = new WgsCoordinate(3, 3);
  private static final Entrance ENTRANCE = Entrance.of(id("entrance"))
    .withCoordinate(ENTRANCE_COORDINATE)
    .build();

  private final StreetLegMapper mapper = new StreetLegMapper(
    new TestSiteResolver(),
    ZoneIds.BERLIN,
    new DefaultStreetDetailsService(new DefaultStreetDetailsRepository()),
    0
  );

  @Test
  void pathWithoutLegs() {
    assertThat(mapper.map(TestStreetPath.of(), RouteRequest.defaultValue())).isEmpty();
  }

  @Test
  void itineraryForPathWithoutLegs() {
    assertThat(
      mapper.mapToItinerary(TestStreetPath.of(), RouteRequest.defaultValue(), null)
    ).isEmpty();
  }

  @Test
  void itineraryIsNotSearchWindowAware() {
    var path = TestStreetPath.of(TestStreetLegBuilder.of().build());
    var itinerary = mapper.mapToItinerary(path, RouteRequest.defaultValue(), null).orElseThrow();
    assertFalse(itinerary.isSearchWindowAware());
  }

  @Test
  void walk() {
    var pathLeg = TestStreetLegBuilder.of()
      .withStartTime(PATH_START.toInstant())
      .withDuration(Duration.ofMinutes(10))
      .withDistanceMeters(800)
      .withGeneralizedCost(1200)
      .withSteps(step(RelativeDirection.DEPART).build(), step(RelativeDirection.LEFT).build())
      .build();

    var legs = mapper.map(TestStreetPath.of(pathLeg), RouteRequest.defaultValue());

    assertThat(legs).hasSize(1);
    var leg = assertInstanceOf(StreetLeg.class, legs.getFirst());
    assertEquals(TraverseMode.WALK, leg.getMode());
    assertEquals(PATH_START, leg.startTime());
    assertEquals(PATH_START.plusMinutes(10), leg.endTime());
    assertEquals(800, leg.distanceMeters(), 0.01);
    assertEquals(1200, leg.generalizedCost());
    assertEquals(pathLeg.geometry(), leg.legGeometry());
    assertEquals(VertexType.NORMAL, leg.from().vertexType);
    assertEquals(VertexType.NORMAL, leg.to().vertexType);
    assertFalse(leg.rentedVehicle());
    assertNull(leg.vehicleRentalNetwork());
    assertThat(leg.listWalkSteps().stream().map(WalkStep::getRelativeDirection).toList())
      .containsExactly(RelativeDirection.DEPART, RelativeDirection.LEFT)
      .inOrder();
  }

  @Test
  void legsAreInConfiguredTimeZone() {
    var path = TestStreetPath.of(TestStreetLegBuilder.of().build());
    var tokyo = ZoneId.of("Asia/Tokyo");
    var tokyoMapper = new StreetLegMapper(
      new TestSiteResolver(),
      tokyo,
      new DefaultStreetDetailsService(new DefaultStreetDetailsRepository()),
      0
    );

    var leg = tokyoMapper.map(path, RouteRequest.defaultValue()).getFirst();

    assertEquals(tokyo, leg.startTime().getZone());
    assertEquals(TestStreetLegBuilder.DEFAULT_START_TIME, leg.startTime().toInstant());
  }

  @Test
  void vehicleRental() {
    var walk = TestStreetLegBuilder.of().build();
    var scooter = TestStreetLegBuilder.of()
      .withMode(TraverseMode.SCOOTER)
      .withStartTime(walk.endTime())
      .withRentedVehicle("network")
      .build();

    var legs = mapper.map(TestStreetPath.of(walk, scooter), RouteRequest.defaultValue());

    assertThat(
      legs
        .stream()
        .map(l -> ((StreetLeg) l).getMode())
        .toList()
    )
      .containsExactly(TraverseMode.WALK, TraverseMode.SCOOTER)
      .inOrder();
    var walkLeg = (StreetLeg) legs.get(0);
    assertFalse(walkLeg.rentedVehicle());
    assertNull(walkLeg.vehicleRentalNetwork());

    var scooterLeg = (StreetLeg) legs.get(1);
    assertTrue(scooterLeg.rentedVehicle());
    assertEquals("network", scooterLeg.vehicleRentalNetwork());
    assertEquals(walkLeg.endTime(), scooterLeg.startTime());
  }

  @Test
  void timeShift() {
    var first = TestStreetLegBuilder.of().build();
    var second = TestStreetLegBuilder.of()
      .withStartTime(first.endTime().plusSeconds(60))
      .withDuration(Duration.ofMinutes(5))
      .build();
    var path = TestStreetPath.of(first, second);
    var delay = Duration.between(first.startTime(), PATH_START.toInstant());

    var shifted = mapper.map(path, RouteRequest.defaultValue(), PATH_START);

    assertThat(shifted).hasSize(2);
    assertEquals(PATH_START, shifted.get(0).startTime());
    assertEquals(first.endTime().plus(delay), shifted.get(0).endTime().toInstant());
    assertEquals(second.startTime().plus(delay), shifted.get(1).startTime().toInstant());
    assertEquals(second.endTime().plus(delay), shifted.get(1).endTime().toInstant());
  }

  static Stream<Arguments> stopViaCases() {
    return Stream.of(
      argumentSet("no via", List.of(), null),
      argumentSet(
        "visit",
        List.of(new VisitViaLocation(null, null, List.of(STOP_A.getId()), null)),
        ViaLocationType.VISIT
      ),
      argumentSet(
        "pass-through",
        List.of(new PassThroughViaLocation(null, List.of(STOP_A.getId()))),
        ViaLocationType.PASS_THROUGH
      ),
      argumentSet(
        "via at other stop",
        List.of(new VisitViaLocation(null, null, List.of(STOP_B.getId()), null)),
        null
      )
    );
  }

  @ParameterizedTest
  @MethodSource("stopViaCases")
  void stop(List<ViaLocation> viaLocations, ViaLocationType expected) {
    var stopVertex = TransitStopVertex.of()
      .withId(STOP_A.getId())
      .withPoint(STOP_A.getGeometry())
      .build();
    var path = TestStreetPath.of(TestStreetLegBuilder.of().withTo(stopVertex).build());

    var leg = mapper.map(path, viaLocations, null).getFirst();

    assertEquals(VertexType.TRANSIT, leg.to().vertexType);
    assertSame(STOP_A, leg.to().stop);
    assertEquals(expected, leg.to().viaLocationType);
  }

  static Stream<Arguments> temporaryLocationViaCases() {
    return Stream.of(
      argumentSet("no via", List.of(), null),
      argumentSet(
        "via at location",
        List.of(new VisitViaLocation(null, null, List.of(), new WgsCoordinate(5, 5))),
        ViaLocationType.VISIT
      ),
      argumentSet(
        "via elsewhere",
        List.of(new VisitViaLocation(null, null, List.of(), new WgsCoordinate(6, 6))),
        null
      )
    );
  }

  @ParameterizedTest
  @MethodSource("temporaryLocationViaCases")
  void temporaryLocation(List<ViaLocation> viaLocations, ViaLocationType expected) {
    var location = new TemporaryStreetLocation(
      new WgsCoordinate(5, 5).asJtsCoordinate(),
      I18NString.of("destination")
    );
    var path = TestStreetPath.of(TestStreetLegBuilder.of().withTo(location).build());

    var leg = mapper.map(path, viaLocations, null).getFirst();

    assertEquals(VertexType.NORMAL, leg.to().vertexType);
    assertEquals(I18NString.of("destination"), leg.to().name);
    assertEquals(new WgsCoordinate(5, 5), leg.to().coordinate);
    assertEquals(expected, leg.to().viaLocationType);
  }

  @Test
  void vehicleRentalStation() {
    var station = TestVehicleRentalStationBuilder.of().build();
    var path = TestStreetPath.of(
      TestStreetLegBuilder.of().withTo(new VehicleRentalPlaceVertex(station)).build()
    );

    var leg = mapper.map(path, RouteRequest.defaultValue()).getFirst();

    assertEquals(VertexType.VEHICLERENTAL, leg.to().vertexType);
    assertSame(station, leg.to().vehicleRentalPlace);
  }

  @Test
  void stationEntrance() {
    var vertex = new StationEntranceVertex(3, 3, 12345, "A", Accessibility.POSSIBLE);
    var path = pathWithStep(
      step(RelativeDirection.ENTER_OR_EXIT_STATION).withEntrance(
        new StepEntrance.StationEntrance(vertex)
      )
    );

    var steps = mapper.map(path, RouteRequest.defaultValue()).getFirst().listWalkSteps();

    var entrance = steps.getFirst().entrance().orElseThrow();
    assertEquals("12345", entrance.getId().getId());
    assertEquals("A", entrance.getCode());
    assertEquals(new WgsCoordinate(3, 3), entrance.getCoordinate());
    assertEquals(Accessibility.POSSIBLE, entrance.getWheelchairAccessibility());
  }

  @Test
  void transitEntrance() {
    var path = pathWithStep(
      step(RelativeDirection.ENTER_STATION).withEntrance(
        new StepEntrance.TransitEntrance(ENTRANCE.getId())
      )
    );

    var steps = mapper.map(path, RouteRequest.defaultValue()).getFirst().listWalkSteps();

    assertSame(ENTRANCE, steps.getFirst().entrance().orElseThrow());
  }

  @Test
  void verticalTransportation() {
    var escalator = new VerticalTransportation.Escalator(null, null, VerticalDirection.UP);
    var path = TestStreetPath.of(
      TestStreetLegBuilder.of()
        .withSteps(
          step(RelativeDirection.DEPART).build(),
          step(RelativeDirection.CONTINUE).withVerticalTransportation(escalator).build(),
          step(RelativeDirection.CONTINUE).build()
        )
        .build()
    );

    var steps = mapper.map(path, RouteRequest.defaultValue()).getFirst().listWalkSteps();

    assertThat(
      steps
        .stream()
        .map(s -> s.verticalTransportationUse().isPresent())
        .toList()
    )
      .containsExactly(false, true, false)
      .inOrder();
  }

  @Test
  void flex() {
    var edge = new FlexTripEdge(
      StreetModelForTest.intersectionVertex(1, 1),
      StreetModelForTest.intersectionVertex(2, 2),
      STOP_A.getId(),
      STOP_B.getId(),
      null,
      1,
      2,
      LocalDate.of(2023, 4, 18),
      new FlexPath(1000, 600, () -> GeometryUtils.makeLineString(1, 1, 2, 2)),
      FlexParameters.defaultValues()
    );
    var pathLeg = new ExternalEdgeLeg(
      edge,
      TraverseMode.FLEX,
      TestStreetLegBuilder.DEFAULT_START_TIME,
      TestStreetLegBuilder.DEFAULT_START_TIME.plusSeconds(600),
      new StreetLegPlace(edge.getFromVertex(), I18NString.of("from"), false),
      new StreetLegPlace(edge.getToVertex(), I18NString.of("to"), false),
      1000,
      700,
      edge::getGeometry,
      false,
      null
    );
    var delay = Duration.ofMinutes(5);

    var legs = mapper.map(
      TestStreetPath.of(pathLeg),
      RouteRequest.defaultValue(),
      PATH_START.plus(delay)
    );

    assertThat(legs).hasSize(1);
    var leg = assertInstanceOf(FlexibleTransitLeg.class, legs.getFirst());
    assertEquals(edge.getGeometry(), leg.legGeometry());
    assertSame(STOP_A, leg.from().stop);
    assertSame(STOP_B, leg.to().stop);
    assertEquals(PATH_START.plus(delay), leg.startTime());
    assertEquals(PATH_START.plus(delay).plusSeconds(600), leg.endTime());
    assertEquals(700, leg.generalizedCost());
  }

  private static StreetStepBuilder step(RelativeDirection direction) {
    return StreetStep.builder()
      .withRelativeDirection(direction)
      .withStartLocation(new WgsCoordinate(1, 1));
  }

  private static StreetPath pathWithStep(StreetStepBuilder step) {
    return TestStreetPath.of(TestStreetLegBuilder.of().withSteps(step.build()).build());
  }

  private static class TestSiteResolver extends NoopSiteResolver {

    @Override
    public RegularStop getStop(FeedScopedId id) {
      return (RegularStop) getStopLocation(id);
    }

    @Override
    public StopLocation getStopLocation(FeedScopedId id) {
      return Stream.of(STOP_A, STOP_B)
        .filter(s -> s.getId().equals(id))
        .findFirst()
        .orElseThrow();
    }

    @Override
    public Entrance getEntrance(FeedScopedId id) {
      return ENTRANCE.getId().equals(id) ? ENTRANCE : null;
    }
  }
}
