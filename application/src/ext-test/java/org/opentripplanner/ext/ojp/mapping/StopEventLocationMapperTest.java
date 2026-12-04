package org.opentripplanner.ext.ojp.mapping;

import static com.google.common.truth.Truth.assertThat;
import static org.opentripplanner.core.model.id.FeedScopedIdForTestFactory.id;

import org.junit.jupiter.api.Test;
import org.opentripplanner.api.model.transit.DefaultFeedIdMapper;
import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.ojp.schema.ojp.OJPStopEventRequestStructure;
import org.opentripplanner.ojp.schema.ojp.PlaceContextStructure;
import org.opentripplanner.ojp.schema.ojp.PlaceRefStructure;
import org.opentripplanner.ojp.schema.ojp.StopPlaceRefStructure;
import org.opentripplanner.ojp.schema.siri.LocationStructure;
import org.opentripplanner.ojp.schema.siri.StopPointRefStructure;
import org.opentripplanner.street.geometry.WgsCoordinate;

class StopEventLocationMapperTest {

  private static final FeedScopedId STOP_POINT_ID = id("quay1");
  private static final FeedScopedId STOP_PLACE_ID = id("station1");
  private static final double LAT = 47.3769;
  private static final double LON = 8.5417;

  private static final StopEventLocationMapper MAPPER = new StopEventLocationMapper(
    new DefaultFeedIdMapper()
  );

  @Test
  void stopPointRef() {
    var ser = request(
      new PlaceRefStructure().withStopPointRef(stopPoint(STOP_POINT_ID.toString()))
    );
    assertThat(MAPPER.stopId(ser)).hasValue(STOP_POINT_ID);
  }

  @Test
  void stopPlaceRef() {
    var ser = request(
      new PlaceRefStructure().withStopPlaceRef(stopPlace(STOP_PLACE_ID.toString()))
    );
    assertThat(MAPPER.stopId(ser)).hasValue(STOP_PLACE_ID);
  }

  @Test
  void stopPointRefTakesPrecedenceOverStopPlaceRef() {
    var ser = request(
      new PlaceRefStructure()
        .withStopPointRef(stopPoint(STOP_POINT_ID.toString()))
        .withStopPlaceRef(stopPlace(STOP_PLACE_ID.toString()))
    );
    assertThat(MAPPER.stopId(ser)).hasValue(STOP_POINT_ID);
  }

  @Test
  void invalidId() {
    var ser = request(new PlaceRefStructure().withStopPointRef(stopPoint("no-feed-id")));
    assertThat(MAPPER.stopId(ser)).isEmpty();
  }

  @Test
  void coordinate() {
    var ser = request(new PlaceRefStructure().withGeoPosition(location()));
    assertThat(MAPPER.coordinate(ser)).hasValue(new WgsCoordinate(LAT, LON));
    assertThat(MAPPER.stopId(ser)).isEmpty();
  }

  @Test
  void stopAndCoordinate() {
    var ser = request(
      new PlaceRefStructure()
        .withStopPlaceRef(stopPlace(STOP_PLACE_ID.toString()))
        .withGeoPosition(location())
    );
    assertThat(MAPPER.stopId(ser)).hasValue(STOP_PLACE_ID);
    assertThat(MAPPER.coordinate(ser)).hasValue(new WgsCoordinate(LAT, LON));
  }

  @Test
  void emptyPlaceRef() {
    var ser = request(new PlaceRefStructure());
    assertThat(MAPPER.stopId(ser)).isEmpty();
    assertThat(MAPPER.coordinate(ser)).isEmpty();
  }

  @Test
  void noPlaceRef() {
    var ser = new OJPStopEventRequestStructure().withLocation(new PlaceContextStructure());
    assertThat(MAPPER.stopId(ser)).isEmpty();
    assertThat(MAPPER.coordinate(ser)).isEmpty();
  }

  @Test
  void noLocation() {
    var ser = new OJPStopEventRequestStructure();
    assertThat(MAPPER.stopId(ser)).isEmpty();
    assertThat(MAPPER.coordinate(ser)).isEmpty();
  }

  private static OJPStopEventRequestStructure request(PlaceRefStructure placeRef) {
    return new OJPStopEventRequestStructure().withLocation(
      new PlaceContextStructure().withPlaceRef(placeRef)
    );
  }

  private static StopPointRefStructure stopPoint(String value) {
    return new StopPointRefStructure().withValue(value);
  }

  private static StopPlaceRefStructure stopPlace(String value) {
    return new StopPlaceRefStructure().withValue(value);
  }

  private static LocationStructure location() {
    return new LocationStructure().withLatitude(LAT).withLongitude(LON);
  }
}
