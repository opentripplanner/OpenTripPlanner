package org.opentripplanner.raptor.moduletests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.opentripplanner.raptor.moduletests.support.RaptorModuleTestConfig.multiCriteria;

import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.opentripplanner.raptor.RaptorService;
import org.opentripplanner.raptor._data.RaptorTestConstants;
import org.opentripplanner.raptor._data.transit.TestTransitData;
import org.opentripplanner.raptor._data.transit.TestTripSchedule;
import org.opentripplanner.raptor.api.request.RaptorRequestBuilder;
import org.opentripplanner.raptor.configure.RaptorTestFactory;
import org.opentripplanner.raptor.moduletests.support.RaptorModuleTestCase;

/**
 * FEATURE UNDER TEST
 * <p>
 * In the first round of every Range Raptor iteration but the first, a trip is boarded only if it
 * departs within the minute of the iteration, and a route is not visited in the iterations in
 * which none of its trips does. The search must still board every trip: the trips of a route are
 * many iterations apart, the two routes have their trips in different iterations, the trips do
 * not depart on the minute, and the two access paths reach the stops of route R1 at different
 * times.
 */
public class A06_FirstRoundOfRangeRaptorTest implements RaptorTestConstants {

  private final TestTransitData data = new TestTransitData();
  private final RaptorRequestBuilder<TestTripSchedule> requestBuilder = data.requestBuilder();
  private final RaptorService<TestTripSchedule> raptorService = RaptorTestFactory.raptorService();

  @BeforeEach
  void setup() {
    data
      .access("Walk 1m ~ A", "Walk 3m ~ B")
      .withTimetables(
        """
        -- R1
        A         B         C
        00:10:30  00:12:10  00:20:00
        00:20:30  00:22:10  00:30:00
        00:40:30  00:42:10  00:50:00
        -- R2
        A         D
        00:12:00  00:25:00
        00:31:00  00:44:00
        """
      )
      .egress("C ~ Walk 1m", "D ~ Walk 1m");

    requestBuilder
      .searchParams()
      .earliestDepartureTime(T00_00)
      .latestArrivalTime(T01_00)
      .timetable(true)
      .searchWindow(Duration.ofMinutes(45));
  }

  static List<RaptorModuleTestCase> testCases() {
    return RaptorModuleTestCase.of()
      .add(
        multiCriteria(),
        "Walk 1m ~ A ~ BUS R1 0:10:30 0:20 ~ C ~ Walk 1m [0:09:30 0:21 11m30s Tₙ0 C₁1_410]",
        "Walk 1m ~ A ~ BUS R2 0:12 0:25 ~ D ~ Walk 1m [0:11 0:26 15m Tₙ0 C₁1_620]",
        "Walk 1m ~ A ~ BUS R1 0:20:30 0:30 ~ C ~ Walk 1m [0:19:30 0:31 11m30s Tₙ0 C₁1_410]",
        "Walk 1m ~ A ~ BUS R2 0:31 0:44 ~ D ~ Walk 1m [0:30 0:45 15m Tₙ0 C₁1_620]",
        "Walk 1m ~ A ~ BUS R1 0:40:30 0:50 ~ C ~ Walk 1m [0:39:30 0:51 11m30s Tₙ0 C₁1_410]"
      )
      .build();
  }

  @ParameterizedTest
  @MethodSource("testCases")
  void testRaptor(RaptorModuleTestCase testCase) {
    assertEquals(testCase.expected(), testCase.run(raptorService, data, requestBuilder));
  }
}
