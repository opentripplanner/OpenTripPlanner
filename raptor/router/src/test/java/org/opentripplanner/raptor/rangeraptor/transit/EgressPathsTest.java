package org.opentripplanner.raptor.rangeraptor.transit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.opentripplanner.core.testfixtures.hppc.HppcAsserts.assertThat;
import static org.opentripplanner.raptor._data.transit.TestAccessEgress.flex;
import static org.opentripplanner.raptor._data.transit.TestAccessEgress.flexAndWalk;
import static org.opentripplanner.raptor._data.transit.TestAccessEgress.walk;

import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.opentripplanner.raptor.api.model.RaptorAccessEgress;
import org.opentripplanner.raptor.api.request.RaptorProfile;
import org.opentripplanner.utils.time.DurationUtils;

class EgressPathsTest {

  private static final int STOP_A = 2;
  private static final int STOP_B = 3;
  private static final int STOP_C = 4;
  private static final int STOP_D = 5;
  private static final int STOP_E = 6;
  private static final int[] ALL_STOPS = new int[] { STOP_A, STOP_B, STOP_C, STOP_D, STOP_E };

  private static final int D1_m = DurationUtils.durationInSeconds("1m");
  private static final int D2_m = DurationUtils.durationInSeconds("2m");

  private final List<RaptorAccessEgress> egresses = List.of(
    // Simple, one egress
    walk(STOP_A, D1_m),
    // Duration, short is better
    flex(STOP_B, D1_m),
    flex(STOP_B, D2_m),
    // Reached on-board is better than on-street
    flex(STOP_C, D1_m),
    flexAndWalk(STOP_C, D1_m),
    // Number of rides, smallest is better
    flex(STOP_D, D1_m, 2),
    flex(STOP_D, D1_m, 3),
    // Opening Hours dominate each other (no check on overlapping)
    walk(STOP_E, D2_m),
    walk(STOP_E, D1_m).openingHours("10:00", "11:45"),
    walk(STOP_E, D1_m).openingHours("11:30", "12:30"),
    walk(STOP_E, D2_m).openingHours("14:00", "14:00")
  );

  private final EgressPaths subjectStd = EgressPaths.create(egresses, RaptorProfile.STANDARD);
  private final EgressPaths subjectMc = EgressPaths.create(egresses, RaptorProfile.MULTI_CRITERIA);

  @Test
  void byStopStandard() {
    var byStop = subjectStd.byStop();
    assertEquals("[Walk 1m C₁120 ~ 2]", byStop.get(STOP_A).toString());
    assertEquals("[Flex 1m C₁120 Rₙ1 ~ 3]", byStop.get(STOP_B).toString());
    assertEquals("[Flex 1m C₁120 Rₙ1 ~ 4]", byStop.get(STOP_C).toString());
    assertEquals("[Flex 1m C₁120 Rₙ2 ~ 5]", byStop.get(STOP_D).toString());
    assertEquals(
      "[Walk 2m C₁240 ~ 6, Walk 1m C₁120 Open(10:00 11:45) ~ 6, Walk 1m C₁120 Open(11:30 12:30) ~ 6]",
      byStop.get(STOP_E).toString()
    );
    // Verify no more stops (A, B, C, D, E)
    assertThat(byStop.keys()).contains(ALL_STOPS);
  }

  @Test
  void stops() {
    assertThat(subjectStd.stops()).contains(ALL_STOPS);
    assertThat(subjectMc.stops()).contains(ALL_STOPS);
  }

  @Test
  void listAll() {
    assertEquals(
      """
      Flex 1m C₁120 Rₙ1 ~ 3
      Flex 1m C₁120 Rₙ1 ~ 4
      Flex 1m C₁120 Rₙ2 ~ 5
      Walk 1m C₁120 Open(10:00 11:45) ~ 6
      Walk 1m C₁120 Open(11:30 12:30) ~ 6
      Walk 1m C₁120 ~ 2
      Walk 2m C₁240 ~ 6
      """.strip(),
      subjectStd.listAll().stream().map(Object::toString).sorted().collect(Collectors.joining("\n"))
    );

    assertEquals(
      """
      Flex 1m C₁120 Rₙ1 ~ 3
      Flex 1m C₁120 Rₙ1 ~ 4
      Flex 1m C₁120 Rₙ2 ~ 5
      Walk 1m C₁120 Open(10:00 11:45) ~ 6
      Walk 1m C₁120 Open(11:30 12:30) ~ 6
      Walk 1m C₁120 ~ 2
      Walk 2m C₁240 ~ 6
      """.strip(),
      subjectMc.listAll().stream().map(Object::toString).sorted().collect(Collectors.joining("\n"))
    );
  }

  /**
   * An egress through a via location is used in another segment of the search than an egress
   * without, so the faster one without must not remove it, not even when both have a time penalty.
   */
  @Test
  void egressWithTimePenaltyKeepsTheViaLocationsVisited() {
    var withoutVia = walk(STOP_A, D1_m).withTimePenalty(D1_m);
    var throughVia = walk(STOP_A, D2_m).withTimePenalty(D1_m).withViaLocationsVisited(1);

    var subject = EgressPaths.create(List.of(withoutVia, throughVia), RaptorProfile.STANDARD);

    assertEquals(List.of(D1_m), durations(subject.filterOnSegment(0)));
    assertEquals(List.of(D2_m), durations(subject.filterOnSegment(1)));
  }

  @Test
  void walkToDestinationEgressStops() {
    assertThat(subjectStd.egressesWitchStartByWalking()).contains(STOP_A, STOP_E);
    assertThat(subjectMc.egressesWitchStartByWalking()).contains(STOP_A, STOP_E);
  }

  @Test
  void rideToDestinationEgressStops() {
    int[] expected = { STOP_B, STOP_C, STOP_D };
    assertThat(subjectStd.egressesWitchStartByARide()).contains(expected);
    assertThat(subjectMc.egressesWitchStartByARide()).contains(expected);
  }

  /** The durations of the egress paths, without the time penalty. */
  private static List<Integer> durations(EgressPaths paths) {
    return paths
      .listAll()
      .stream()
      .map(it -> it.durationInSeconds() - it.timePenalty())
      .toList();
  }
}
