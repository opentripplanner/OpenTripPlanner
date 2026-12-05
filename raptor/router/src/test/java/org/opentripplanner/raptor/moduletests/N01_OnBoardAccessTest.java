package org.opentripplanner.raptor.moduletests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.opentripplanner.raptor._data.RaptorTestConstants.STOP_A;
import static org.opentripplanner.raptor._data.RaptorTestConstants.STOP_B;
import static org.opentripplanner.raptor._data.RaptorTestConstants.STOP_C;
import static org.opentripplanner.raptor._data.RaptorTestConstants.T00_00;
import static org.opentripplanner.raptor._data.RaptorTestConstants.T01_00;
import static org.opentripplanner.raptor._data.api.PathUtils.pathsToString;
import static org.opentripplanner.raptor.spi.RaptorConstants.ZERO;

import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.opentripplanner.raptor.RaptorService;
import org.opentripplanner.raptor._data.transit.TestAccessEgress;
import org.opentripplanner.raptor._data.transit.TestRaptorStartOnBoardAccess;
import org.opentripplanner.raptor._data.transit.TestTransitData;
import org.opentripplanner.raptor._data.transit.TestTripSchedule;
import org.opentripplanner.raptor.api.request.RaptorProfile;
import org.opentripplanner.raptor.api.request.RaptorRequestBuilder;
import org.opentripplanner.raptor.configure.RaptorTestFactory;

/**
 * FEATURE UNDER TEST
 * <p>
 * Raptor should handle access from on-board a transit vehicle. When given such access as input,
 * resulting paths should include a boarding at the stop given in the access, but only for the
 * specific route and trip. Apart from boarding cost, the cost of the access leg should be
 * considered 'free'.
 */
class N01_OnBoardAccessTest {

  private static final int R1_INDEX = 0;
  private static final int R2_INDEX = 1;
  private static final int TRIP_0 = 0;
  private static final int TRIP_1 = 1;
  private static final int STOP_POS_0 = 0;
  private static final int STOP_POS_1 = 1;
  private static final int STOP_POS_2 = 2;
  private final TestTransitData data = new TestTransitData();

  private final RaptorService<TestTripSchedule> raptorService = RaptorTestFactory.raptorService();

  private RaptorRequestBuilder<TestTripSchedule> prepareRequest() {
    var builder = data.requestBuilder();

    builder.profile(RaptorProfile.MULTI_CRITERIA);

    builder
      .searchParams()
      .earliestDepartureTime(T00_00)
      .latestArrivalTime(T01_00)
      .searchWindow(Duration.ofMinutes(60))
      .timetable(true);

    return builder;
  }

  @Test
  @DisplayName("On-board access with two routes boards the correct route")
  void onBoardAccess() {
    data
      .access(new TestRaptorStartOnBoardAccess(0, 0, 1, STOP_B, 0))
      .withRoutes()
      .withTimetables(
        """
        R1
        A     B     C     D
        0:00  0:05  0:10  0:20
        --
        R2
        A     B           D
        0:00  0:06        0:15
        """
      )
      .egress("D ~ Walk 30s");

    var requestBuilder = prepareRequest();

    var raptorResponse = raptorService.route(requestBuilder.build(), data);

    assertEquals(
      "B ~ BUS R1 0:05 0:20 ~ D ~ Walk 30s [0:05 0:20:30 15m30s Tₙ0 C₁1_560]",
      pathsToString(raptorResponse)
    );
  }

  @Test
  @DisplayName(
    "On-board access with two routes boards the correct route, then transfers at the first valid stop"
  )
  void transfer() {
    data
      .access(new TestRaptorStartOnBoardAccess(0, 0, 1, STOP_B, 0))
      .withRoutes()
      .withTimetables(
        """
        R1
        A     B     C     D
        0:00  0:05  0:10  0:20
        --
        R2
        A     B     C     D
        0:00  0:06  0:12  0:15
        """
      )
      .egress("D ~ Walk 30s");

    var requestBuilder = prepareRequest();

    var raptorResponse = raptorService.route(requestBuilder.build(), data);

    assertEquals(
      """
      B ~ BUS R1 0:05 0:10 ~ C ~ BUS R2 0:12 0:15 ~ D ~ Walk 30s [0:05 0:15:30 10m30s Tₙ1 C₁1_860]
      B ~ BUS R1 0:05 0:20 ~ D ~ Walk 30s [0:05 0:20:30 15m30s Tₙ0 C₁1_560]""",
      pathsToString(raptorResponse)
    );
  }

  @Test
  @DisplayName("On-board access does not allow invalid boardings or transfers")
  void noInvalidTransfers() {
    data
      .access(new TestRaptorStartOnBoardAccess(0, 0, 1, STOP_B, 0))
      .withRoutes()
      .withTimetables(
        """
        R1
        A     B     C
        0:00  0:05  0:10
        --
        R2
                    C      D
                    0:12   0:20
        --
        R3
        A     B     C     D
        0:00  0:06  0:09  0:15
        """
      )
      .egress("D ~ Walk 30s");

    var requestBuilder = prepareRequest();

    var raptorResponse = raptorService.route(requestBuilder.build(), data);

    assertEquals(
      "B ~ BUS R1 0:05 0:10 ~ C ~ BUS R2 0:12 0:20 ~ D ~ Walk 30s [0:05 0:20:30 15m30s Tₙ1 C₁2_160]",
      pathsToString(raptorResponse)
    );
  }

  @Test
  @DisplayName("On-board access on a ring-line starts from the provided stop position")
  void ringLineBoardsCorrectStopPosition() {
    data
      .access(new TestRaptorStartOnBoardAccess(0, 0, 5, STOP_B, 0))
      .withRoutes()
      .withTimetables(
        """
        R1
        A     B     C     D     A     B     C     D
        0:00  0:05  0:10  0:20  0:30  0:35  0:40  0:50
        """
      )
      .egress("D ~ Walk 30s");

    var requestBuilder = prepareRequest();

    var raptorResponse = raptorService.route(requestBuilder.build(), data);

    assertEquals(
      "B ~ BUS R1 0:35 0:50 ~ D ~ Walk 30s [0:35 0:50:30 15m30s Tₙ0 C₁1_560]",
      pathsToString(raptorResponse)
    );
  }

  @Test
  @DisplayName(
    "On-board access with a route with several trips boards the correct trip given by the trip index"
  )
  void correctTrip() {
    data
      .access(new TestRaptorStartOnBoardAccess(0, 1, 1, STOP_B, 0))
      .withRoutes()
      .withTimetables(
        """
        R1
        A     B     C     D
        0:00  0:02  0:05  0:10
        0:00  0:05  0:10  0:20
        0:00  0:10  0:15  0:25
        """
      )
      .egress("D ~ Walk 30s");

    var requestBuilder = prepareRequest();

    var raptorResponse = raptorService.route(requestBuilder.build(), data);

    // Since the access has a boarding time of 0:05 at B, we select the second trip in the pattern
    assertEquals(
      """
      B ~ BUS R1 0:05 0:20 ~ D ~ Walk 30s [0:05 0:20:30 15m30s Tₙ0 C₁1_560]""",
      pathsToString(raptorResponse)
    );
  }

  @Test
  @DisplayName("On-board access to a non-existing route results in exception")
  void nonExistentRoute() {
    data
      .access(new TestRaptorStartOnBoardAccess(1, 1, 1, STOP_B, 0))
      .withTimetables(
        """
        R1
        A     B     C     D
        0:00  0:02  0:05  0:10
        0:00  0:05  0:10  0:20
        0:00  0:10  0:15  0:25
        """
      )
      .egress("D ~ Walk 30s");

    var requestBuilder = prepareRequest();

    assertThrows(IndexOutOfBoundsException.class, () ->
      raptorService.route(requestBuilder.build(), data)
    );
  }

  @Test
  @DisplayName("On-board access to a non-existing trip in route results in exception")
  void nonExistentTrip() {
    data
      .access(new TestRaptorStartOnBoardAccess(0, 3, 1, STOP_B, 0))
      .withTimetables(
        """
        R1
        A     B     D
        0:00  0:05  0:10
        0:00  0:10  0:20
        0:00  0:15  0:25
        """
      )
      .egress("D ~ Walk 30s");

    var requestBuilder = prepareRequest();

    assertThrows(IndexOutOfBoundsException.class, () ->
      raptorService.route(requestBuilder.build(), data)
    );
  }

  @Test
  @DisplayName("Multiple on-board accesses yields a pareto set of non-dominated paths")
  void multipleAccesses() {
    data
      .access(
        // Pareto-optimal - best arrival-time
        new TestRaptorStartOnBoardAccess(R2_INDEX, TRIP_0, STOP_POS_0, STOP_A, ZERO),
        // Dominated by trip 1 @ C
        new TestRaptorStartOnBoardAccess(R1_INDEX, TRIP_1, STOP_POS_1, STOP_B, ZERO),
        // Pareto-optimal - best depature-time & c1
        new TestRaptorStartOnBoardAccess(R1_INDEX, TRIP_1, STOP_POS_2, STOP_C, ZERO)
      )
      .withRoutes()
      .withTimetables(
        """
        R1
        A     B     C     D
        0:00  0:05  0:10  0:15
        0:05  0:10  0:15  0:20
        --
        R2
        A     B
        0:02  0:04
        """
      )
      .egress("D ~ Walk 1m");

    var requestBuilder = prepareRequest();

    var raptorResponse = raptorService.route(requestBuilder.build(), data);

    // Only accesses that yield a non-dominated path are included in the result
    assertEquals(
      """
      A ~ BUS R2 0:02 0:04 ~ B ~ BUS R1 0:05 0:15 ~ D ~ Walk 1m [0:02 0:16 14m Tₙ1 C₁2_100]
      C ~ BUS R1 0:15 0:20 ~ D ~ Walk 1m [0:15 0:21 6m Tₙ0 C₁1_020]""",
      pathsToString(raptorResponse)
    );
  }

  @Test
  @DisplayName("Mixing walk and on-board accesses yields a pareto set of non-dominated paths")
  void walkAndOnBoard() {
    data
      .access(
        // Walk to E to catch a trip that arrives earlier
        TestAccessEgress.of("Walk 5m ~ E"),
        // Or stay on board
        new TestRaptorStartOnBoardAccess(0, 0, 1, STOP_B, 0)
      )
      .withRoutes()
      .withTimetables(
        """
        R1
        A     B     C     D
        0:00  0:05  0:10  0:15
        --
        R2
                    E     D
                    0:10  0:12
        """
      )
      .egress("D ~ Walk 30s");

    var requestBuilder = prepareRequest();

    var raptorResponse = raptorService.route(requestBuilder.build(), data);

    // Only accesses that yield a non-dominated path are included in the result
    assertEquals(
      """
      Walk 5m ~ E ~ BUS R2 0:10 0:12 ~ D ~ Walk 30s [0:05 0:12:30 7m30s Tₙ0 C₁1_380]
      B ~ BUS R1 0:05 0:15 ~ D ~ Walk 30s [0:05 0:15:30 10m30s Tₙ0 C₁1_260]""",
      pathsToString(raptorResponse)
    );
  }

  @Test
  @DisplayName("Range query results in multiple consecutive paths")
  void rangeQuery() {
    data
      .access(
        new TestRaptorStartOnBoardAccess(0, 0, 1, STOP_B, 0),
        new TestRaptorStartOnBoardAccess(0, 1, 1, STOP_B, 0)
      )
      .withRoutes()
      .withTimetables(
        """
        R1
        A     B        C     D
        0:00  0:05:05  0:10  0:15
        0:05  0:10     0:15  0:20
        """
      )
      .egress("D ~ Walk 30s");

    var requestBuilder = prepareRequest();

    var raptorResponse = raptorService.route(requestBuilder.build(), data);

    // The result of the range query should include a path for each access
    assertEquals(
      """
      B ~ BUS R1 0:05:05 0:15 ~ D ~ Walk 30s [0:05:05 0:15:30 10m25s Tₙ0 C₁1_255]
      B ~ BUS R1 0:10 0:20 ~ D ~ Walk 30s [0:10 0:20:30 10m30s Tₙ0 C₁1_260]""",
      pathsToString(raptorResponse)
    );
  }

  /**
   * In the first round of every Range Raptor iteration but the first, a route is not visited when
   * none of its trips can be boarded. A route with a start-on-board access is visited without
   * that test, and must not make the route visited before it skip its trips: the trip of R1 at
   * 0:10 is boarded from the walk access in the iteration at 0:09, after R2 was visited with the
   * on-board access in the iteration at 0:30.
   */
  @Test
  @DisplayName("On-board access together with walk access in a search window of many iterations")
  void onBoardAccessAndWalkAccessInManyIterations() {
    data
      .access(
        TestAccessEgress.walk(STOP_A, 60),
        new TestRaptorStartOnBoardAccess(R2_INDEX, TRIP_0, STOP_POS_0, STOP_B, 0)
      )
      .withRoutes()
      .withTimetables(
        """
        R1
        A     C
        0:10  0:20
        0:40  0:50
        --
        R2
        B     D
        0:30  0:35
        """
      )
      .egress("C ~ Walk 1m", "D ~ Walk 1m");

    var raptorResponse = raptorService.route(prepareRequest().build(), data);

    assertEquals(
      """
      Walk 1m ~ A ~ BUS R1 0:10 0:20 ~ C ~ Walk 1m [0:09 0:21 12m Tₙ0 C₁1_440]
      B ~ BUS R2 0:30 0:35 ~ D ~ Walk 1m [0:30 0:36 6m Tₙ0 C₁1_020]
      Walk 1m ~ A ~ BUS R1 0:40 0:50 ~ C ~ Walk 1m [0:39 0:51 12m Tₙ0 C₁1_440]""",
      pathsToString(raptorResponse)
    );
  }
}
