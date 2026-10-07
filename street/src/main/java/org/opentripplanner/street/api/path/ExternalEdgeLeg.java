package org.opentripplanner.street.api.path;

import java.time.Instant;
import java.util.List;
import java.util.OptionalDouble;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;
import org.locationtech.jts.geom.LineString;
import org.opentripplanner.street.api.path.step.StreetStep;
import org.opentripplanner.street.model.edge.ExternalLegEdge;
import org.opentripplanner.street.model.edge.WheelchairTraversalInformation;
import org.opentripplanner.street.model.elevation.ElevationProfile;
import org.opentripplanner.street.search.TraverseMode;

/**
 * A leg consisting of a single {@link ExternalLegEdge}. The street module does not know what the
 * edge represents, so it is up to the caller to turn it into something meaningful.
 * <p>
 * The values are taken from the states before and after traversing the edge. An external edge
 * has no elevation data and no turn-by-turn directions.
 *
 * @deprecated This is a temporary stopgap so that flex trips, which are modelled as edges in the
 * street graph, can be returned as a leg of a {@link StreetPath}. It will be refactored away once
 * flex no longer depends on internal street model classes.
 */
@Deprecated
public record ExternalEdgeLeg(
  ExternalLegEdge edge,
  TraverseMode mode,
  Instant startTime,
  Instant endTime,
  StreetLegPlace from,
  StreetLegPlace to,
  double distance_m,
  int generalizedCost,
  Supplier<LineString> geometrySupplier,
  boolean rentedVehicle,
  boolean arrivesWithRentedVehicleFromStation,
  @Nullable String vehicleRentalNetwork
) implements StreetLeg {
  @Nullable
  @Override
  public ElevationProfile elevationProfile() {
    return null;
  }

  @Override
  public ElevationChange elevationChange() {
    return ElevationChange.ZERO;
  }

  @Override
  public List<StreetStep> steps() {
    return List.of();
  }

  @Override
  public OptionalDouble maxSlope() {
    return OptionalDouble.empty();
  }

  @Override
  public boolean isWheelchairAccessible() {
    return !(edge instanceof WheelchairTraversalInformation info) || info.isWheelchairAccessible();
  }

  @Override
  public double distanceMeters() {
    return distance_m;
  }

  @Override
  public LineString geometry() {
    return geometrySupplier.get();
  }

  @Override
  public TraverseMode computeMode() {
    return mode;
  }
}
