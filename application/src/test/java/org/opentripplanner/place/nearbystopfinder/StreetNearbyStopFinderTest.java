package org.opentripplanner.place.nearbystopfinder;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.time.Duration;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.place.api.NearbyStop;
import org.opentripplanner.routing.algorithm.GraphRoutingTest;
import org.opentripplanner.routing.api.request.RouteRequest;
import org.opentripplanner.routing.linking.LinkingContextFactory;
import org.opentripplanner.routing.linking.VertexLinkerTestFactory;
import org.opentripplanner.routing.linking.internal.VertexCreationService;
import org.opentripplanner.street.geometry.WgsCoordinate;
import org.opentripplanner.street.model.StreetMode;
import org.opentripplanner.street.model.vertex.TransitStopVertex;
import org.opentripplanner.transit.service.NoopSiteResolver;

class StreetNearbyStopFinderTest extends GraphRoutingTest {

  private static final WgsCoordinate ORIGIN = new WgsCoordinate(0.0, 0.0);
  private TransitStopVertex isolatedStop;
  private TransitStopVertex stopA;
  private TransitStopVertex stopB;
  private TransitStopVertex stopC;
  private TransitStopVertex stopD;

  private LinkingContextFactory linkingContextFactory;

  @BeforeEach
  protected void setUp() throws Exception {
    // TODO this could be reimplemented to use StreetModelForTest
    modelOf(
      new GraphRoutingTest.Builder() {
        @Override
        public void build() {
          var isolated = intersection("isolated", ORIGIN.moveNorthMeters(1000));

          var A = intersection("A", ORIGIN);
          var B = intersection("B", ORIGIN.moveEastMeters(100));
          var C = intersection("C", ORIGIN.moveEastMeters(200));
          var D = intersection("D", ORIGIN.moveEastMeters(300));

          biStreet(A, B, 100);
          biStreet(B, C, 100);
          biStreet(C, D, 100);

          isolatedStop = stop("IsolatedStop", isolated.toWgsCoordinate());
          stopA = stop("StopA", A.toWgsCoordinate());
          stopB = stop("StopB", B.toWgsCoordinate());
          stopC = stop("StopC", C.toWgsCoordinate());
          stopD = stop("StopD", D.toWgsCoordinate());

          biLink(A, stopA);
          biLink(B, stopB);
          biLink(C, stopC);
          biLink(D, stopD);
          var vertexLinker = VertexLinkerTestFactory.of(graph());
          linkingContextFactory = new LinkingContextFactory(
            graph(),
            new VertexCreationService(vertexLinker),
            new NoopSiteResolver()
          );
        }
      }
    );
  }

  @Test
  void findClosestStopsByCoordinate() {
    var nearbyStopFinder = StreetNearbyStopFinder.of(linkingContextFactory).build();
    var ns1 = new NearbyStop(stopA.getId(), 0, List.of(), List.of());
    var ns2 = new NearbyStop(stopB.getId(), 100, List.of(), List.of());
    var coordinate = ORIGIN.asJtsCoordinate();

    assertEquals(List.of(ns1), simplify(nearbyStopFinder.findNearbyStops(coordinate, 10)));

    assertEquals(List.of(ns1, ns2), simplify(nearbyStopFinder.findNearbyStops(coordinate, 100)));
  }

  @Test
  void testIsolatedStop() {
    var durationLimit = Duration.ofMinutes(10);
    var maxStopCount = 0;
    var finder = StreetNearbyStopFinder.of(linkingContextFactory).build();

    var nearbyStops = finder.findNearbyStops(
      isolatedStop,
      RouteRequest.defaultValue(),
      StreetMode.WALK,
      false,
      durationLimit,
      maxStopCount
    );

    assertThat(nearbyStops).hasSize(1);
    var nearbyStop = nearbyStops.stream().findFirst().get();
    assertZeroDistanceStop(isolatedStop, nearbyStop);
  }

  @Test
  void testMultipleStops() {
    var durationLimit = Duration.ofMinutes(10);
    var maxStopCount = 0;
    var finder = StreetNearbyStopFinder.of(linkingContextFactory).build();

    var sortedNearbyStops = sort(
      finder.findNearbyStops(
        stopA,
        RouteRequest.defaultValue(),
        StreetMode.WALK,
        false,
        durationLimit,
        maxStopCount
      )
    );

    assertThat(sortedNearbyStops).hasSize(4);
    assertZeroDistanceStop(stopA, sortedNearbyStops.get(0));
    assertStopAtDistance(stopB, 100, sortedNearbyStops.get(1));
    assertStopAtDistance(stopC, 200, sortedNearbyStops.get(2));
    assertStopAtDistance(stopD, 300, sortedNearbyStops.get(3));
  }

  @Test
  void testMaxStopCount() {
    var durationLimit = Duration.ofMinutes(10);
    var maxStopCount = 2;
    var finder = StreetNearbyStopFinder.of(linkingContextFactory).build();

    var sortedNearbyStops = sort(
      finder.findNearbyStops(
        stopA,
        RouteRequest.defaultValue(),
        StreetMode.WALK,
        false,
        durationLimit,
        maxStopCount
      )
    );

    assertThat(sortedNearbyStops).hasSize(2);
    assertZeroDistanceStop(stopA, sortedNearbyStops.get(0));
    assertStopAtDistance(stopB, 100, sortedNearbyStops.get(1));
  }

  @Test
  void testDurationLimit() {
    // If we only allow walk for 101 seconds and speed is 1 m/s we should only be able to reach
    // one extra stop.
    var durationLimit = Duration.ofSeconds(101);
    var maxStopCount = 0;
    var routeRequest = RouteRequest.of()
      .withPreferences(b -> b.withWalk(w -> w.withSpeed(1.0)))
      .buildDefault();

    var finder = StreetNearbyStopFinder.of(linkingContextFactory).build();
    var sortedNearbyStops = sort(
      finder.findNearbyStops(
        stopA,
        routeRequest,
        StreetMode.WALK,
        false,
        durationLimit,
        maxStopCount
      )
    );

    assertThat(sortedNearbyStops).hasSize(2);
    assertZeroDistanceStop(stopA, sortedNearbyStops.get(0));
    assertStopAtDistance(stopB, 100, sortedNearbyStops.get(1));
  }

  @Test
  void testIgnoreStops() {
    var durationLimit = Duration.ofMinutes(10);
    var maxStopCount = 0;
    Set<FeedScopedId> ignore = Set.of(stopA.getId(), stopB.getId());
    var finder = StreetNearbyStopFinder.of(linkingContextFactory).withIgnoreStops(ignore).build();

    var sortedNearbyStops = sort(
      finder.findNearbyStops(
        Set.of(stopA),
        RouteRequest.defaultValue(),
        StreetMode.WALK,
        false,
        durationLimit,
        maxStopCount
      )
    );

    assertThat(sortedNearbyStops).hasSize(2);
    assertStopAtDistance(stopC, 200, sortedNearbyStops.get(0));
    assertStopAtDistance(stopD, 300, sortedNearbyStops.get(1));
  }

  @Test
  void testIgnoreStopsWithMaxStops() {
    var durationLimit = Duration.ofMinutes(10);
    var maxStopCount = 1;
    Set<FeedScopedId> ignore = Set.of(stopA.getId(), stopB.getId());
    var finder = StreetNearbyStopFinder.of(linkingContextFactory).withIgnoreStops(ignore).build();

    var sortedNearbyStops = sort(
      finder.findNearbyStops(
        Set.of(stopA),
        RouteRequest.defaultValue(),
        StreetMode.WALK,
        false,
        durationLimit,
        maxStopCount
      )
    );

    assertThat(sortedNearbyStops).hasSize(1);
    assertStopAtDistance(stopC, 200, sortedNearbyStops.get(0));
  }

  static List<NearbyStop> sort(Collection<NearbyStop> stops) {
    return stops
      .stream()
      .sorted(Comparator.comparing(x -> x.distance()))
      .toList();
  }

  /**
   * Verify that the nearby stop is zero distance and corresponds to the expected vertex
   */
  void assertZeroDistanceStop(TransitStopVertex expected, NearbyStop nearbyStop) {
    assertEquals(expected.getId(), nearbyStop.stopId());
    assertEquals(0, nearbyStop.distance());
    assertEquals(0, nearbyStop.edges().size());
    var lastState = nearbyStop.finalStates().getLast();
    assertEquals(expected, lastState.getVertex());
    assertNull(lastState.getBackState());
  }

  /**
   * Verify that the nearby stop is at a specific distance and corresponds to the expected vertex
   */
  void assertStopAtDistance(
    TransitStopVertex expected,
    double expectedDistance,
    NearbyStop nearbyStop
  ) {
    assertEquals(expected.getId(), nearbyStop.stopId());
    assertEquals(expectedDistance, nearbyStop.distance());
    var lastState = nearbyStop.finalStates().getLast();
    assertEquals(expected, lastState.getVertex());
    assertFalse(nearbyStop.edges().isEmpty());
    assertNotNull(lastState.getBackState());
  }

  private List<NearbyStop> simplify(List<NearbyStop> closestStops) {
    return closestStops
      .stream()
      .map(ns -> new NearbyStop(ns.stopId(), ns.distance(), List.of(), List.of()))
      .collect(Collectors.toList());
  }
}
