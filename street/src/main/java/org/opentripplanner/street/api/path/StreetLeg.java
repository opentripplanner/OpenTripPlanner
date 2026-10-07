package org.opentripplanner.street.api.path;

import java.time.Instant;
import java.util.List;
import java.util.OptionalDouble;
import org.jspecify.annotations.Nullable;
import org.locationtech.jts.geom.LineString;
import org.opentripplanner.street.api.path.step.StreetStep;
import org.opentripplanner.street.model.elevation.ElevationProfile;
import org.opentripplanner.street.search.TraverseMode;

/**
 * A part of a {@link StreetPath} which is traversed in a single street mode, see
 * {@link StreetPath#computeLegs(double, StreetDetailsService)}. Note, walking a bike does not start a new leg.
 */
public interface StreetLeg {
  Instant startTime();

  Instant endTime();

  /**
   * The mode of the leg. If a vehicle is rented, this is the mode of the rented vehicle.
   */
  TraverseMode computeMode();

  StreetLegPlace from();

  StreetLegPlace to();

  double distanceMeters();

  int generalizedCost();

  LineString geometry();

  /**
   * The elevation profile of the leg, or null if no elevation data is available.
   */
  @Nullable
  ElevationProfile elevationProfile();

  /**
   * The total elevation gained and lost along the leg.
   */
  ElevationChange elevationChange();

  /**
   * The turn-by-turn directions of this leg.
   */
  List<StreetStep> steps();

  /**
   * Whether the leg is traversed with a rented vehicle.
   */
  boolean rentedVehicle();

  /**
   * Whether the leg ends while still renting a vehicle picked up at a rental station.
   */
  boolean arrivesWithRentedVehicleFromStation();

  /**
   * The network of the rented vehicle, or null if no vehicle is rented or the network is unknown.
   */
  @Nullable
  String vehicleRentalNetwork();

  /**
   * The steepest slope of the street edges of this leg, or empty if none of the edges have
   * elevation data.
   * <p>
   * The slope is the absolute ratio of rise to run, independent of the direction of travel, as a
   * fraction of 1: 9 percent is 0.09. This is the same unit as the wheelchair max slope preference.
   */
  OptionalDouble maxSlope();

  /**
   * Whether all edges of this leg that carry wheelchair accessibility information are wheelchair
   * accessible. Edges without such information do not affect the result.
   */
  boolean isWheelchairAccessible();
}
