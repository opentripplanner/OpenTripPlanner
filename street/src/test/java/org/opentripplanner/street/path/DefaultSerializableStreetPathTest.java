package org.opentripplanner.street.path;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.opentripplanner.street.model.StreetModelFactory.intersectionVertex;
import static org.opentripplanner.street.model.StreetModelFactory.streetEdge;
import static org.opentripplanner.street.model.StreetModelFactory.transitStopVertex;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.opentripplanner.core.model.accessibility.Accessibility;
import org.opentripplanner.street.api.path.SerializableStreetPath;
import org.opentripplanner.street.api.path.StreetPath;
import org.opentripplanner.street.api.request.StreetSearchRequest;
import org.opentripplanner.street.model.StreetMode;
import org.opentripplanner.street.model.StreetTraversalPermission;
import org.opentripplanner.street.model.edge.ElevatorHopEdge;
import org.opentripplanner.street.model.edge.StreetTransitStopLink;
import org.opentripplanner.street.model.vertex.StreetVertex;
import org.opentripplanner.street.model.vertex.Vertex;
import org.opentripplanner.street.search.state.TestStateBuilder;
import org.opentripplanner.street.service.streetdetails.NoopStreetDetailsService;

class DefaultSerializableStreetPathTest {

  private static final Instant START_TIME = Instant.parse("2007-12-03T10:15:30.00Z");
  private static final Instant LATER = START_TIME.plus(Duration.ofHours(1));

  private final StreetVertex A = intersectionVertex("A", 0, 0);
  private final StreetVertex B = intersectionVertex("B", 0, 0.001);
  private final StreetVertex C = intersectionVertex("C", 0, 0.002);

  private final DefaultStreetPath path = TestStreetPath.path(
    TestStateBuilder.ofWalking()
      .testEdge(b -> b.withDurationSeconds(10).withDistanceMeters(15))
      .testEdge(b -> b.withDurationSeconds(20).withDistanceMeters(25))
      .build()
  );

  private final DefaultSerializableStreetPath subject =
    (DefaultSerializableStreetPath) path.toSerializable();

  @Test
  void storesOnlyTheEdges() {
    assertThat(subject.fromVertex()).isEqualTo(path.fromVertex());
    assertThat(subject.toVertex()).isEqualTo(path.toVertex());
    assertThat(subject.distance()).isEqualTo(40.0);
    assertThat(subject.isEmpty()).isFalse();
  }

  @Test
  void reTraverseReconstitutesTheFullPath() {
    var request = StreetSearchRequest.of().withStartTime(LATER).withMode(StreetMode.WALK).build();

    var reTraversed = (DefaultStreetPath) subject.reTraverse(request).orElseThrow();

    assertThat(reTraversed.listStates()).hasSize(3);
    assertThat(reTraversed.startTime()).isEqualTo(LATER);
    assertThat(reTraversed.duration()).isEqualTo(Duration.ofSeconds(30));
    assertThat(reTraversed.toSerializable()).isEqualTo(subject);
  }

  @Test
  void canNotReTraverseAnEdgeWithoutPermission() {
    var path = new DefaultSerializableStreetPath(
      List.of(streetEdge(A, B), streetEdge(B, C, StreetTraversalPermission.CAR))
    );

    assertThat(path.reTraverse(StreetSearchRequest.of().build())).isEmpty();
  }

  @Test
  void canNotReTraverseAnElevatorOutOfService() {
    var elevator = elevator(B, C, "e1");
    var path = new DefaultSerializableStreetPath(List.of(streetEdge(A, B), elevator));
    var request = StreetSearchRequest.of().build();
    assertThat(path.reTraverse(request)).isPresent();

    elevator.setOutOfService(true);

    assertThat(path.reTraverse(request)).isEmpty();
  }

  /// This is the path between two stops linked to the same vertex.
  @Test
  void aPathOfLinksReTraversesToAPathWithoutLegs() {
    var stop1 = transitStopVertex(1, A.getCoordinate());
    var stop2 = transitStopVertex(2, A.getCoordinate());
    var path = new DefaultSerializableStreetPath(
      List.of(
        StreetTransitStopLink.createStreetTransitStopLink(stop1, A),
        StreetTransitStopLink.createStreetTransitStopLink(A, stop2)
      )
    );

    var reTraversed = path.reTraverse(StreetSearchRequest.of().build()).orElseThrow();

    assertThat(path.isEmpty()).isFalse();
    assertThat(reTraversed.computeLegs(0, new NoopStreetDetailsService())).isEmpty();
  }

  @Test
  void theClosableFacilitiesAreTheElevatorsWithAnId() {
    var path = new DefaultSerializableStreetPath(
      List.of(
        streetEdge(A, B),
        elevator(B, C, "e1"),
        elevator(C, B, "e1"),
        elevator(B, A, "e2"),
        elevator(A, C, null)
      )
    );

    assertThat(path.closableFacilities()).containsExactly("e1", "e2");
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

  private static ElevatorHopEdge elevator(Vertex from, Vertex to, @Nullable String id) {
    ElevatorHopEdge.bidirectional(
      from,
      to,
      StreetTraversalPermission.ALL,
      Accessibility.POSSIBLE,
      1,
      -1,
      id
    );
    return from
      .getOutgoing()
      .stream()
      .filter(ElevatorHopEdge.class::isInstance)
      .map(ElevatorHopEdge.class::cast)
      .filter(e -> e.getToVertex() == to && e.id().equals(Optional.ofNullable(id)))
      .findFirst()
      .orElseThrow();
  }
}
