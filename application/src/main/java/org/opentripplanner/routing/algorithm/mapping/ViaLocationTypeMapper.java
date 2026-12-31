package org.opentripplanner.routing.algorithm.mapping;

import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.opentripplanner.model.plan.leg.ViaLocationType;
import org.opentripplanner.routing.api.request.via.ViaLocation;
import org.opentripplanner.street.model.vertex.TemporaryStreetLocation;
import org.opentripplanner.transit.model.site.StopLocation;

/**
 * Maps the places of an itinerary to a {@link ViaLocationType}. A stop is matched by its id against
 * the via locations of the request. Coordinate location is matched by a flag on the location.
 */
public class ViaLocationTypeMapper {

  @Nullable
  public static ViaLocationType map(List<ViaLocation> viaLocations, StopLocation stop) {
    return viaLocations
      .stream()
      .flatMap(viaLocation ->
        viaLocation
          .stopLocationIds()
          .stream()
          .map(stopId -> {
            // This might yield to false positive matches (stop location is visited multiple times
            // in an itinerary), but those cases should be quite rare.
            if (stopId.equals(stop.getId()) || stopId.equals(stop.getStationOrStopId())) {
              return viaLocation.isPassThroughLocation()
                ? ViaLocationType.PASS_THROUGH
                : ViaLocationType.VISIT;
            }
            return null;
          })
      )
      .filter(Objects::nonNull)
      .findFirst()
      .orElse(null);
  }

  @Nullable
  public static ViaLocationType map(TemporaryStreetLocation location) {
    return location.isViaLocation() ? ViaLocationType.VISIT : null;
  }
}
