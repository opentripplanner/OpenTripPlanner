package org.opentripplanner.street.path;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.locationtech.jts.geom.Coordinate;
import org.opentripplanner.core.model.basic.Cost;
import org.opentripplanner.street.api.path.SerializableStreetPath;
import org.opentripplanner.street.service.streetdetails.NoopStreetDetailsService;

class StraightLineStreetPathTest {

  private static final Instant TIME = Instant.parse("2026-12-23T12:00:00Z");
  private static final Coordinate FROM = new Coordinate(19, 47.5);
  private static final Coordinate TO = new Coordinate(19, 47.51);

  @Test
  void departAt() {
    var path = StraightLineStreetPath.departAt(TIME, FROM, TO, 101, 2, 3);

    assertThat(path.traversalDistance()).isEqualTo(101.0);
    // 50.5 seconds, rounded up
    assertThat(path.duration()).isEqualTo(Duration.ofSeconds(51));
    assertThat(path.generalizedCost()).isEqualTo(Cost.costOfSeconds(151.5));
    assertThat(path.startTime()).isEqualTo(TIME);
    assertThat(path.endTime()).isEqualTo(TIME.plusSeconds(51));
    assertThat(path.geometry().getCoordinates()).asList().containsExactly(FROM, TO).inOrder();
  }

  @Test
  void arriveBy() {
    var path = StraightLineStreetPath.arriveBy(TIME, FROM, TO, 101, 2, 3);

    assertThat(path.startTime()).isEqualTo(TIME.minusSeconds(51));
    assertThat(path.endTime()).isEqualTo(TIME);
  }

  @Test
  void doesNotFollowTheStreetNetwork() {
    var path = StraightLineStreetPath.departAt(TIME, FROM, TO, 101, 2, 3);

    assertThat(path.isEmpty()).isTrue();
    assertThat(path.computeLegs(0, new NoopStreetDetailsService())).isEmpty();
    assertThrows(UnsupportedOperationException.class, path::fromVertex);
    assertThrows(UnsupportedOperationException.class, path::toVertex);
  }

  @Test
  void arrivalConvertsBackToThePath() {
    var path = StraightLineStreetPath.departAt(TIME, FROM, TO, 101, 2, 3);
    var arrival = path.toVertexArrival();

    assertThat(arrival.toPath()).isSameInstanceAs(path);
    assertThat(arrival.toSerializable()).isEqualTo(SerializableStreetPath.straightLine(101));
  }
}
