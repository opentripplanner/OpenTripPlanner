package org.opentripplanner.transit.api.request;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class StopCallsRequestTest {

  private static final Instant NOON = Instant.parse("2024-05-08T12:00:00Z");

  @Test
  void endTimeMustNotBeBeforeStartTime() {
    var request = StopCallsRequest.of(List.of(), NOON, NOON.minusSeconds(1));

    assertThrows(IllegalArgumentException.class, request::build);
  }

  @Test
  void emptyTimeWindowIsAllowed() {
    assertDoesNotThrow(() -> StopCallsRequest.of(List.of(), NOON, NOON).build());
  }

  @Test
  void numberOfCallsMustNotBeNegative() {
    var request = StopCallsRequest.of(List.of(), NOON, NOON).withNumberOfCalls(-1);

    assertThrows(IllegalArgumentException.class, request::build);
  }
}
