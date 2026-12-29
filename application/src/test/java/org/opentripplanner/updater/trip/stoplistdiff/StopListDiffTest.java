package org.opentripplanner.updater.trip.stoplistdiff;

import static com.google.common.truth.Truth.assertThat;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.opentripplanner.transit.model._data.TransitRepositoryForTest;
import org.opentripplanner.transit.model.site.RegularStop;
import org.opentripplanner.transit.model.site.Station;
import org.opentripplanner.updater.trip.stoplistdiff.StopListDiffEntry.Added;
import org.opentripplanner.updater.trip.stoplistdiff.StopListDiffEntry.Kept;
import org.opentripplanner.updater.trip.stoplistdiff.StopListDiffEntry.Removed;

class StopListDiffTest {

  private static final TransitRepositoryForTest TEST_MODEL = TransitRepositoryForTest.of();
  private static final Station STATION_X = TEST_MODEL.station("X").build();

  private static final RegularStop A = TEST_MODEL.stop("A").build();
  private static final RegularStop B = TEST_MODEL.stop("B").build();
  private static final RegularStop C = TEST_MODEL.stop("C").build();
  private static final RegularStop D = TEST_MODEL.stop("D").build();
  private static final RegularStop E = TEST_MODEL.stop("E").build();
  private static final RegularStop X_1 = TEST_MODEL.stop("X_1")
    .withParentStation(STATION_X)
    .build();
  private static final RegularStop X_2 = TEST_MODEL.stop("X_2")
    .withParentStation(STATION_X)
    .build();

  @Test
  void replacedStopInTheMiddle() {
    assertThat(StopListDiff.diff(comparands(A, B, C), comparands(A, D, C)))
      .containsExactly(new Kept(0, 0), new Removed(1), new Added(1), new Kept(2, 2))
      .inOrder();
  }

  @Test
  void identical() {
    assertThat(StopListDiff.diff(comparands(A, B, C), comparands(A, B, C)))
      .containsExactly(new Kept(0, 0), new Kept(1, 1), new Kept(2, 2))
      .inOrder();
  }

  @Test
  void addedAndRemovedAtTheEnds() {
    assertThat(StopListDiff.diff(comparands(A, B, C), comparands(D, A, B)))
      .containsExactly(new Added(0), new Kept(0, 1), new Kept(1, 2), new Removed(2))
      .inOrder();
  }

  @Test
  void nothingInCommon() {
    assertThat(StopListDiff.diff(comparands(A, B), comparands(C, D)))
      .containsExactly(new Removed(0), new Removed(1), new Added(0), new Added(1))
      .inOrder();
  }

  @Test
  void emptyLists() {
    assertThat(StopListDiff.diff(List.of(), comparands(A)))
      .containsExactly(new Added(0))
      .inOrder();
    assertThat(StopListDiff.diff(comparands(A), List.of()))
      .containsExactly(new Removed(0))
      .inOrder();
    assertThat(StopListDiff.diff(List.of(), List.of())).containsExactly().inOrder();
  }

  @Test
  void loopTrip() {
    assertThat(StopListDiff.diff(comparands(A, B, A), comparands(A, C, A)))
      .containsExactly(new Kept(0, 0), new Removed(1), new Added(1), new Kept(2, 2))
      .inOrder();
  }

  @Test
  void repeatedStopWithoutTimesMatchesEarliestOccurrence() {
    assertThat(StopListDiff.diff(comparands(A, B, C, B, D), comparands(A, B, D)))
      .containsExactly(
        new Kept(0, 0),
        new Kept(1, 1),
        new Removed(2),
        new Removed(3),
        new Kept(4, 2)
      )
      .inOrder();
  }

  @Test
  void repeatedStopIsResolvedByTime() {
    var original = List.of(
      new StopListDiffComparand(A, 100L, null),
      new StopListDiffComparand(B, 200L, null),
      new StopListDiffComparand(C, 300L, null),
      new StopListDiffComparand(B, 400L, null),
      new StopListDiffComparand(D, 500L, null)
    );
    // The replacement B is scheduled close to the second B of the original trip
    var replacement = List.of(
      new StopListDiffComparand(A, 100L, null),
      new StopListDiffComparand(B, 410L, null),
      new StopListDiffComparand(D, 500L, null)
    );

    assertThat(StopListDiff.diff(original, replacement))
      .containsExactly(
        new Kept(0, 0),
        new Removed(1),
        new Removed(2),
        new Kept(3, 1),
        new Kept(4, 2)
      )
      .inOrder();
  }

  @Test
  void timeDoesNotReduceTheNumberOfKeptStops() {
    // Matching the far away B keeps C as well, which is preferred over a close time match
    var original = List.of(
      new StopListDiffComparand(B, 100L, null),
      new StopListDiffComparand(C, 200L, null),
      new StopListDiffComparand(B, 300L, null)
    );
    var replacement = List.of(
      new StopListDiffComparand(B, 290L, null),
      new StopListDiffComparand(C, 300L, null)
    );

    assertThat(StopListDiff.diff(original, replacement))
      .containsExactly(new Kept(0, 0), new Kept(1, 1), new Removed(2))
      .inOrder();
  }

  @Test
  void platformChangeWithinStationIsKept() {
    assertThat(StopListDiff.diff(comparands(A, X_1, C), comparands(A, X_2, C)))
      .containsExactly(new Kept(0, 0), new Kept(1, 1), new Kept(2, 2))
      .inOrder();
  }

  @Test
  void stopsWithoutStationAreNotMatchedByStation() {
    assertThat(StopListDiff.diff(comparands(A), comparands(B)))
      .containsExactly(new Removed(0), new Added(0))
      .inOrder();
  }

  @Test
  void removedAndAddedStopsAreOrderedByArrival() {
    var original = List.of(
      new StopListDiffComparand(A, 0L, null),
      new StopListDiffComparand(B, 100L, null),
      new StopListDiffComparand(C, 300L, null),
      new StopListDiffComparand(E, 500L, null)
    );
    var replacement = List.of(
      new StopListDiffComparand(A, 0L, null),
      new StopListDiffComparand(D, 200L, null),
      new StopListDiffComparand(E, 500L, null)
    );

    assertThat(StopListDiff.diff(original, replacement))
      .containsExactly(new Kept(0, 0), new Removed(1), new Added(1), new Removed(2), new Kept(3, 2))
      .inOrder();
  }

  @Test
  void removedStopsGoFirstOnEqualOrMissingTimes() {
    var original = List.of(
      new StopListDiffComparand(A, 0L, null),
      new StopListDiffComparand(B, 100L, null),
      new StopListDiffComparand(E, 500L, null)
    );
    var replacementSameTime = List.of(
      new StopListDiffComparand(A, 0L, null),
      new StopListDiffComparand(D, 100L, null),
      new StopListDiffComparand(E, 500L, null)
    );
    var replacementNoTime = List.of(
      new StopListDiffComparand(A, 0L, null),
      new StopListDiffComparand(D, null, null),
      new StopListDiffComparand(E, 500L, null)
    );
    var expected = List.of(new Kept(0, 0), new Removed(1), new Added(1), new Kept(2, 2));

    assertThat(StopListDiff.diff(original, replacementSameTime))
      .containsExactlyElementsIn(expected)
      .inOrder();
    assertThat(StopListDiff.diff(original, replacementNoTime))
      .containsExactlyElementsIn(expected)
      .inOrder();
  }

  @Test
  void departureOnlyStopIsComparedWithScheduledDeparture() {
    // The first B has a long dwell. Comparing the departure-only replacement B with the scheduled
    // arrivals would match the second B (|100 - 410| > |700 - 410|).
    var original = List.of(
      new StopListDiffComparand(B, 100L, 400L),
      new StopListDiffComparand(C, 500L, 500L),
      new StopListDiffComparand(B, 700L, 700L)
    );
    var replacement = List.of(new StopListDiffComparand(B, null, 410L));

    assertThat(StopListDiff.diff(original, replacement))
      .containsExactly(new Kept(0, 0), new Removed(1), new Removed(2))
      .inOrder();
  }

  @Test
  void arrivalIsPreferredOverDeparture() {
    // The departure is closer to the first B, but the arrival is compared when both have one
    var original = List.of(
      new StopListDiffComparand(B, 100L, 400L),
      new StopListDiffComparand(C, 500L, 500L),
      new StopListDiffComparand(B, 700L, 700L)
    );
    var replacement = List.of(new StopListDiffComparand(B, 690L, 410L));

    assertThat(StopListDiff.diff(original, replacement))
      .containsExactly(new Removed(0), new Removed(1), new Kept(2, 0))
      .inOrder();
  }

  @Test
  void noTimeOfTheSameKindCountsAsNoTime() {
    var original = List.of(
      new StopListDiffComparand(B, 100L, null),
      new StopListDiffComparand(C, null, null),
      new StopListDiffComparand(B, 700L, null)
    );
    var replacement = List.of(new StopListDiffComparand(B, null, 700L));

    assertThat(StopListDiff.diff(original, replacement))
      .containsExactly(new Kept(0, 0), new Removed(1), new Removed(2))
      .inOrder();
  }

  @Test
  void removedAndAddedStopsAreOrderedByDeparture() {
    var original = List.of(
      new StopListDiffComparand(A, 0L, null),
      new StopListDiffComparand(B, null, 100L),
      new StopListDiffComparand(E, 500L, null)
    );
    var replacement = List.of(
      new StopListDiffComparand(A, 0L, null),
      new StopListDiffComparand(D, null, 50L),
      new StopListDiffComparand(E, 500L, null)
    );

    assertThat(StopListDiff.diff(original, replacement))
      .containsExactly(new Kept(0, 0), new Added(1), new Removed(1), new Kept(2, 2))
      .inOrder();
  }

  private static List<StopListDiffComparand> comparands(RegularStop... stops) {
    return Arrays.stream(stops)
      .map(s -> new StopListDiffComparand(s, null, null))
      .toList();
  }
}
