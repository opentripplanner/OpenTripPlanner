package org.opentripplanner.street.path;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.opentripplanner.street.api.path.StreetPath;
import org.opentripplanner.street.api.path.VertexArrival;
import org.opentripplanner.street.api.request.StreetSearchRequest;
import org.opentripplanner.street.model.StreetMode;
import org.opentripplanner.street.search.state.TestStateBuilder;
import org.opentripplanner.street.service.streetdetails.NoopStreetDetailsService;

class CompositeStreetPathTest {

  private static final Instant START_TIME = Instant.parse("2007-12-03T10:15:30.00Z");

  private static final DefaultVertexArrival FIRST = DefaultVertexArrival.of(
    startState().streetEdge().streetEdge().build()
  );
  private static final VertexArrival SECOND = FIRST.continueSearchAfter(
    Duration.ofSeconds(60),
    DefaultVertexArrival.of(startState().streetEdge().build())
  ).orElseThrow();

  private static final StreetPath SUBJECT = StreetPath.concat(FIRST, SECOND);

  @Test
  void times() {
    assertEquals(FIRST.startTime(), SUBJECT.startTime());
    assertEquals(SECOND.endTime(), SUBJECT.endTime());
    assertEquals(FIRST.duration().plusSeconds(60).plus(SECOND.duration()), SUBJECT.duration());
  }

  @Test
  void waitingDurationIsTheGapsBetweenTheParts() {
    assertEquals(Duration.ofSeconds(60), SUBJECT.waitingDuration());
    assertEquals(
      Duration.ofSeconds(60),
      StreetPath.concat(SUBJECT.toVertexArrival()).waitingDuration()
    );
  }

  @Test
  void generalizedCost() {
    assertEquals(FIRST.generalizedCost().plus(SECOND.generalizedCost()), SUBJECT.generalizedCost());
  }

  @Test
  void traversalDistance() {
    assertEquals(
      FIRST.traversalDistance() + SECOND.traversalDistance(),
      SUBJECT.traversalDistance(),
      1e-9
    );
  }

  @Test
  void vertices() {
    assertEquals(FIRST.toPath().fromVertex(), SUBJECT.fromVertex());
    assertEquals(SECOND.toPath().toVertex(), SUBJECT.toVertex());
    assertFalse(SUBJECT.isEmpty());
  }

  @Test
  void legs() {
    var legs = SUBJECT.computeLegs(0, new NoopStreetDetailsService());

    assertThat(legs).hasSize(2);
    assertEquals(
      FIRST.toPath().computeLegs(0, new NoopStreetDetailsService()).getFirst().startTime(),
      legs.get(0).startTime()
    );
    assertEquals(
      SECOND.toPath().computeLegs(0, new NoopStreetDetailsService()).getFirst().startTime(),
      legs.get(1).startTime()
    );
  }

  @Test
  void modes() {
    assertThat(SUBJECT.containsOnlyWalkMode()).isTrue();
    assertThat(SUBJECT.containsModeCar()).isFalse();
  }

  private static TestStateBuilder startState() {
    var request = StreetSearchRequest.of()
      .withStartTime(START_TIME)
      .withMode(StreetMode.WALK)
      .build();
    return TestStateBuilder.of(request);
  }
}
