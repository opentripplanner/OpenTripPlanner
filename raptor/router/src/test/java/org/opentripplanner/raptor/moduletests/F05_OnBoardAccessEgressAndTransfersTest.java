package org.opentripplanner.raptor.moduletests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.opentripplanner.raptor._data.api.PathUtils.pathsToString;
import static org.opentripplanner.raptor._data.transit.TestTransfer.transfer;
import static org.opentripplanner.raptor.moduletests.support.RaptorModuleTestConfig.TC_MULTI_CRITERIA;
import static org.opentripplanner.raptor.moduletests.support.RaptorModuleTestConfig.multiCriteria;
import static org.opentripplanner.raptor.moduletests.support.RaptorModuleTestConfig.standard;
import static org.opentripplanner.raptor.spi.RaptorCostConverter.toRaptorCost;

import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.opentripplanner.raptor.RaptorService;
import org.opentripplanner.raptor._data.RaptorTestConstants;
import org.opentripplanner.raptor._data.api.PathUtils;
import org.opentripplanner.raptor._data.transit.TestAccessEgress;
import org.opentripplanner.raptor._data.transit.TestTransitData;
import org.opentripplanner.raptor._data.transit.TestTripSchedule;
import org.opentripplanner.raptor.api.request.RaptorRequestBuilder;
import org.opentripplanner.raptor.configure.RaptorTestFactory;
import org.opentripplanner.raptor.moduletests.support.RaptorModuleTestCase;

/**
 * FEATURE UNDER TEST
 * <p>
 * Raptor should be able to route Access arriving on-board and egress departing on-board
 * connecting to transit by transfers. Access and egress which arrive/depart at/from the same stops
 * by walking should not be possible.
 */
public class F05_OnBoardAccessEgressAndTransfersTest implements RaptorTestConstants {

  private static final String PATH =
    "Flex 5m Rₙ1 ~ A ~ Walk 10s ~ B ~ BUS R1 0:10 0:20 ~ C ~ Walk 10s ~ D ~ Flex 5m Rₙ1 [0:03:50 0:26:10 22m20s Tₙ2 C₁2_560]";

  private final TestTransitData data = new TestTransitData();
  private final RaptorRequestBuilder<TestTripSchedule> requestBuilder = data.requestBuilder();
  private final RaptorService<TestTripSchedule> raptorService = RaptorTestFactory.raptorService();

  @BeforeEach
  public void setup() {
    data
      .withTimetables(
        """
        B     C
        0:10  0:20
        """
      )
      .access("Flex+Walk 2m Rₙ1 ~ A", "Flex 5m Rₙ1 ~ A")
      .egress("D ~ Flex+Walk 2m Rₙ1", "D ~ Flex 5m Rₙ1")
      .withTransfer(STOP_A, transfer(STOP_B, D10_s))
      .withTransfer(STOP_C, transfer(STOP_D, D10_s));

    requestBuilder
      .searchParams()
      .earliestDepartureTime(T00_00)
      .latestArrivalTime(T00_30)
      .searchWindowInSeconds(D10_m);
  }

  static List<RaptorModuleTestCase> testCases() {
    return RaptorModuleTestCase.of()
      .addMinDuration("22m20s", 2, T00_00, T00_30)
      .add(standard(), PathUtils.withoutCost(PATH))
      .add(multiCriteria(), PATH)
      .build();
  }

  @ParameterizedTest
  @MethodSource("testCases")
  void test(RaptorModuleTestCase testCase) {
    var request = testCase.withConfig(requestBuilder);
    var response = raptorService.route(request, data);
    assertEquals(testCase.expected(), pathsToString(response));
  }

  /**
   * The flex access to A and the walk to B must be time-shifted to arrive just in time for the
   * boarding at B, before the wait is costed. A direct flex access to B, with the same departure
   * and arrival time, costs 10 more. It wins if the wait is costed from the iteration departure.
   */
  @Test
  void accessAndTransferIsTimeShiftedBeforeTheWaitIsCosted() {
    data.access(TestAccessEgress.flex(STOP_B, D5_m + D10_s, 1, toRaptorCost(630)));

    var request = TC_MULTI_CRITERIA.apply(requestBuilder).build();
    var response = raptorService.route(request, data);

    assertEquals(PATH, pathsToString(response));
  }
}
