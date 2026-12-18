package org.opentripplanner.ext.ojp.mapping;

import org.opentripplanner.core.geometry.WgsCoordinate;
import org.opentripplanner.ojp.schema.siri.LocationStructure;

class LocationMapper {

  static LocationStructure map(WgsCoordinate coord) {
    return new LocationStructure().withLatitude(coord.latitude()).withLongitude(coord.longitude());
  }
}
