package org.opentripplanner.ext.ojp.mapping;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.opentripplanner.core.model.id.FeedScopedIdForTestFactory.id;
import static org.opentripplanner.ext.ojp.mapping.TripResponseMapper.OptionalFeature.INTERMEDIATE_STOPS;
import static org.opentripplanner.ext.ojp.mapping.TripResponseMapper.OptionalFeature.LEG_PROJECTIONS;
import static org.opentripplanner.ext.ojp.mapping.TripResponseMapper.OptionalFeature.TURN_DESCRIPTIONS;

import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.opentripplanner.api.model.transit.DefaultFeedIdMapper;
import org.opentripplanner.ojp.schema.ojp.LineDirectionFilterStructure;
import org.opentripplanner.ojp.schema.ojp.ModeAndModeOfOperationFilterStructure;
import org.opentripplanner.ojp.schema.ojp.OJPTripRequestStructure;
import org.opentripplanner.ojp.schema.ojp.OperatorFilterStructure;
import org.opentripplanner.ojp.schema.ojp.PersonalModesEnumeration;
import org.opentripplanner.ojp.schema.ojp.PlaceContextStructure;
import org.opentripplanner.ojp.schema.ojp.PlaceRefStructure;
import org.opentripplanner.ojp.schema.ojp.StopPlaceRefStructure;
import org.opentripplanner.ojp.schema.ojp.TripParamStructure;
import org.opentripplanner.ojp.schema.siri.LineDirectionStructure;
import org.opentripplanner.ojp.schema.siri.LineRefStructure;
import org.opentripplanner.ojp.schema.siri.LocationStructure;
import org.opentripplanner.ojp.schema.siri.OperatorRefStructure;
import org.opentripplanner.ojp.schema.siri.StopPointRefStructure;
import org.opentripplanner.ojp.schema.siri.VehicleModesOfTransportEnumeration;
import org.opentripplanner.routing.api.request.RouteRequest;
import org.opentripplanner.routing.api.request.preference.WalkPreferences;
import org.opentripplanner.street.model.StreetMode;

class RouteRequestMapperTest {

  private final RouteRequestMapper mapper = new RouteRequestMapper(
    new DefaultFeedIdMapper(),
    RouteRequest.defaultValue()
  );

  @Test
  void mapWithCoordinates() {
    var tripRequest = baseRequest();

    var routeRequest = mapper.map(tripRequest);

    assertEquals(47.3769, routeRequest.from().wgsCoordinate().latitude());
    assertEquals(8.5417, routeRequest.from().wgsCoordinate().longitude());
    assertEquals(46.9480, routeRequest.to().wgsCoordinate().latitude());
    assertEquals(7.4474, routeRequest.to().wgsCoordinate().longitude());
    assertTransitFilters("[ALLOW_ALL]", routeRequest);

    assertEquals(StreetMode.WALK, routeRequest.journey().access().mode());
  }

  @Test
  void mapWithStopPlaceRef() {
    var tripRequest = new OJPTripRequestStructure()
      .withOrigin(stopPlaceRef("F:stop1"))
      .withDestination(stopPlaceRef("F:stop2"));

    var routeRequest = mapper.map(tripRequest);

    assertEquals(id("stop1"), routeRequest.from().stopId());
    assertEquals(id("stop2"), routeRequest.to().stopId());
  }

  @Test
  void mapWithStopPointRef() {
    var tripRequest = new OJPTripRequestStructure()
      .withOrigin(stopPointRef("F:stopPoint1"))
      .withDestination(stopPointRef("F:stopPoint2"));

    var routeRequest = mapper.map(tripRequest);

    assertNotNull(routeRequest.to());
    assertEquals(id("stopPoint1"), routeRequest.from().stopId());
    assertEquals(id("stopPoint2"), routeRequest.to().stopId());
  }

  @Test
  void mapWithMixedLocationTypes() {
    var tripRequest = new OJPTripRequestStructure()
      .withOrigin(geoPosition(47.3769, 8.5417))
      .withDestination(stopPlaceRef("F:stop1"));

    var routeRequest = mapper.map(tripRequest);

    assertEquals(47.3769, routeRequest.from().wgsCoordinate().latitude());
    assertEquals(8.5417, routeRequest.from().wgsCoordinate().longitude());
    assertEquals(id("stop1"), routeRequest.to().stopId());
  }

  @Test
  void throwsExceptionForMultipleOrigins() {
    var tripRequest = new OJPTripRequestStructure()
      .withOrigin(geoPosition(47.3769, 8.5417), geoPosition(47.5, 8.5))
      .withDestination(geoPosition(46.9480, 7.4474));

    var exception = assertThrows(IllegalArgumentException.class, () -> mapper.map(tripRequest));
    assertThat(exception.getMessage()).contains("one origin and one destination");
  }

  @Test
  void throwsExceptionForMultipleDestinations() {
    var tripRequest = new OJPTripRequestStructure()
      .withOrigin(geoPosition(47.3769, 8.5417))
      .withDestination(geoPosition(46.9480, 7.4474), geoPosition(46.5, 7.5));

    var exception = assertThrows(IllegalArgumentException.class, () -> mapper.map(tripRequest));
    assertThat(exception.getMessage()).contains("one origin and one destination");
  }

  @Test
  void throwsExceptionForNoOrigin() {
    var tripRequest = new OJPTripRequestStructure().withDestination(geoPosition(46.9480, 7.4474));

    var exception = assertThrows(IllegalArgumentException.class, () -> mapper.map(tripRequest));
    assertThat(exception.getMessage()).contains("one origin and one destination");
  }

  @Test
  void throwsExceptionForNoDestination() {
    var tripRequest = new OJPTripRequestStructure().withOrigin(geoPosition(47.3769, 8.5417));

    var exception = assertThrows(IllegalArgumentException.class, () -> mapper.map(tripRequest));
    assertThat(exception.getMessage()).contains("one origin and one destination");
  }

  @Test
  void throwsExceptionForNullPlaceRef() {
    var tripRequest = new OJPTripRequestStructure()
      .withOrigin(new PlaceContextStructure())
      .withDestination(geoPosition(46.9480, 7.4474));

    var exception = assertThrows(IllegalArgumentException.class, () -> mapper.map(tripRequest));
    assertThat(exception.getMessage()).contains("PlaceContext of origin is empty");
  }

  @Test
  void throwsExceptionForEmptyPlaceRef() {
    var tripRequest = new OJPTripRequestStructure()
      .withOrigin(geoPosition(47.3769, 8.5417))
      .withDestination(new PlaceContextStructure().withPlaceRef(new PlaceRefStructure()));

    var exception = assertThrows(IllegalArgumentException.class, () -> mapper.map(tripRequest));
    assertThat(exception.getMessage()).contains(
      "PlaceContext of destination contains neither stop reference nor coordinates"
    );
  }

  @Test
  void mapNumberOfResults() {
    var tripRequest = baseRequest().withParams(new TripParamStructure().withNumberOfResults(5));

    var routeRequest = mapper.map(tripRequest);

    assertEquals(5, routeRequest.numItineraries());
  }

  @Test
  void excludeMode() {
    var tripRequest = new OJPTripRequestStructure()
      .withOrigin(geoPosition(47.3769, 8.5417))
      .withDestination(geoPosition(46.9480, 7.4474))
      .withParams(
        new TripParamStructure().withModeAndModeOfOperationFilter(
          new ModeAndModeOfOperationFilterStructure()
            .withExclude(true)
            .withPtMode(VehicleModesOfTransportEnumeration.RAIL)
        )
      );

    var routeRequest = mapper.map(tripRequest);

    assertTransitFilters("[(not: [(transportModes: [RAIL])])]", routeRequest);
  }

  private static List<Arguments> transitFilterCases() {
    return List.of(
      Arguments.of(
        "[(select: [(transportModes: EMPTY, agencies: [F:agency1])])]",
        new TripParamStructure().withOperatorFilter(
          new OperatorFilterStructure()
            .withExclude(false)
            .withOperatorRef(List.of(new OperatorRefStructure().withValue("F:agency1")))
        )
      ),
      Arguments.of(
        "[(not: [(transportModes: EMPTY, agencies: [F:agency1])])]",
        new TripParamStructure().withOperatorFilter(
          new OperatorFilterStructure()
            .withExclude(true)
            .withOperatorRef(List.of(new OperatorRefStructure().withValue("F:agency1")))
        )
      ),
      Arguments.of(
        "[(select: [(transportModes: EMPTY, routes: [F:route1])])]",
        new TripParamStructure().withLineFilter(
          new LineDirectionFilterStructure()
            .withExclude(false)
            .withLine(
              new LineDirectionStructure().withLineRef(new LineRefStructure().withValue("F:route1"))
            )
        )
      ),
      Arguments.of(
        "[(not: [(transportModes: EMPTY, routes: [F:agency1])])]",
        new TripParamStructure().withLineFilter(
          new LineDirectionFilterStructure()
            .withExclude(true)
            .withLine(
              new LineDirectionStructure().withLineRef(
                new LineRefStructure().withValue("F:agency1")
              )
            )
        )
      ),
      Arguments.of(
        "[(not: [(transportModes: EMPTY, routes: [B:route2, A:route1])])]",
        new TripParamStructure().withLineFilter(
          new LineDirectionFilterStructure()
            .withExclude(true)
            .withLine(
              new LineDirectionStructure().withLineRef(
                new LineRefStructure().withValue("A:route1")
              ),
              new LineDirectionStructure().withLineRef(new LineRefStructure().withValue("B:route2"))
            )
        )
      )
    );
  }

  @ParameterizedTest
  @MethodSource("transitFilterCases")
  void transitFilter(String expectedFilter, TripParamStructure tripParamStructure) {
    var tripRequest = baseRequest().withParams(tripParamStructure);
    var routeRequest = mapper.map(tripRequest);
    assertTransitFilters(expectedFilter, routeRequest);
  }

  @Test
  void mapAdditionalTransferTime() {
    var tripRequest = baseRequest().withParams(
      new TripParamStructure().withAdditionalTransferTime(Duration.ofMinutes(10))
    );

    var routeRequest = mapper.map(tripRequest);

    assertEquals(Duration.ofMinutes(10), routeRequest.preferences().transfer().slack());
  }

  private static Stream<Arguments> walkSpeedCases() {
    var defaultSpeed = WalkPreferences.DEFAULT.speed();
    return Stream.of(
      Arguments.of(null, defaultSpeed),
      Arguments.of(new TripParamStructure(), defaultSpeed),
      Arguments.of(new TripParamStructure().withWalkSpeed(100), defaultSpeed),
      // the speed is a percentage of the default (1.35 m/s), rounded to steps of 0.05 m/s
      Arguments.of(new TripParamStructure().withWalkSpeed(50), 0.7),
      Arguments.of(new TripParamStructure().withWalkSpeed(80), 1.1),
      Arguments.of(new TripParamStructure().withWalkSpeed(200), 2.7),
      // the limits of the allowed range
      Arguments.of(new TripParamStructure().withWalkSpeed(10), 0.15),
      Arguments.of(new TripParamStructure().withWalkSpeed(500), 6.8)
    );
  }

  @ParameterizedTest
  @MethodSource("walkSpeedCases")
  void walkSpeed(TripParamStructure params, double expectedSpeed) {
    var tripRequest = baseRequest().withParams(params);

    var routeRequest = mapper.map(tripRequest);

    assertEquals(expectedSpeed, routeRequest.preferences().walk().speed());
  }

  @ParameterizedTest
  @ValueSource(ints = { -50, 0, 9, 501, 1000 })
  void throwsExceptionForWalkSpeedOutOfRange(int walkSpeed) {
    var tripRequest = baseRequest().withParams(new TripParamStructure().withWalkSpeed(walkSpeed));

    var exception = assertThrows(IllegalArgumentException.class, () -> mapper.map(tripRequest));
    assertThat(exception.getMessage()).contains("WalkSpeed must be between 10 and 500");
  }

  private static List<Arguments> personalModeCase() {
    return List.of(
      Arguments.of(PersonalModesEnumeration.FOOT, StreetMode.WALK),
      Arguments.of(PersonalModesEnumeration.CAR, StreetMode.CAR)
    );
  }

  @ParameterizedTest
  @MethodSource("personalModeCase")
  void personalMode(PersonalModesEnumeration personalMode, StreetMode expectedMode) {
    var tripRequest = baseRequest().withParams(
      new TripParamStructure().withModeAndModeOfOperationFilter(
        new ModeAndModeOfOperationFilterStructure()
          .withExclude(false)
          .withPersonalMode(personalMode)
      )
    );

    var routeRequest = mapper.map(tripRequest);

    assertEquals(expectedMode, routeRequest.journey().access().mode());
  }

  private static Stream<TripParamStructure> invalidPersonalModeCases() {
    return Stream.of(
      new TripParamStructure().withModeAndModeOfOperationFilter(
        new ModeAndModeOfOperationFilterStructure()
          .withExclude(true)
          .withPersonalMode(PersonalModesEnumeration.BICYCLE)
      ),
      new TripParamStructure().withModeAndModeOfOperationFilter(
        new ModeAndModeOfOperationFilterStructure()
          .withExclude(false)
          .withPersonalMode(PersonalModesEnumeration.BICYCLE, PersonalModesEnumeration.CAR)
      ),
      new TripParamStructure().withModeAndModeOfOperationFilter(
        new ModeAndModeOfOperationFilterStructure()
          .withExclude(false)
          .withPersonalMode(PersonalModesEnumeration.BICYCLE),
        new ModeAndModeOfOperationFilterStructure()
          .withExclude(false)
          .withPersonalMode(PersonalModesEnumeration.FOOT)
      )
    );
  }

  @ParameterizedTest
  @MethodSource("invalidPersonalModeCases")
  void throwsExceptionForUnsupportedPersonalMode(TripParamStructure tripParamStructure) {
    var tripRequest = baseRequest().withParams(tripParamStructure);

    assertThrows(IllegalArgumentException.class, () -> mapper.map(tripRequest));
  }

  private static Stream<Arguments> optionalFeaturesCases() {
    return Stream.of(
      // TURN_DESCRIPTIONS is on by default, also when params are absent
      Arguments.of(null, Set.of(TURN_DESCRIPTIONS)),
      Arguments.of(new TripParamStructure(), Set.of(TURN_DESCRIPTIONS)),
      Arguments.of(
        new TripParamStructure()
          .withIncludeIntermediateStops(false)
          .withIncludeLegProjection(false),
        Set.of(TURN_DESCRIPTIONS)
      ),
      Arguments.of(
        new TripParamStructure().withIncludeIntermediateStops(true),
        Set.of(INTERMEDIATE_STOPS, TURN_DESCRIPTIONS)
      ),
      Arguments.of(
        new TripParamStructure().withIncludeLegProjection(true),
        Set.of(LEG_PROJECTIONS, TURN_DESCRIPTIONS)
      ),
      Arguments.of(
        new TripParamStructure().withIncludeIntermediateStops(true).withIncludeLegProjection(true),
        Set.of(INTERMEDIATE_STOPS, LEG_PROJECTIONS, TURN_DESCRIPTIONS)
      ),
      Arguments.of(
        new TripParamStructure().withIncludeTurnDescription(true),
        Set.of(TURN_DESCRIPTIONS)
      ),
      // ... but it can be explicitly turned off
      Arguments.of(new TripParamStructure().withIncludeTurnDescription(false), Set.of()),
      Arguments.of(
        new TripParamStructure()
          .withIncludeIntermediateStops(true)
          .withIncludeTurnDescription(false),
        Set.of(INTERMEDIATE_STOPS)
      )
    );
  }

  @ParameterizedTest
  @MethodSource("optionalFeaturesCases")
  void optionalFeatures(
    TripParamStructure params,
    Set<TripResponseMapper.OptionalFeature> expected
  ) {
    var tripRequest = baseRequest().withParams(params);

    assertEquals(expected, RouteRequestMapper.optionalFeatures(tripRequest));
  }

  private static Stream<Arguments> wheelchairCases() {
    return Stream.of(
      Arguments.of(null, false),
      Arguments.of(new TripParamStructure(), false),
      Arguments.of(
        new TripParamStructure()
          .withNoStairs(false)
          .withLevelEntrance(false)
          .withLevelEntranceOrBoardingAid(false),
        false
      ),
      Arguments.of(new TripParamStructure().withNoStairs(true), true),
      Arguments.of(new TripParamStructure().withLevelEntrance(true), true),
      Arguments.of(new TripParamStructure().withLevelEntranceOrBoardingAid(true), true),
      Arguments.of(new TripParamStructure().withNoStairs(false).withLevelEntrance(true), true)
    );
  }

  @ParameterizedTest
  @MethodSource("wheelchairCases")
  void wheelchair(TripParamStructure params, boolean expected) {
    var tripRequest = baseRequest().withParams(params);

    var routeRequest = mapper.map(tripRequest);

    assertEquals(expected, routeRequest.journey().wheelchair());
  }

  @Test
  void wheelchairKeepsDefaultFromConfig() {
    var defaultRequest = RouteRequest.of()
      .withJourney(j -> j.withWheelchair(true))
      .buildDefault();
    var mapper = new RouteRequestMapper(new DefaultFeedIdMapper(), defaultRequest);

    var routeRequest = mapper.map(baseRequest().withParams(new TripParamStructure()));

    assertTrue(routeRequest.journey().wheelchair());
  }

  private static OJPTripRequestStructure baseRequest() {
    return new OJPTripRequestStructure()
      .withOrigin(geoPosition(47.3769, 8.5417))
      .withDestination(geoPosition(46.9480, 7.4474));
  }

  private static void assertTransitFilters(String expected, RouteRequest routeRequest) {
    assertEquals(expected, routeRequest.journey().transit().filters().toString());
  }

  private static PlaceContextStructure geoPosition(double lat, double lng) {
    return new PlaceContextStructure().withPlaceRef(
      new PlaceRefStructure().withGeoPosition(
        new LocationStructure().withLatitude(lat).withLongitude(lng)
      )
    );
  }

  private static PlaceContextStructure stopPlaceRef(String value) {
    return new PlaceContextStructure().withPlaceRef(
      new PlaceRefStructure().withStopPlaceRef(new StopPlaceRefStructure().withValue(value))
    );
  }

  private static PlaceContextStructure stopPointRef(String value) {
    return new PlaceContextStructure().withPlaceRef(
      new PlaceRefStructure().withStopPointRef(new StopPointRefStructure().withValue(value))
    );
  }
}
