package org.opentripplanner.place.nearbystopfinder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.framework.application.OTPFeature;
import org.opentripplanner.place.api.NearbyStop;
import org.opentripplanner.street.api.request.StreetSearchRequest;
import org.opentripplanner.street.model.StreetMode;
import org.opentripplanner.street.model.StreetModelForTest;
import org.opentripplanner.street.model.StreetTraversalPermission;
import org.opentripplanner.street.search.state.State;
import org.opentripplanner.street.search.state.TestStateBuilder;
import org.opentripplanner.transit.model.TransitTestEnvironment;
import org.opentripplanner.transit.model.TransitTestEnvironmentBuilder;
import org.opentripplanner.transit.model.site.RegularStop;

class NearbyStopFinderVisitorTest {

  private static final TransitTestEnvironmentBuilder ENV = TransitTestEnvironment.of();
  static final RegularStop STOP = ENV.stop("stop-1");
  static final FeedScopedId AREA_STOP_ID = new FeedScopedId("A", "area-1");

  @Test
  void collectsTransitStops() {
    var visitor = new NearbyStopFinderVisitor(Set.of(), Set.of(), false, StreetMode.WALK);

    var state = TestStateBuilder.ofWalking().streetEdge().stop(STOP).build();
    visitor.visitVertex(state);

    var expected = NearbyStop.nearbyStopForState(state, STOP.getId());
    assertEquals(List.of(expected), visitor.transitStopsFound());
  }

  @ParameterizedTest
  @EnumSource(
    names = {
      "NOT_SET",
      "WALK",
      "BIKE",
      "CAR",
      "BIKE_TO_PARK",
      "CAR_TO_PARK",
      "CARPOOL",
      "FLEXIBLE",
    }
  )
  void collectsEachTransitStopOnlyOnce(StreetMode mode) {
    var visitor = new NearbyStopFinderVisitor(Set.of(), Set.of(), false, mode);

    // States on different "planes" do not dominate each other, so the same stop can be visited
    // more than once. The first one visited has the lowest weight and should be kept.
    var first = TestStateBuilder.ofWalking().streetEdge("short", 10).stop(STOP).build();
    var second = TestStateBuilder.ofWalking().streetEdge("long", 100).stop(STOP).build();
    visitor.visitVertex(first);
    visitor.visitVertex(second);

    var expected = NearbyStop.nearbyStopForState(first, STOP.getId());
    assertEquals(List.of(expected), visitor.transitStopsFound());
  }

  @ParameterizedTest
  @EnumSource(
    mode = EnumSource.Mode.EXCLUDE,
    names = {
      "NOT_SET",
      "WALK",
      "BIKE",
      "CAR",
      "BIKE_TO_PARK",
      "CAR_TO_PARK",
      "CARPOOL",
      "FLEXIBLE",
    }
  )
  void collectsTransitStopMoreThanOnceForRentalAndPickup(StreetMode mode) {
    var visitor = new NearbyStopFinderVisitor(Set.of(), Set.of(), false, mode);

    // For these modes, e.g. a walk-only and a rental path to the same stop are different options
    var first = TestStateBuilder.ofWalking().streetEdge("short", 10).stop(STOP).build();
    var second = TestStateBuilder.ofWalking().streetEdge("long", 100).stop(STOP).build();
    visitor.visitVertex(first);
    visitor.visitVertex(second);

    assertEquals(
      List.of(
        NearbyStop.nearbyStopForState(first, STOP.getId()),
        NearbyStop.nearbyStopForState(second, STOP.getId())
      ),
      visitor.transitStopsFound()
    );
  }

  @Test
  void skipsOriginVertices() {
    var state = TestStateBuilder.ofWalking().streetEdge().stop(STOP).build();
    var originVertices = Set.of(state.getVertex());
    var visitor = new NearbyStopFinderVisitor(originVertices, Set.of(), false, StreetMode.WALK);

    visitor.visitVertex(state);

    assertTrue(visitor.transitStopsFound().isEmpty());
  }

  @Test
  void skipsIgnoreStops() {
    var state = TestStateBuilder.ofWalking().streetEdge().stop(STOP).build();
    var ignoreStops = Set.of(STOP.getId());
    var visitor = new NearbyStopFinderVisitor(Set.of(), ignoreStops, false, StreetMode.WALK);

    visitor.visitVertex(state);

    assertTrue(visitor.transitStopsFound().isEmpty());
  }

  @Test
  void skipsNonTransitVertices() {
    var visitor = new NearbyStopFinderVisitor(Set.of(), Set.of(), false, StreetMode.WALK);

    // State at a regular intersection, not a transit stop
    var state = TestStateBuilder.ofWalking().streetEdge().build();
    visitor.visitVertex(state);

    assertTrue(visitor.transitStopsFound().isEmpty());
  }

  @Test
  void collectsAreaStopsWhenFlexEnabled() {
    OTPFeature.FlexRouting.testOn(() -> {
      var vertex = StreetModelForTest.intersectionVertex(10, 10);
      var other = StreetModelForTest.intersectionVertex(10.1, 10.1);
      StreetModelForTest.streetEdge(vertex, other, StreetTraversalPermission.CAR);
      vertex.addAreaStops(Set.of(AREA_STOP_ID));

      var state = new State(vertex, StreetSearchRequest.of().withStartTime(Instant.EPOCH).build());
      var visitor = new NearbyStopFinderVisitor(Set.of(), Set.of(), false, StreetMode.WALK);
      visitor.visitVertex(state);

      assertEquals(1, visitor.statesForAreaStopIds().size());
      assertEquals(
        "[A:area-1=State{time: 1970-01-01T00:00:00Z, weight: 0.0, vertex: {10.0_10.0 lat,lng=10.0,10.0}}]",
        visitor.statesForAreaStopIds().toString()
      );
    });
  }

  @Test
  void doesNotCollectAreaStopsWithoutCarPermission() {
    OTPFeature.FlexRouting.testOn(() -> {
      var vertex = StreetModelForTest.intersectionVertex(20, 20);
      var other = StreetModelForTest.intersectionVertex(20.1, 20.1);
      StreetModelForTest.streetEdge(vertex, other, StreetTraversalPermission.PEDESTRIAN);
      vertex.addAreaStops(Set.of(AREA_STOP_ID));

      var state = new State(vertex, StreetSearchRequest.of().withStartTime(Instant.EPOCH).build());
      var visitor = new NearbyStopFinderVisitor(Set.of(), Set.of(), false, StreetMode.WALK);
      visitor.visitVertex(state);

      assertTrue(visitor.statesForAreaStopIds().isEmpty());
    });
  }

  @Test
  void collectsAreaStopsInReverseDirection() {
    OTPFeature.FlexRouting.testOn(() -> {
      var vertex = StreetModelForTest.intersectionVertex(30, 30);
      var other = StreetModelForTest.intersectionVertex(30.1, 30.1);
      // Create incoming CAR edge: other -> vertex
      StreetModelForTest.streetEdge(other, vertex, StreetTraversalPermission.CAR);
      vertex.addAreaStops(Set.of(AREA_STOP_ID));

      var state = new State(vertex, StreetSearchRequest.of().withStartTime(Instant.EPOCH).build());
      var visitor = new NearbyStopFinderVisitor(Set.of(), Set.of(), true, StreetMode.WALK);
      visitor.visitVertex(state);

      assertEquals(1, visitor.statesForAreaStopIds().size());
      assertEquals(
        "[A:area-1=State{time: 1970-01-01T00:00:00Z, weight: 0.0, vertex: {30.0_30.0 lat,lng=30.0,30.0}}]",
        visitor.statesForAreaStopIds().toString()
      );
    });
  }
}
