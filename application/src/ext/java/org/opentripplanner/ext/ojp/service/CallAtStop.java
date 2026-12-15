package org.opentripplanner.ext.ojp.service;

import java.time.Duration;
import java.util.Comparator;
import org.jspecify.annotations.Nullable;
import org.opentripplanner.transit.model.timetable.TripTimeOnDate;

public record CallAtStop(TripTimeOnDate tripTimeOnDate, @Nullable Duration walkTime) {
  public static CallAtStop noWalking(TripTimeOnDate tt) {
    return new CallAtStop(tt, null);
  }

  public CallAtStop withWalkTime(Duration duration) {
    return new CallAtStop(tripTimeOnDate, duration);
  }

  public static Comparator<CallAtStop> compareByScheduledDeparture() {
    return Comparator.comparing(
      tt ->
        tt.tripTimeOnDate().getServiceDayMidnight() + tt.tripTimeOnDate().getScheduledDeparture()
    );
  }
}
