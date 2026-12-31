package org.opentripplanner.raptor.moduletests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.opentripplanner.raptor._data.api.PathUtils.pathsToStringDetailed;
import static org.opentripplanner.raptor._data.transit.TestTransfer.transfer;
import static org.opentripplanner.raptor.api.request.via.RaptorViaLocation.viaVisit;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.opentripplanner.raptor.RaptorService;
import org.opentripplanner.raptor._data.RaptorTestConstants;
import org.opentripplanner.raptor._data.transit.TestTransitData;
import org.opentripplanner.raptor._data.transit.TestTripSchedule;
import org.opentripplanner.raptor.api.request.RaptorProfile;
import org.opentripplanner.raptor.api.request.RaptorRequestBuilder;
import org.opentripplanner.raptor.configure.RaptorTestFactory;

/**
 * FEATURE UNDER TEST
 * <p>
 * The traveler stays at a via-visit location for its minimum wait time. The search does not add
 * a wait cost for it, so the path must not do so either, wherever the wait is in the path. The
 * time is spent at the via location, before the journey continues with a walk, a ride or the
 * egress.
 */
class J12_ViaVisitMinWaitIsNotCostedTest implements RaptorTestConstants {

  private static final Duration WAIT_TIME = Duration.ofMinutes(2);

  private final TestTransitData data = new TestTransitData();
  private final RaptorService<TestTripSchedule> raptorService = RaptorTestFactory.raptorService();

  @Test
  void theWaitTimeAfterARideIsSpentBeforeTheWalk() {
    data
      .access("Walk 1m ~ A")
      .withTimetables(
        """
        -- R1
        A     B
        0:05  0:08
        -- R2
                    C     D
                    0:10  0:15
                    0:12  0:17
        """
      )
      .withTransfer(STOP_B, transfer(STOP_C, D1_m))
      .egress("D ~ Walk 1m");

    var request = requestBuilder()
      .searchParams()
      .addViaLocation(viaVisit("B", WAIT_TIME).addStop(STOP_B).build())
      .build();

    // The traveler stays at B from 0:08 to 0:10, then walks to C. Only the transfer slack at C is
    // waiting, R2 at 0:10 can't be reached.
    assertEquals(
      "Walk 1m 0:04 0:05 C₁120 ~ A 0s ~ BUS R1 0:05 0:08 3m C₁780 ~ B 2m ~ " +
        "Walk 1m 0:10 0:11 C₁120 ~ C 1m ~ BUS R2 0:12 0:17 5m C₁960 ~ D 0s ~ " +
        "Walk 1m 0:17 0:18 C₁120 [0:04 0:18 14m Tₙ1 C₁2_100]",
      pathsToStringDetailed(raptorService.route(request, data))
    );
  }

  @Test
  void theWaitTimeAfterAWalkFromTheAccessIsSpentBeforeTheRide() {
    data
      .access("Flex 2m Rₙ1 ~ A")
      .withTimetables(
        """
        -- R1
        B     C
        0:10  0:15
        """
      )
      .withTransfer(STOP_A, transfer(STOP_B, D1_m))
      .egress("C ~ Walk 1m");

    var request = requestBuilder()
      .searchParams()
      .addViaLocation(viaVisit("B", WAIT_TIME).addStop(STOP_B).build())
      .build();

    // The access is time-shifted, so the traveler arrives at B in time to stay there for the wait
    // time and the transfer slack before R1 leaves.
    assertEquals(
      "Flex 2m Rₙ1 0:04 0:06 C₁240 ~ A 0s ~ Walk 1m 0:06 0:07 C₁120 ~ B 3m ~ " +
        "BUS R1 0:10 0:15 5m C₁960 ~ C 0s ~ Walk 1m 0:15 0:16 C₁120 [0:04 0:16 12m Tₙ1 C₁1_440]",
      pathsToStringDetailed(raptorService.route(request, data))
    );
  }

  @Test
  void theWaitTimeAtTheLastStopIsSpentBeforeTheEgress() {
    data
      .access("Walk 1m ~ A")
      .withTimetables(
        """
        -- R1
        A     B
        0:05  0:08
        """
      )
      .egress("B ~ Walk 1m");

    var request = requestBuilder()
      .searchParams()
      .addViaLocation(viaVisit("B", WAIT_TIME).addStop(STOP_B).build())
      .build();

    // The traveler stays at B from 0:08 to 0:10, before walking to the destination.
    assertEquals(
      "Walk 1m 0:04 0:05 C₁120 ~ A 0s ~ BUS R1 0:05 0:08 3m C₁780 ~ B 2m ~ " +
        "Walk 1m 0:10 0:11 C₁120 [0:04 0:11 7m Tₙ0 C₁1_020]",
      pathsToStringDetailed(raptorService.route(request, data))
    );
  }

  private RaptorRequestBuilder<TestTripSchedule> requestBuilder() {
    var builder = data.requestBuilder();
    // Heuristics does not work with via search
    builder.profile(RaptorProfile.MULTI_CRITERIA).clearOptimizations();
    builder
      .searchParams()
      .earliestDepartureTime(T00_00)
      .latestArrivalTime(T01_00)
      .searchWindow(Duration.ofMinutes(10))
      .timetable(true);
    return builder;
  }
}
