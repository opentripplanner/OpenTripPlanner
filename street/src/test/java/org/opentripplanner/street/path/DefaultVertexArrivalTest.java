package org.opentripplanner.street.path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.opentripplanner.core.model.basic.Cost;
import org.opentripplanner.street.api.request.StreetSearchRequest;
import org.opentripplanner.street.model.StreetMode;
import org.opentripplanner.street.model.StreetModelFactory;
import org.opentripplanner.street.model.edge.Edge;
import org.opentripplanner.street.model.edge.TestEdge;
import org.opentripplanner.street.search.state.State;
import org.opentripplanner.street.search.state.TestStateBuilder;

class DefaultVertexArrivalTest {

  private static final Instant START_TIME = Instant.parse("2007-12-03T10:15:30.00Z");

  @ParameterizedTest
  @ValueSource(booleans = { false, true })
  void cheapAccessorsReadTheState(boolean arriveBy) {
    var state = search(arriveBy);
    var subject = DefaultVertexArrival.of(state);

    assertEquals(arriveBy, subject.isArriveBy());
    assertEquals(Cost.costOfSeconds(25), subject.generalizedCost());
    assertEquals(Duration.ofSeconds(25), subject.duration());
  }

  @ParameterizedTest
  @ValueSource(booleans = { false, true })
  void toPathIsChronological(boolean arriveBy) {
    var edgesInSearchOrder = new ArrayList<Edge>();
    var state = search(arriveBy, edgesInSearchOrder);
    var subject = DefaultVertexArrival.of(state);

    var path = (DefaultStreetPath) subject.toPath();

    // An arriveBy search traverses the edges backward in time
    var chronologicalEdges = arriveBy ? edgesInSearchOrder.reversed() : edgesInSearchOrder;
    var edges = path.states().stream().skip(1).map(State::getBackEdge).toList();
    assertEquals(chronologicalEdges, edges);
    assertEquals(subject.duration(), path.duration());
    assertEquals(subject.generalizedCost(), path.generalizedCost());
  }

  @Test
  void generalizedCostOfAHugeWeightIsCapped() {
    var start = new State(StreetModelFactory.intersectionVertex(0, 0), request(false));
    var edge = TestEdge.of(start.getVertex(), StreetModelFactory.intersectionVertex(1, 1))
      .withWeight(1e12)
      .build();

    var subject = DefaultVertexArrival.of(edge.traverse(start)[0]);

    assertEquals(Integer.MAX_VALUE, subject.generalizedCost().toCentiSeconds());
  }

  /// The values read from the state are the same for a reversed and an unreversed state chain.
  /// This allows keeping the state of an arriveBy search in search order, and reversing it only
  /// when the path is built for an arrival which is actually used.
  @Test
  void valuesAreIdenticalForReversedAndUnreversedState() {
    var state = TestStateBuilder.ofWalking().streetEdge().streetEdge().streetEdge().build();

    var unreversed = DefaultVertexArrival.of(state);
    var reversed = DefaultVertexArrival.of(state.reverse());

    assertEquals(unreversed.duration(), reversed.duration());
    assertEquals(unreversed.generalizedCost(), reversed.generalizedCost());
    assertEquals(unreversed.containsOnlyWalkMode(), reversed.containsOnlyWalkMode());
  }

  @Test
  void isRentingVehicleFromStation() {
    var walking = TestStateBuilder.ofWalking().streetEdge().build();
    var renting = TestStateBuilder.ofCarRental().streetEdge().pickUpCarFromStation().build();

    assertFalse(DefaultVertexArrival.of(walking).isRentingVehicleFromStation());
    assertTrue(DefaultVertexArrival.of(renting).isRentingVehicleFromStation());
  }

  @Test
  void equalityIsTheIdentityOfTheState() {
    var state = search(false);

    assertEquals(DefaultVertexArrival.of(state), DefaultVertexArrival.of(state));
    assertNotEquals(DefaultVertexArrival.of(state), DefaultVertexArrival.of(search(false)));
  }

  /// A search over three edges. An arriveBy search traverses the edges backward in time, so each
  /// edge leads to the vertex the search is at.
  private static State search(boolean arriveBy) {
    return search(arriveBy, new ArrayList<>());
  }

  /// @param edgesInSearchOrder collects the traversed edges in the order of the search
  private static State search(boolean arriveBy, List<Edge> edgesInSearchOrder) {
    var state = new State(StreetModelFactory.intersectionVertex(0, 0), request(arriveBy));
    int[][] steps = { { 10, 10 }, { 5, 5 }, { 10, 10 } };
    for (int i = 0; i < steps.length; i++) {
      var current = state.getVertex();
      var next = StreetModelFactory.intersectionVertex(i + 1, i + 1);
      var step = steps[i];
      var edge = (arriveBy ? TestEdge.of(next, current) : TestEdge.of(current, next))
        .withDurationSeconds(step[0])
        .withWeight(step[0])
        .withDistanceMeters(step[1])
        .build();
      edgesInSearchOrder.add(edge);
      state = edge.traverse(state)[0];
    }
    return state;
  }

  private static StreetSearchRequest request(boolean arriveBy) {
    return StreetSearchRequest.of()
      .withStartTime(START_TIME)
      .withMode(StreetMode.WALK)
      .withArriveBy(arriveBy)
      .build();
  }
}
