package org.opentripplanner.routing.algorithm.mapping;

import java.util.List;
import java.util.Objects;
import java.util.OptionalDouble;
import org.opentripplanner.model.plan.Itinerary;
import org.opentripplanner.model.plan.leg.StreetLeg;
import org.opentripplanner.routing.api.request.preference.WheelchairPreferences;

public class ItinerariesHelper {

  public static List<Itinerary> decorateItinerariesWithRequestData(
    List<Itinerary> itineraries,
    boolean wheelchairEnabled,
    WheelchairPreferences wheelchairPreferences
  ) {
    if (!wheelchairEnabled) {
      return itineraries;
    }
    return itineraries
      .stream()
      .map(it -> decorateWithMaxSlope(it, wheelchairPreferences))
      .toList();
  }

  /**
   * Communicate the fact that the only way we were able to get a response was by removing a slope
   * limit.
   */
  private static Itinerary decorateWithMaxSlope(
    Itinerary itinerary,
    WheelchairPreferences wheelchairPreferences
  ) {
    var maxSlope = getMaxSlope(itinerary);
    if (maxSlope.isEmpty()) {
      return itinerary;
    }
    return itinerary
      .copyOf()
      .withMaxSlope(wheelchairPreferences.maxSlope(), maxSlope.getAsDouble())
      .build();
  }

  private static OptionalDouble getMaxSlope(Itinerary it) {
    return it
      .legs()
      .stream()
      .filter(StreetLeg.class::isInstance)
      .map(StreetLeg.class::cast)
      .map(StreetLeg::maxSlope)
      .filter(Objects::nonNull)
      .mapToDouble(Double::doubleValue)
      .max();
  }
}
