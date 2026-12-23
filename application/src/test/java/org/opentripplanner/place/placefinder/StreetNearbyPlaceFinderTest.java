package org.opentripplanner.place.placefinder;

import static com.google.common.truth.Truth.assertThat;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.core.model.id.FeedScopedIdForTestFactory;
import org.opentripplanner.place.api.PatternAtStop;
import org.opentripplanner.place.api.PlaceAtDistance;
import org.opentripplanner.place.api.PlaceType;
import org.opentripplanner.routing.algorithm.GraphRoutingTest;
import org.opentripplanner.routing.linking.LinkingContextFactory;
import org.opentripplanner.routing.linking.VertexLinkerTestFactory;
import org.opentripplanner.routing.linking.internal.VertexCreationService;
import org.opentripplanner.service.vehicleparking.model.VehicleParking;
import org.opentripplanner.service.vehiclerental.street.VehicleRentalPlaceVertex;
import org.opentripplanner.street.model.StreetTraversalPermission;
import org.opentripplanner.street.model.vertex.IntersectionVertex;
import org.opentripplanner.street.model.vertex.TransitStopVertex;
import org.opentripplanner.transit.model._data.TransitRepositoryForTest;
import org.opentripplanner.transit.model.basic.TransitMode;
import org.opentripplanner.transit.model.network.Route;
import org.opentripplanner.transit.model.network.StopPattern;
import org.opentripplanner.transit.model.network.TripPattern;
import org.opentripplanner.transit.model.site.StopLocation;
import org.opentripplanner.transit.repository.DefaultTimetableRepository;
import org.opentripplanner.transit.service.DefaultTransitService;
import org.opentripplanner.transit.service.TransitService;
import org.opentripplanner.transit.service.TransitServiceResolver;

class StreetNearbyPlaceFinderTest extends GraphRoutingTest {

  private TransitStopVertex S1;
  private TransitStopVertex S2;
  private TransitStopVertex S3;
  private TransitStopVertex S4;
  private IntersectionVertex A;
  private IntersectionVertex B;
  private IntersectionVertex C;
  private IntersectionVertex D;
  private IntersectionVertex E;
  private VehicleRentalPlaceVertex BR1;
  private VehicleRentalPlaceVertex BR2;

  private TransitService transitService;
  private StreetNearbyPlaceFinder nearbyPlaceFinder;
  private Route R1;
  private Route R2;
  private TripPattern TP1;
  private TripPattern TP2;
  private TripPattern TP3;
  private VehicleParking BP1;
  private VehicleParking PR1;
  private VehicleParking PR2;

  @BeforeEach
  protected void setUp() throws Exception {
    var otpModel = modelOf(
      new Builder() {
        @Override
        public void build() {
          var a = TransitRepositoryForTest.agency("Agency");

          R1 = route("R1", TransitMode.BUS, a);
          R2 = route("R2", TransitMode.TRAM, a);

          S1 = stop("S1", 47.500, 19.001);
          S2 = stop("S2", 47.510, 19.001);
          S3 = stop("S3", b ->
            b.withId(new FeedScopedId("F2", "S3")).withCoordinate(47.520, 19.001)
          );
          S4 = stop("S4", b ->
            b.withId(new FeedScopedId("F2", "S4")).withCoordinate(47.540, 19.001)
          );

          BR1 = vehicleRentalStation("BR1", 47.500, 18.999);
          BR2 = vehicleRentalStation("BR2", 47.520, 18.999);

          A = intersection("A", 47.500, 19.00);
          B = intersection("B", 47.510, 19.00);
          C = intersection("C", 47.520, 19.00);
          D = intersection("D", 47.530, 19.00);
          E = intersection("E", 47.540, 19.00);

          BP1 = vehicleParking(
            "BP1",
            47.520,
            18.999,
            true,
            false,
            List.of(vehicleParkingEntrance(C, "BP1 Entrance", false, true))
          );

          PR1 = vehicleParking(
            "PR1",
            47.510,
            18.999,
            false,
            true,
            List.of(vehicleParkingEntrance(B, "PR1 Entrance", true, true))
          );

          PR2 = vehicleParking(
            "PR2",
            47.530,
            18.999,
            false,
            true,
            List.of(vehicleParkingEntrance(D, "PR2 Entrance", true, true))
          );

          biLink(A, S1);
          biLink(A, BR1);
          biLink(B, S2);
          biLink(C, S3);
          biLink(E, S4);
          biLink(C, BR2);

          street(A, B, 100, StreetTraversalPermission.ALL);
          street(B, C, 100, StreetTraversalPermission.ALL);
          street(C, D, 100, StreetTraversalPermission.ALL);
          street(D, E, 3000, StreetTraversalPermission.ALL);

          tripPattern(
            (TP1 = TripPattern.of(FeedScopedIdForTestFactory.id("TP1"))
              .withRoute(R1)
              .withStopPattern(new StopPattern(List.of(st(S1), st(S2))))
              .build())
          );
          tripPattern(
            (TP2 = TripPattern.of(FeedScopedIdForTestFactory.id("TP2"))
              .withRoute(R2)
              .withStopPattern(new StopPattern(List.of(st(S1), st(S3))))
              .build())
          );
          tripPattern(
            (TP3 = TripPattern.of(FeedScopedIdForTestFactory.id("TP3"))
              .withRoute(R2)
              .withStopPattern(new StopPattern(List.of(st(S4), st(S1))))
              .build())
          );
        }
      }
    );

    transitService = new DefaultTransitService(
      otpModel.transitRepository(),
      DefaultTimetableRepository.scheduledOnly(otpModel.scheduledTimetableData())
    );
    var vertexLinker = VertexLinkerTestFactory.of(otpModel.graph());
    var linkingContextFactory = new LinkingContextFactory(
      otpModel.graph(),
      new VertexCreationService(vertexLinker),
      new TransitServiceResolver(transitService)
    );
    nearbyPlaceFinder = new StreetNearbyPlaceFinder(linkingContextFactory);
  }

  @Test
  void findClosestPlacesLimiting() {
    var ns1 = new PlaceAtDistance(stop(S1), 0);
    var ns2 = new PlaceAtDistance(stop(S2), 100);
    var ns3 = new PlaceAtDistance(stop(S3), 200);
    var br1 = new PlaceAtDistance(BR1.getStation(), 0);
    var carParking = new PlaceAtDistance(PR1, 100);
    var bikeParking = new PlaceAtDistance(BP1, 200);
    var br2 = new PlaceAtDistance(BR2.getStation(), 200);
    var ps11 = new PlaceAtDistance(new PatternAtStop(stop(S1), TP1), 0);
    var ps21 = new PlaceAtDistance(new PatternAtStop(stop(S1), TP2), 0);

    assertPlaces(
      List.of(ns1, ps21, ps11, br1),
      nearbyPlaceFinder.findClosestPlaces(
        47.500,
        19.000,
        10.0,
        10,
        null,
        List.of(PlaceType.STOP, PlaceType.PATTERN_AT_STOP, PlaceType.VEHICLE_RENT),
        null,
        null,
        null,
        null,
        null,
        transitService
      )
    );

    assertPlaces(
      List.of(ns1, ps21, ps11, br1, carParking, ns2, bikeParking, ns3, br2),
      nearbyPlaceFinder.findClosestPlaces(
        47.500,
        19.000,
        200.0,
        100,
        null,
        List.of(
          PlaceType.STOP,
          PlaceType.PATTERN_AT_STOP,
          PlaceType.VEHICLE_RENT,
          PlaceType.CAR_PARK,
          PlaceType.BIKE_PARK
        ),
        null,
        null,
        null,
        null,
        null,
        transitService
      )
    );

    assertPlaces(
      List.of(ns1, ps21, ps11),
      nearbyPlaceFinder.findClosestPlaces(
        47.500,
        19.000,
        200.0,
        3,
        null,
        List.of(PlaceType.STOP, PlaceType.PATTERN_AT_STOP, PlaceType.VEHICLE_RENT),
        null,
        null,
        null,
        null,
        null,
        transitService
      )
    );
  }

  @Test
  void findClosestPlacesWithAModeFilter() {
    var ns1 = new PlaceAtDistance(stop(S1), 0);
    var ns2 = new PlaceAtDistance(stop(S2), 100);
    var ns3 = new PlaceAtDistance(stop(S3), 200);

    assertPlaces(
      List.of(ns1, ns2, ns3),
      nearbyPlaceFinder.findClosestPlaces(
        47.500,
        19.000,
        200.0,
        100,
        null,
        List.of(PlaceType.STOP),
        null,
        null,
        null,
        null,
        null,
        transitService
      )
    );

    assertPlaces(
      List.of(ns1, ns2),
      nearbyPlaceFinder.findClosestPlaces(
        47.500,
        19.000,
        200.0,
        100,
        List.of(TransitMode.BUS),
        List.of(PlaceType.STOP),
        null,
        null,
        null,
        null,
        null,
        transitService
      )
    );
  }

  @Test
  void findClosestPlacesWithAFeedFilter() {
    var rentals = List.of(
      new PlaceAtDistance(BR1.getStation(), 0),
      new PlaceAtDistance(BR2.getStation(), 200)
    );

    assertPlaces(
      rentals,
      nearbyPlaceFinder.findClosestPlaces(
        47.500,
        19.000,
        300.0,
        100,
        null,
        List.of(PlaceType.STOP, PlaceType.PATTERN_AT_STOP, PlaceType.VEHICLE_RENT),
        null,
        null,
        null,
        null,
        null,
        List.of("unknown-feed"),
        transitService
      )
    );

    assertPlaces(
      List.of(
        new PlaceAtDistance(stop(S1), 0),
        new PlaceAtDistance(new PatternAtStop(stop(S1), TP2), 0),
        new PlaceAtDistance(new PatternAtStop(stop(S1), TP1), 0),
        new PlaceAtDistance(stop(S2), 100)
      ),
      nearbyPlaceFinder.findClosestPlaces(
        47.500,
        19.000,
        200.0,
        100,
        null,
        List.of(PlaceType.STOP, PlaceType.PATTERN_AT_STOP),
        null,
        null,
        null,
        null,
        null,
        List.of(S1.getId().getFeedId()),
        transitService
      )
    );

    assertPlaces(
      List.of(new PlaceAtDistance(stop(S3), 200)),
      nearbyPlaceFinder.findClosestPlaces(
        47.500,
        19.000,
        200.0,
        100,
        null,
        List.of(PlaceType.STOP),
        null,
        null,
        null,
        null,
        null,
        List.of(S3.getId().getFeedId()),
        transitService
      )
    );
  }

  @Test
  void findPatternsAtStopWithAFeedFilter() {
    var patternFeed = TP3.getId().getFeedId();
    var stopFeed = S4.getId().getFeedId();
    assertThat(patternFeed).isNotEqualTo(stopFeed);
    Function<List<String>, List<PlaceAtDistance>> findPatterns = feeds ->
      nearbyPlaceFinder.findClosestPlaces(
        47.540,
        19.001,
        10.0,
        100,
        null,
        List.of(PlaceType.PATTERN_AT_STOP),
        null,
        null,
        null,
        null,
        null,
        feeds,
        transitService
      );
    var pattern = new PlaceAtDistance(new PatternAtStop(stop(S4), TP3), 0);

    assertPlaces(List.of(pattern), findPatterns.apply(null));
    assertPlaces(List.of(pattern), findPatterns.apply(List.of()));
    assertPlaces(List.of(), findPatterns.apply(List.of(stopFeed)));
    assertPlaces(List.of(pattern), findPatterns.apply(List.of(patternFeed)));
    assertPlaces(List.of(pattern), findPatterns.apply(List.of(stopFeed, patternFeed)));
    assertPlaces(List.of(), findPatterns.apply(List.of("unknown-feed")));
  }

  @Test
  void filterStopsAndPatternsByTheirOwnFeeds() {
    Function<List<String>, List<PlaceAtDistance>> findPlaces = feeds ->
      nearbyPlaceFinder.findClosestPlaces(
        47.540,
        19.001,
        10.0,
        100,
        null,
        List.of(PlaceType.STOP, PlaceType.PATTERN_AT_STOP),
        null,
        null,
        null,
        null,
        null,
        feeds,
        transitService
      );
    var stop = new PlaceAtDistance(stop(S4), 0);
    var pattern = new PlaceAtDistance(new PatternAtStop(stop(S4), TP3), 0);
    var stopFeed = S4.getId().getFeedId();
    var patternFeed = TP3.getId().getFeedId();

    assertPlaces(List.of(stop), findPlaces.apply(List.of(stopFeed)));
    assertPlaces(List.of(pattern), findPlaces.apply(List.of(patternFeed)));
    assertPlaces(List.of(stop, pattern), findPlaces.apply(List.of(stopFeed, patternFeed)));
  }

  @Test
  void feedFilterIsAppliedBeforeResultLimit() {
    assertPlaces(
      List.of(new PlaceAtDistance(stop(S3), 200)),
      nearbyPlaceFinder.findClosestPlaces(
        47.500,
        19.000,
        200.0,
        1,
        null,
        List.of(PlaceType.STOP, PlaceType.PATTERN_AT_STOP),
        null,
        null,
        null,
        null,
        null,
        List.of(S3.getId().getFeedId()),
        transitService
      )
    );
  }

  @Test
  void findClosestPlacesWithAStopFilter() {
    var ns1 = new PlaceAtDistance(stop(S1), 0);
    var ns2 = new PlaceAtDistance(stop(S2), 100);
    var ps11 = new PlaceAtDistance(new PatternAtStop(stop(S1), TP1), 0);
    var ps21 = new PlaceAtDistance(new PatternAtStop(stop(S1), TP2), 0);

    assertPlaces(
      List.of(ns1, ps21, ps11, ns2),
      nearbyPlaceFinder.findClosestPlaces(
        47.500,
        19.000,
        100.0,
        100,
        null,
        List.of(PlaceType.STOP, PlaceType.PATTERN_AT_STOP),
        null,
        null,
        null,
        null,
        null,
        transitService
      )
    );

    assertPlaces(
      List.of(ps21, ps11, ns2),
      nearbyPlaceFinder.findClosestPlaces(
        47.500,
        19.000,
        100.0,
        100,
        null,
        List.of(PlaceType.STOP, PlaceType.PATTERN_AT_STOP),
        List.of(stop(S2).getId()),
        null,
        null,
        null,
        null,
        transitService
      )
    );
  }

  @Test
  void findClosestPlacesWithAStopAndRouteFilter() {
    var ns1 = new PlaceAtDistance(stop(S1), 0);
    var ns2 = new PlaceAtDistance(stop(S2), 100);
    var ps11 = new PlaceAtDistance(new PatternAtStop(stop(S1), TP1), 0);
    var ps21 = new PlaceAtDistance(new PatternAtStop(stop(S1), TP2), 0);

    assertPlaces(
      List.of(ns1, ps21, ps11, ns2),
      nearbyPlaceFinder.findClosestPlaces(
        47.500,
        19.000,
        100.0,
        100,
        null,
        List.of(PlaceType.STOP, PlaceType.PATTERN_AT_STOP),
        null,
        null,
        null,
        null,
        null,
        transitService
      )
    );

    assertPlaces(
      List.of(ps11, ns2),
      nearbyPlaceFinder.findClosestPlaces(
        47.500,
        19.000,
        100.0,
        100,
        null,
        List.of(PlaceType.STOP, PlaceType.PATTERN_AT_STOP),
        List.of(S2.getId()),
        null,
        List.of(R1.getId()),
        null,
        null,
        transitService
      )
    );
  }

  @Test
  void findClosestPlacesWithARouteFilter() {
    var ns1 = new PlaceAtDistance(stop(S1), 0);
    var ns2 = new PlaceAtDistance(stop(S2), 100);
    var ns3 = new PlaceAtDistance(stop(S3), 200);
    var ps11 = new PlaceAtDistance(new PatternAtStop(stop(S1), TP1), 0);
    var ps21 = new PlaceAtDistance(new PatternAtStop(stop(S1), TP2), 0);

    assertPlaces(
      List.of(ns1, ps21, ps11, ns2, ns3),
      nearbyPlaceFinder.findClosestPlaces(
        47.500,
        19.000,
        200.0,
        100,
        null,
        List.of(PlaceType.STOP, PlaceType.PATTERN_AT_STOP),
        null,
        null,
        null,
        null,
        null,
        transitService
      )
    );

    assertPlaces(
      List.of(ns1, ps21, ns2, ns3),
      nearbyPlaceFinder.findClosestPlaces(
        47.500,
        19.000,
        200.0,
        100,
        null,
        List.of(PlaceType.STOP, PlaceType.PATTERN_AT_STOP),
        null,
        null,
        List.of(R2.getId()),
        null,
        null,
        transitService
      )
    );
  }

  @Test
  void findClosestPlacesWithAVehicleRentalFilter() {
    var br1 = new PlaceAtDistance(BR1.getStation(), 0);
    var br2 = new PlaceAtDistance(BR2.getStation(), 200);

    assertPlaces(
      List.of(br1, br2),
      nearbyPlaceFinder.findClosestPlaces(
        47.500,
        19.000,
        300.0,
        100,
        null,
        List.of(PlaceType.VEHICLE_RENT),
        null,
        null,
        null,
        null,
        null,
        transitService
      )
    );

    assertPlaces(
      List.of(br2),
      nearbyPlaceFinder.findClosestPlaces(
        47.500,
        19.000,
        300.0,
        100,
        null,
        List.of(PlaceType.VEHICLE_RENT),
        null,
        null,
        null,
        List.of("BR2"),
        null,
        transitService
      )
    );
  }

  @Test
  void findClosestPlacesWithABikeParkFilter() {
    var bikeParking = new PlaceAtDistance(BP1, 200);

    assertPlaces(
      List.of(bikeParking),
      nearbyPlaceFinder.findClosestPlaces(
        47.500,
        19.000,
        300.0,
        100,
        null,
        List.of(PlaceType.BIKE_PARK),
        null,
        null,
        null,
        null,
        null,
        transitService
      )
    );
  }

  @Test
  void findClosestPlacesWithACarParkFilter() {
    var parkAndRides = List.of(new PlaceAtDistance(PR1, 100), new PlaceAtDistance(PR2, 300));

    assertPlaces(
      parkAndRides,
      nearbyPlaceFinder.findClosestPlaces(
        47.500,
        19.000,
        300.0,
        100,
        null,
        List.of(PlaceType.CAR_PARK),
        null,
        null,
        null,
        null,
        null,
        transitService
      )
    );
  }

  private StopLocation stop(TransitStopVertex v) {
    return Objects.requireNonNull(transitService.getRegularStop(v.getId()));
  }

  /**
   * The places are sorted by distance, places at the same distance have no defined order.
   */
  private static void assertPlaces(List<PlaceAtDistance> expected, List<PlaceAtDistance> actual) {
    assertThat(actual).containsExactlyElementsIn(expected);
    assertThat(actual).isInOrder(Comparator.comparingDouble(PlaceAtDistance::distance));
  }
}
