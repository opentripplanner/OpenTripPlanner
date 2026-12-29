package org.opentripplanner.ext.carpooling.internal;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.opentripplanner.ext.carpooling.CarpoolTestCoordinates.OSLO_CENTER;
import static org.opentripplanner.ext.carpooling.CarpoolTestCoordinates.OSLO_EAST;
import static org.opentripplanner.ext.carpooling.RoutableCarpoolTripTestData.withDummyVertices;

import java.time.Duration;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import org.junit.jupiter.api.Test;
import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.ext.carpooling.CarpoolTripTestData;
import org.opentripplanner.ext.carpooling.CarpoolingParameters;
import org.opentripplanner.ext.carpooling.model.CarpoolTrip;

class DefaultCarpoolingRepositoryTest {

  private static final ZonedDateTime NOON = ZonedDateTime.of(
    2026,
    6,
    5,
    12,
    0,
    0,
    0,
    ZoneId.of("Europe/Oslo")
  );

  @Test
  void removesTripsThatEndedBeforeTheThreshold() {
    var repository = new DefaultCarpoolingRepository(
      CarpoolingParameters.DEFAULT.expirySweepInterval()
    );
    var ended = withDummyVertices(tripEndingAt(NOON));
    var ongoing = withDummyVertices(tripEndingAt(NOON.plusHours(2)));
    repository.upsertCarpoolTrip(ended);
    repository.upsertCarpoolTrip(ongoing);

    int removed = repository.removeExpiredTrips(NOON.plusHours(1).toInstant(), Duration.ZERO);

    assertEquals(1, removed);
    assertThat(repository.getCarpoolTrips()).containsExactly(ongoing);
  }

  @Test
  void keepsTripsEndingExactlyAtTheThreshold() {
    var repository = new DefaultCarpoolingRepository(
      CarpoolingParameters.DEFAULT.expirySweepInterval()
    );
    var trip = withDummyVertices(tripEndingAt(NOON));
    repository.upsertCarpoolTrip(trip);

    int removed = repository.removeExpiredTrips(NOON.toInstant(), Duration.ZERO);

    assertEquals(0, removed);
    assertThat(repository.getCarpoolTrips()).containsExactly(trip);
  }

  @Test
  void returnsStoredTripById() {
    var repository = new DefaultCarpoolingRepository(
      CarpoolingParameters.DEFAULT.expirySweepInterval()
    );
    var trip = withDummyVertices(tripEndingAt(NOON));
    repository.upsertCarpoolTrip(trip);

    assertSame(trip, repository.getCarpoolTrip(trip.trip().getId()));
    assertNull(repository.getCarpoolTrip(FeedScopedId.ofNullable("TEST", "unknown")));
  }

  @Test
  void appliesTheExpiryDurationToTheCutOff() {
    var repository = new DefaultCarpoolingRepository(
      CarpoolingParameters.DEFAULT.expirySweepInterval()
    );
    var ended = withDummyVertices(tripEndingAt(NOON));
    var ongoing = withDummyVertices(tripEndingAt(NOON.plusHours(2)));
    repository.upsertCarpoolTrip(ended);
    repository.upsertCarpoolTrip(ongoing);

    // Cut-off is NOON.plusHours(3) - 2h = NOON.plusHours(1), so only the trip ending at noon expires.
    int removed = repository.removeExpiredTrips(NOON.plusHours(3).toInstant(), Duration.ofHours(2));

    assertEquals(1, removed);
    assertThat(repository.getCarpoolTrips()).containsExactly(ongoing);
  }

  @Test
  void throttlesSweepsToOncePerInterval() {
    var repository = new DefaultCarpoolingRepository(
      CarpoolingParameters.DEFAULT.expirySweepInterval()
    );
    repository.upsertCarpoolTrip(withDummyVertices(tripEndingAt(NOON)));

    // First sweep runs and purges the expired trip.
    assertEquals(1, repository.removeExpiredTrips(NOON.plusHours(1).toInstant(), Duration.ZERO));

    // A second, already-expired trip is added shortly after.
    var addedAfterSweep = withDummyVertices(tripEndingAt(NOON));
    repository.upsertCarpoolTrip(addedAfterSweep);

    // A call within the sweep interval is throttled: nothing is scanned or removed.
    assertEquals(
      0,
      repository.removeExpiredTrips(NOON.plusHours(1).plusMinutes(30).toInstant(), Duration.ZERO)
    );
    assertThat(repository.getCarpoolTrips()).containsExactly(addedAfterSweep);

    // Once the interval has elapsed the next call sweeps again.
    assertEquals(1, repository.removeExpiredTrips(NOON.plusHours(2).toInstant(), Duration.ZERO));
    assertThat(repository.getCarpoolTrips()).isEmpty();
  }

  @Test
  void countsTheTripsOfAFeed() {
    var repository = new DefaultCarpoolingRepository(
      CarpoolingParameters.DEFAULT.expirySweepInterval()
    );
    var trip = withDummyVertices(tripEndingAt(NOON));
    repository.upsertCarpoolTrip(trip);
    repository.upsertCarpoolTrip(trip);
    repository.upsertCarpoolTrip(withDummyVertices(tripEndingAt(NOON)));

    assertEquals(2, repository.countCarpoolTrips("TEST"));
    assertEquals(0, repository.countCarpoolTrips("OTHER"));
  }

  @Test
  void removedAndExpiredTripsAreNotCounted() {
    var repository = new DefaultCarpoolingRepository(
      CarpoolingParameters.DEFAULT.expirySweepInterval()
    );
    var removed = withDummyVertices(tripEndingAt(NOON.plusHours(2)));
    repository.upsertCarpoolTrip(removed);
    repository.upsertCarpoolTrip(withDummyVertices(tripEndingAt(NOON)));
    repository.upsertCarpoolTrip(withDummyVertices(tripEndingAt(NOON.plusHours(2))));

    repository.removeCarpoolTrip(removed.trip().getId());
    repository.removeCarpoolTrip(removed.trip().getId());
    repository.removeExpiredTrips(NOON.plusHours(1).toInstant(), Duration.ZERO);

    assertEquals(1, repository.countCarpoolTrips("TEST"));
  }

  private static CarpoolTrip tripEndingAt(ZonedDateTime endTime) {
    return CarpoolTripTestData.createSimpleTripWithTimes(
      OSLO_CENTER,
      OSLO_EAST,
      endTime.minusHours(1),
      endTime
    );
  }
}
