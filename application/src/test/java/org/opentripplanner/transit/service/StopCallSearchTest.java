package org.opentripplanner.transit.service;

import static com.google.common.truth.Truth.assertThat;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.opentripplanner.LocalTimeParser;
import org.opentripplanner.model.PickDrop;
import org.opentripplanner.model.TripTimeOnDate;
import org.opentripplanner.transit.api.request.CancellationPolicy;
import org.opentripplanner.transit.api.request.StopCallsRequest;
import org.opentripplanner.transit.api.request.StopCallsRequestBuilder;
import org.opentripplanner.transit.model.TransitTestEnvironment;
import org.opentripplanner.transit.model.TransitTestEnvironmentBuilder;
import org.opentripplanner.transit.model.TripInput;
import org.opentripplanner.transit.model.site.RegularStop;
import org.opentripplanner.transit.model.site.StopLocation;
import org.opentripplanner.transit.model.timetable.RealTimeTripTimesBuilder;
import org.opentripplanner.transit.model.timetable.RealTimeTripUpdate;

class StopCallSearchTest {

  private static final LocalDate SERVICE_DATE = LocalDate.of(2024, 5, 8);
  private static final int TEN_MINUTES = 600;

  private final TransitTestEnvironmentBuilder envBuilder = TransitTestEnvironment.of(SERVICE_DATE);
  private final RegularStop STOP_A = envBuilder.stop("A");
  private final RegularStop STOP_B = envBuilder.stop("B");
  private final RegularStop STOP_B_OTHER_PLATFORM = envBuilder.stop("B2");
  private final RegularStop STOP_C = envBuilder.stop("C");

  private final TripInput TRIP_1 = TripInput.of("T1")
    .addStop(STOP_A, "12:00", "12:00")
    .addStop(STOP_B, "12:10", "12:11")
    .addStop(STOP_C, "12:20", "12:21");

  private final TripInput TRIP_2 = TripInput.of("T2")
    .addStop(STOP_A, "12:05", "12:05")
    .addStop(STOP_B, "12:15", "12:16")
    .addStop(STOP_C, "12:25", "12:26");

  private TransitTestEnvironment env;
  private LocalTimeParser time;

  @Test
  void startTimeIsInclusiveAndEndTimeIsExclusive() {
    build(TRIP_1);

    assertThat(find(request(STOP_A, "12:00", "12:01"))).containsExactly("T1:A");
    assertThat(find(request(STOP_A, "11:59", "12:00"))).isEmpty();
  }

  @Test
  void usesRealTimeTimeAndSortsByIt() {
    build(TRIP_1, TRIP_2);
    updateTripTimes("T1", delay(0, TEN_MINUTES));

    assertThat(find(request(STOP_A, "12:00", "12:06"))).containsExactly("T2:A");
    assertThat(find(request(STOP_A, "12:00", "13:00")))
      .containsExactly("T2:A", "T1:A")
      .inOrder();
  }

  @Test
  void usesDepartureTimeWhereBoardingIsPossible() {
    build(TRIP_1);

    assertThat(find(request(STOP_B, "12:10", "12:11"))).isEmpty();
    assertThat(find(request(STOP_B, "12:11", "12:12"))).containsExactly("T1:B");
  }

  @Test
  void usesArrivalTimeWhereOnlyAlightingIsPossible() {
    build(
      TripInput.of("T3")
        .addStop(STOP_A, "12:00", "12:00")
        .addStop(STOP_B, "12:10", "12:11", PickDrop.NONE, PickDrop.SCHEDULED)
        .addStop(STOP_C, "12:20", "12:21")
    );

    assertThat(find(request(STOP_B, "12:10", "12:11"))).containsExactly("T3:B");
    assertThat(find(request(STOP_C, "12:20", "12:21"))).containsExactly("T3:C");
  }

  @Test
  void arrivalsUseArrivalTime() {
    build(TRIP_1);

    assertThat(
      find(request(STOP_B, "12:10", "12:11").withArrivalDeparture(ArrivalDeparture.ARRIVALS))
    ).containsExactly("T1:B");
  }

  @Test
  void departuresNeverIncludeTheLastCall() {
    build(TRIP_1);

    var departures = request(STOP_C, "12:00", "13:00").withArrivalDeparture(
      ArrivalDeparture.DEPARTURES
    );
    assertThat(find(departures)).isEmpty();
    assertThat(find(request(STOP_C, "12:00", "13:00"))).containsExactly("T1:C");
  }

  @Test
  void arrivalsNeverIncludeTheFirstCall() {
    build(TRIP_1);

    var arrivals = request(STOP_A, "12:00", "13:00").withArrivalDeparture(
      ArrivalDeparture.ARRIVALS
    );
    assertThat(find(arrivals)).isEmpty();
    assertThat(find(request(STOP_A, "12:00", "13:00"))).containsExactly("T1:A");
  }

  @Test
  void limitsTheNumberOfCallsAfterSorting() {
    build(TRIP_1, TRIP_2);
    updateTripTimes("T1", delay(0, TEN_MINUTES));

    assertThat(find(request(STOP_A, "12:00", "13:00").withNumberOfCalls(1))).containsExactly(
      "T2:A"
    );
  }

  @Test
  void mergesTheCallsOfAllStopsBeforeLimiting() {
    build(TRIP_1, TRIP_2);

    var request = request(List.of(STOP_B, STOP_A), "12:00", "13:00").withNumberOfCalls(3);

    assertThat(find(request)).containsExactly("T1:A", "T2:A", "T1:B").inOrder();
  }

  @Test
  void canceledTrips() {
    build(TRIP_1, TRIP_2);
    updateTripTimes("T1", RealTimeTripTimesBuilder::withCanceled);

    var request = request(STOP_A, "12:00", "13:00");
    assertThat(find(request)).containsExactly("T1:A", "T2:A").inOrder();
    assertThat(
      find(request.withCancellationPolicy(CancellationPolicy.NO_CANCELLATIONS))
    ).containsExactly("T2:A");
  }

  @Test
  void skippedStops() {
    build(TRIP_1, TRIP_2);
    updateTripTimes("T1", tripTimes -> tripTimes.withCanceled(1));

    var request = request(STOP_B, "12:00", "13:00");
    assertThat(find(request)).containsExactly("T1:B", "T2:B").inOrder();
    assertThat(
      find(request.withCancellationPolicy(CancellationPolicy.NO_CANCELLATIONS))
    ).containsExactly("T2:B");
  }

  /**
   * A real-time update moves a call to another platform. The board at the scheduled platform shows
   * the call as moved, and the board at the new platform shows it as calling there.
   */
  @Test
  void movedCallIsFoundAtTheScheduledAndTheRealTimeStop() {
    build(TRIP_1, TRIP_2);
    env.applyStopPatternUpdate("T1", STOP_A, STOP_B_OTHER_PLATFORM, STOP_C);

    assertThat(find(request(STOP_B, "12:00", "13:00")))
      .containsExactly("T1:B2", "T2:B")
      .inOrder();
    assertThat(find(request(STOP_B_OTHER_PLATFORM, "12:00", "13:00"))).containsExactly("T1:B2");
    assertThat(find(request(List.of(STOP_B, STOP_B_OTHER_PLATFORM), "12:00", "13:00")))
      .containsExactly("T1:B2", "T2:B")
      .inOrder();
  }

  @Test
  void movedCallIsNotReturnedIfItIsNoLongerOfTheRequestedType() {
    build(TRIP_1);
    var platformChangeWithoutBoarding = env
      .tripData("T1")
      .scheduledTripPattern()
      .copyPlannedStopPattern()
      .replaceStops(Map.of(1, STOP_B_OTHER_PLATFORM))
      .updatePickups(Map.of(1, PickDrop.NONE))
      .build();
    env.applyStopPatternUpdate("T1", platformChangeWithoutBoarding);

    var request = request(STOP_B, "12:00", "13:00");
    assertThat(find(request.withArrivalDeparture(ArrivalDeparture.DEPARTURES))).isEmpty();
    assertThat(find(request.withArrivalDeparture(ArrivalDeparture.BOTH))).containsExactly("T1:B2");
  }

  @Test
  void deletedTripsAreNeverReturned() {
    build(TRIP_1, TRIP_2);
    updateTripTimes("T1", RealTimeTripTimesBuilder::withDeleted);

    assertThat(find(request(STOP_A, "12:00", "13:00"))).containsExactly("T2:A");
  }

  @Test
  void includesCallsDelayedPastTheScheduledTripSpan() {
    var lateTrip = TripInput.of("Late")
      .withServiceDates(SERVICE_DATE.minusDays(1))
      .addStop(STOP_A, "23:40", "23:40")
      .addStop(STOP_B, "23:50", "23:50")
      .addStop(STOP_C, "23:55", "23:55");
    build(lateTrip);
    var midnightWindow = request(STOP_B, "00:00", "01:00");
    assertThat(find(midnightWindow)).isEmpty();

    updateTripTimes("Late", SERVICE_DATE.minusDays(1), delay(1, 30 * 60));

    assertThat(find(midnightWindow)).containsExactly("Late:B");
  }

  @Test
  void includesCallsOfThePreviousServiceDate() {
    build(
      TripInput.of("Night")
        .withServiceDates(SERVICE_DATE.minusDays(1))
        .addStop(STOP_A, "23:50", "23:50")
        .addStop(STOP_B, "24:10", "24:10")
        .addStop(STOP_C, "24:20", "24:20")
    );

    assertThat(find(request(STOP_B, "00:00", "01:00"))).containsExactly("Night:B");
  }

  private void build(TripInput... trips) {
    for (var trip : trips) {
      envBuilder.addTrip(trip);
    }
    env = envBuilder.build();
    time = env.localTimeParser();
  }

  private void updateTripTimes(String tripId, Consumer<RealTimeTripTimesBuilder> update) {
    updateTripTimes(tripId, SERVICE_DATE, update);
  }

  /** Applies a real-time update to the times of a trip in its scheduled pattern. */
  private void updateTripTimes(
    String tripId,
    LocalDate serviceDate,
    Consumer<RealTimeTripTimesBuilder> update
  ) {
    var tripData = env.tripData(tripId, serviceDate);
    var tripTimes = tripData.scheduledTripTimes().createRealTimeFromScheduledTimes();
    update.accept(tripTimes);
    env.applyUpdate(
      RealTimeTripUpdate.of(tripData.scheduledTripPattern(), tripTimes.build(), serviceDate).build()
    );
  }

  /** Delays the trip from the given stop position on, as a real-time delay propagates. */
  private static Consumer<RealTimeTripTimesBuilder> delay(int fromStopPosition, int seconds) {
    return tripTimes -> {
      for (int i = fromStopPosition; i < tripTimes.numberOfStops(); i++) {
        tripTimes.withArrivalDelay(i, seconds).withDepartureDelay(i, seconds);
      }
    };
  }

  private StopCallsRequestBuilder request(StopLocation stop, String start, String end) {
    return request(List.of(stop), start, end);
  }

  private StopCallsRequestBuilder request(
    Collection<StopLocation> stops,
    String start,
    String end
  ) {
    return StopCallsRequest.of(stops, time.instant(start), time.instant(end));
  }

  private List<String> find(StopCallsRequestBuilder request) {
    return env
      .transitService()
      .findStopCalls(request.build())
      .stream()
      .map(StopCallSearchTest::tripAndStop)
      .toList();
  }

  private static String tripAndStop(TripTimeOnDate call) {
    return call.getTrip().getId().getId() + ":" + call.getStop().getId().getId();
  }
}
