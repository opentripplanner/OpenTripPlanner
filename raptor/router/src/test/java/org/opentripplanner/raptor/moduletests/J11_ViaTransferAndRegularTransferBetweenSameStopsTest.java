package org.opentripplanner.raptor.moduletests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.opentripplanner.raptor._data.transit.TestTransfer.transfer;
import static org.opentripplanner.raptor.api.request.via.RaptorViaLocation.viaVisit;

import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.opentripplanner.raptor.RaptorService;
import org.opentripplanner.raptor._data.RaptorTestConstants;
import org.opentripplanner.raptor._data.transit.TestTransitData;
import org.opentripplanner.raptor._data.transit.TestTripSchedule;
import org.opentripplanner.raptor.api.path.PathLeg;
import org.opentripplanner.raptor.api.path.RaptorPath;
import org.opentripplanner.raptor.api.request.RaptorProfile;
import org.opentripplanner.raptor.api.request.RaptorRequestBuilder;
import org.opentripplanner.raptor.configure.RaptorTestFactory;

/**
 * FEATURE UNDER TEST
 * <p>
 * A via transfer and a regular transfer exist between the same two stops. The via transfer goes
 * through the via coordinate, so it is a detour and takes longer (3 minutes) than the regular
 * transfer (1 minute). The path must use the via transfer:
 * <ul>
 *   <li>The transfer leg has the duration of the via transfer.</li>
 *   <li>The transfer leg refers to the via transfer, see
 *       {@link org.opentripplanner.raptor.api.path.TransferPathLeg#viaTransfer()}. The stops alone
 *       can not tell which of the two transfers was used.</li>
 *   <li>The connection is the first one possible after the via transfer and the transfer slack
 *       (1 minute). An earlier connection is possible with the regular transfer.</li>
 * </ul>
 */
class J11_ViaTransferAndRegularTransferBetweenSameStopsTest implements RaptorTestConstants {

  private final TestTransitData data = new TestTransitData();
  private final RaptorService<TestTripSchedule> raptorService = RaptorTestFactory.raptorService();

  @Test
  void theViaTransferIsUsedAndTheLegRefersToIt() {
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

    var request = requestBuilder();
    request
      .searchParams()
      .addViaLocation(
        viaVisit("Coordinate between B and C").addTransfer(STOP_B, transfer(STOP_C, D3_m)).build()
      );

    var result = raptorService.route(request.build(), data);

    // R1 arrives at B at 0:08. The earliest boarding is 0:12, after the via transfer (3m) and the
    // transfer slack (1m). R2 at 0:10 can only be reached with the regular transfer (1m).
    assertEquals(
      List.of(
        "Walk 1m ~ A ~ BUS R1 0:05 0:08 ~ B ~ Walk 3m ~ C ~ BUS R2 0:12 0:17 ~ D ~ Walk 1m " +
          "[0:04 0:18 14m Tₙ1 C₁2_340] via-transfer=true"
      ),
      result
        .paths()
        .stream()
        .map(J11_ViaTransferAndRegularTransferBetweenSameStopsTest::describe)
        .toList()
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

  private static String describe(RaptorPath<TestTripSchedule> path) {
    var viaTransfer = path
      .legStream()
      .filter(PathLeg::isTransferLeg)
      .map(PathLeg::asTransferLeg)
      .anyMatch(it -> it.viaTransfer() != null);
    return path.toString(RaptorTestConstants::stopIndexToName) + " via-transfer=" + viaTransfer;
  }
}
