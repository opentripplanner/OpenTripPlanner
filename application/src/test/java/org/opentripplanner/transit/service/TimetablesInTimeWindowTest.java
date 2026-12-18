package org.opentripplanner.transit.service;

import static com.google.common.truth.Truth.assertThat;

import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.opentripplanner.transit.model.TransitTestEnvironment;
import org.opentripplanner.transit.model.TransitTestEnvironmentBuilder;
import org.opentripplanner.transit.model.TripInput;
import org.opentripplanner.transit.model.network.TripPattern;
import org.opentripplanner.transit.model.site.RegularStop;
import org.opentripplanner.transit.model.timetable.RealTimeTripUpdate;

class TimetablesInTimeWindowTest {

  private static final LocalDate SERVICE_DATE = LocalDate.of(2024, 5, 8);
  private static final Duration ONE_HOUR = Duration.ofHours(1);

  private final TransitTestEnvironmentBuilder envBuilder = TransitTestEnvironment.of(SERVICE_DATE);
  private final RegularStop STOP_A = envBuilder.stop("A");
  private final RegularStop STOP_B = envBuilder.stop("B");

  private TransitTestEnvironment env;

  @Test
  void skipsThePreviousDateIfNoTripReachesTheWindow() {
    build(TripInput.of("T1").addStop(STOP_A, "12:00", "12:00").addStop(STOP_B, "12:10", "12:10"));

    assertThat(serviceDates("12:00")).containsExactly(SERVICE_DATE);
  }

  @Test
  void includesThePreviousDateForTripsScheduledPastMidnight() {
    build(
      TripInput.of("Night")
        .withServiceDates(SERVICE_DATE.minusDays(1))
        .addStop(STOP_A, "23:50", "23:50")
        .addStop(STOP_B, "24:10", "24:10")
    );

    assertThat(serviceDates("00:00"))
      .containsExactly(SERVICE_DATE.minusDays(1), SERVICE_DATE)
      .inOrder();
  }

  @Test
  void includesThePreviousDateForTripsDelayedPastMidnight() {
    build(
      TripInput.of("Late")
        .withServiceDates(SERVICE_DATE.minusDays(1))
        .addStop(STOP_A, "23:40", "23:40")
        .addStop(STOP_B, "23:50", "23:50")
    );
    assertThat(serviceDates("00:00")).containsExactly(SERVICE_DATE);

    var tripData = env.tripData("Late", SERVICE_DATE.minusDays(1));
    var delayed = tripData
      .scheduledTripTimes()
      .createRealTimeFromScheduledTimes()
      .withArrivalDelay(1, 30 * 60)
      .withDepartureDelay(1, 30 * 60)
      .build();
    env.applyUpdate(
      RealTimeTripUpdate.of(
        tripData.scheduledTripPattern(),
        delayed,
        SERVICE_DATE.minusDays(1)
      ).build()
    );

    assertThat(serviceDates("00:00"))
      .containsExactly(SERVICE_DATE.minusDays(1), SERVICE_DATE)
      .inOrder();
  }

  @Test
  void passesTheServicesRunningOnEachDate() {
    build(
      TripInput.of("Night")
        .withServiceDates(SERVICE_DATE.minusDays(1))
        .addStop(STOP_A, "23:50", "23:50")
        .addStop(STOP_B, "24:10", "24:10")
    );
    var runningDates = new ArrayList<LocalDate>();

    TimetablesInTimeWindow.forEach(
      env.transitService(),
      pattern(),
      env.localTimeParser().instant("00:00"),
      ONE_HOUR,
      (serviceDate, timetable, servicesRunning) -> {
        int serviceCode = timetable.getTripTimes().getFirst().getServiceCode();
        if (servicesRunning.contains(serviceCode)) {
          runningDates.add(serviceDate);
        }
      }
    );

    assertThat(runningDates).containsExactly(SERVICE_DATE.minusDays(1));
  }

  private void build(TripInput trip) {
    envBuilder.addTrip(trip);
    env = envBuilder.build();
  }

  private TripPattern pattern() {
    return env.transitService().findPatterns(STOP_A).iterator().next();
  }

  private List<LocalDate> serviceDates(String startTime) {
    var serviceDates = new ArrayList<LocalDate>();
    TimetablesInTimeWindow.forEach(
      env.transitService(),
      pattern(),
      env.localTimeParser().instant(startTime),
      ONE_HOUR,
      (serviceDate, timetable, servicesRunning) -> serviceDates.add(serviceDate)
    );
    return serviceDates;
  }
}
