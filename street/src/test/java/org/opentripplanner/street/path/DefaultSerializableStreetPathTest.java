package org.opentripplanner.street.path;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.opentripplanner.street.api.path.SerializableStreetPath;
import org.opentripplanner.street.api.path.StreetPath;
import org.opentripplanner.street.api.request.StreetSearchRequest;
import org.opentripplanner.street.model.StreetMode;
import org.opentripplanner.street.search.state.TestStateBuilder;

class DefaultSerializableStreetPathTest {

  private static final Instant START_TIME = Instant.parse("2007-12-03T10:15:30.00Z");
  private static final Instant LATER = START_TIME.plus(Duration.ofHours(1));

  private final DefaultStreetPath path = StreetPathForTest.path(
    TestStateBuilder.ofWalking()
      .testEdge(b -> b.withDurationSeconds(10).withDistanceMeters(15))
      .testEdge(b -> b.withDurationSeconds(20).withDistanceMeters(25))
      .build()
  );

  private final DefaultSerializableStreetPath subject =
    (DefaultSerializableStreetPath) path.toSerializable();

  @Test
  void storesOnlyTheEdges() {
    assertThat(subject.edges()).isEqualTo(path.edges());
    assertThat(subject.fromVertex()).isEqualTo(path.fromVertex());
    assertThat(subject.toVertex()).isEqualTo(path.toVertex());
    assertThat(subject.distance()).isEqualTo(40.0);
    assertThat(subject.isEmpty()).isFalse();
  }

  @Test
  void reTraverseReconstitutesTheFullPath() {
    var request = StreetSearchRequest.of().withStartTime(LATER).withMode(StreetMode.WALK).build();

    var reTraversed = (DefaultStreetPath) subject.reTraverse(request).orElseThrow();

    assertThat(reTraversed.edges()).isEqualTo(path.edges());
    assertThat(reTraversed.states()).hasSize(3);
    assertThat(reTraversed.startTime()).isEqualTo(LATER);
    assertThat(reTraversed.duration()).isEqualTo(Duration.ofSeconds(30));
    assertThat(reTraversed.toSerializable()).isEqualTo(subject);
  }

  @Test
  void aPathWithoutEdgesReTraversesToTheEmptyPath() {
    var empty = new DefaultSerializableStreetPath(List.of());

    assertThat(empty.isEmpty()).isTrue();
    assertThat(empty.distance()).isEqualTo(0.0);
    assertThat(empty.reTraverse(StreetSearchRequest.of().build())).hasValue(StreetPath.EMPTY);
    assertThrows(UnsupportedOperationException.class, empty::fromVertex);
  }

  @Test
  void aStraightLineHasADistanceButNoEdges() {
    var straightLine = SerializableStreetPath.straightLine(500);

    assertThat(straightLine.isEmpty()).isTrue();
    assertThat(straightLine.distance()).isEqualTo(500.0);
    assertThat(straightLine.geometry().isEmpty()).isTrue();
    assertThat(straightLine.reTraverse(StreetSearchRequest.of().build())).hasValue(
      StreetPath.EMPTY
    );
    assertThat(straightLine).isEqualTo(SerializableStreetPath.straightLine(500));
  }
}
