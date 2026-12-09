package org.opentripplanner.ext.ojp.mapping;

import java.util.Optional;
import org.opentripplanner.api.model.transit.FeedScopedIdMapper;
import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.ojp.schema.ojp.OJPStopEventRequestStructure;
import org.opentripplanner.ojp.schema.ojp.PlaceContextStructure;
import org.opentripplanner.ojp.schema.ojp.PlaceRefStructure;
import org.opentripplanner.ojp.schema.ojp.StopPlaceRefStructure;
import org.opentripplanner.ojp.schema.siri.StopPointRefStructure;
import org.opentripplanner.street.geometry.WgsCoordinate;

/// Extracts the location of a stop event request: either a stop, referenced by a `StopPointRef`
/// or a `StopPlaceRef`, or a coordinate.
public class StopEventLocationMapper {

  private final FeedScopedIdMapper idMapper;

  public StopEventLocationMapper(FeedScopedIdMapper idMapper) {
    this.idMapper = idMapper;
  }

  /// The id of the referenced stop. A `StopPointRef` takes precedence over a `StopPlaceRef`.
  public Optional<FeedScopedId> stopId(OJPStopEventRequestStructure ser) {
    return stopPointRef(ser)
      .or(() -> stopPlaceRef(ser))
      .flatMap(idMapper::parse);
  }

  /// The coordinate of the request's geo position.
  public Optional<WgsCoordinate> coordinate(OJPStopEventRequestStructure ser) {
    return placeRef(ser)
      .map(PlaceRefStructure::getGeoPosition)
      .map(c -> new WgsCoordinate(c.getLatitude(), c.getLongitude()));
  }

  private static Optional<String> stopPointRef(OJPStopEventRequestStructure ser) {
    return placeRef(ser)
      .map(PlaceRefStructure::getStopPointRef)
      .map(StopPointRefStructure::getValue);
  }

  private static Optional<String> stopPlaceRef(OJPStopEventRequestStructure ser) {
    return placeRef(ser)
      .map(PlaceRefStructure::getStopPlaceRef)
      .map(StopPlaceRefStructure::getValue);
  }

  private static Optional<PlaceRefStructure> placeRef(OJPStopEventRequestStructure ser) {
    return Optional.ofNullable(ser.getLocation()).map(PlaceContextStructure::getPlaceRef);
  }
}
