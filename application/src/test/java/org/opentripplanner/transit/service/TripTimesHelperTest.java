package org.opentripplanner.transit.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.opentripplanner.transit.service.TripTimesHelper.skipByTripCancellationOrDeletion;

import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.opentripplanner.transit.model._data.TransitRepositoryForTest;
import org.opentripplanner.transit.model.calendar.ServiceDateSet;
import org.opentripplanner.transit.model.framework.Deduplicator;
import org.opentripplanner.transit.model.timetable.Trip;
import org.opentripplanner.transit.model.timetable.TripAlteration;
import org.opentripplanner.transit.model.timetable.TripTimes;
import org.opentripplanner.transit.model.timetable.TripTimesFactory;

class TripTimesHelperTest {

  private static final TransitRepositoryForTest TEST_MODEL = TransitRepositoryForTest.of();
  private static final LocalDate DATE = LocalDate.of(2025, 3, 18);

  @Test
  void keepTripThatRuns() {
    var tripTimes = tripTimes(TransitRepositoryForTest.trip("1").build());

    assertFalse(skipByTripCancellationOrDeletion(tripTimes, DATE, false));
    assertFalse(skipByTripCancellationOrDeletion(tripTimes, DATE, true));
  }

  @Test
  void skipTripCanceledOnServiceDate() {
    var tripTimes = tripTimes(
      TransitRepositoryForTest.trip("1")
        .withNetexCanceledOrReplacedDates(ServiceDateSet.of(List.of(DATE)))
        .build()
    );

    assertTrue(skipByTripCancellationOrDeletion(tripTimes, DATE, false));
    assertFalse(skipByTripCancellationOrDeletion(tripTimes, DATE, true));
    assertFalse(skipByTripCancellationOrDeletion(tripTimes, DATE.plusDays(1), false));
  }

  @Test
  void skipTripCanceledAsAWhole() {
    var tripTimes = tripTimes(
      TransitRepositoryForTest.trip("1").withNetexAlteration(TripAlteration.REPLACED).build()
    );

    assertTrue(skipByTripCancellationOrDeletion(tripTimes, DATE, false));
    assertFalse(skipByTripCancellationOrDeletion(tripTimes, DATE, true));
  }

  @Test
  void skipTripCanceledInRealTime() {
    var tripTimes = tripTimes(TransitRepositoryForTest.trip("1").build())
      .createRealTimeFromScheduledTimes()
      .withCanceled()
      .build();

    assertTrue(skipByTripCancellationOrDeletion(tripTimes, DATE, false));
    assertFalse(skipByTripCancellationOrDeletion(tripTimes, DATE, true));
  }

  @Test
  void skipDeletedTrip() {
    var tripTimes = tripTimes(TransitRepositoryForTest.trip("1").build())
      .createRealTimeFromScheduledTimes()
      .withDeleted()
      .build();

    assertTrue(skipByTripCancellationOrDeletion(tripTimes, DATE, false));
    assertTrue(skipByTripCancellationOrDeletion(tripTimes, DATE, true));
  }

  private static TripTimes<?> tripTimes(Trip trip) {
    var stopTimes = TEST_MODEL.stopTimesEvery5Minutes(3, trip, "11:00");
    return TripTimesFactory.tripTimes(trip, stopTimes, new Deduplicator());
  }
}
