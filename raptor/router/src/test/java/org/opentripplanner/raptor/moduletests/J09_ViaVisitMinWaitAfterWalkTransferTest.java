package org.opentripplanner.raptor.moduletests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.opentripplanner.raptor._data.api.PathUtils.pathsToString;
import static org.opentripplanner.raptor._data.transit.TestTransfer.transfer;
import static org.opentripplanner.raptor.api.request.via.RaptorViaLocation.viaVisit;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.opentripplanner.raptor.RaptorService;
import org.opentripplanner.raptor._data.RaptorTestConstants;
import org.opentripplanner.raptor._data.transit.TestTransitData;
import org.opentripplanner.raptor._data.transit.TestTripSchedule;
import org.opentripplanner.raptor.api.request.RaptorProfile;
import org.opentripplanner.raptor.configure.RaptorTestFactory;

/**
 * FEATURE UNDER TEST
 * <p>
 * The search arrives at the stop of a via-visit location by a regular walk transfer, and the
 * location has a minimum wait time. The wait time is added to the arrival time of the walk arrival
 * in the search state. This must give:
 * <ul>
 *   <li>A transfer leg with the duration of the walk only, not the walk plus the wait.</li>
 *   <li>A connection to the first trip which leaves after the walk, the wait and the transfer
 *       slack (1 minute).</li>
 * </ul>
 */
class J09_ViaVisitMinWaitAfterWalkTransferTest implements RaptorTestConstants {

  private final TestTransitData data = new TestTransitData();
  private final RaptorService<TestTripSchedule> raptorService = RaptorTestFactory.raptorService();

  @Test
  void theWaitTimeIsNotPartOfTheWalkAndDelaysTheBoarding() {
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
                    0:14  0:19
        """
      )
      .withTransfer(STOP_B, transfer(STOP_C, D1_m))
      .egress("D ~ Walk 1m");

    var request = data
      .requestBuilder()
      // Heuristics does not work with via search
      .profile(RaptorProfile.MULTI_CRITERIA)
      .clearOptimizations()
      .searchParams()
      .earliestDepartureTime(T00_00)
      .latestArrivalTime(T01_00)
      .searchWindow(Duration.ofMinutes(10))
      .timetable(true)
      .addViaLocation(viaVisit("C", Duration.ofMinutes(2)).addStop(STOP_C).build())
      .build();

    var result = raptorService.route(request, data);

    // The walk arrives at C at 0:09. The earliest boarding is 0:12, after the wait time (2m) and
    // the transfer slack (1m). R2 at 0:10 can only be reached if the wait time is ignored.
    assertEquals(
      "Walk 1m ~ A ~ BUS R1 0:05 0:08 ~ B ~ Walk 1m ~ C ~ BUS R2 0:12 0:17 ~ D ~ Walk 1m " +
        "[0:04 0:18 14m Tₙ1 C₁2_220]",
      pathsToString(result)
    );
  }
}
