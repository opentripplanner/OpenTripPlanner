package org.opentripplanner.street.model.elevation;

import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.CoordinateSequence;

/**
 * Computes slope-related cost factors for an edge from its elevation profile.
 * <p>
 * Bicycle speed and safety derive from {@link BicycleSlopeSpeedFunction}, a quadratic
 * B-spline fitted to analytical cycling data. The bike work cost uses a cubic energy term
 * ({@link #ENERGY_PER_METER_ON_FLAT} + {@link #ENERGY_SLOPE_FACTOR}&middot;slope&sup3;) and
 * the walking effective length uses {@link ToblersHikingFunction}.
 * <p>
 * Segments with a slope above &plusmn;100% are treated as raster/OSM data glitches and
 * flattened to zero entirely (see {@link #MAX_ABS_SLOPE}); the real slope is preserved for
 * everything between &plusmn;35% and &plusmn;100% so that wheelchair reluctance, walking
 * length and bike energy still see genuine steep terrain. The B-spline itself clamps its
 * input to &plusmn;35% internally to stay within its valid domain.
 */
public class SlopeCostCalculator {

  private static final double ENERGY_PER_METER_ON_FLAT = 1;

  private static final double ENERGY_SLOPE_FACTOR = 4000;

  private static final double MAX_SLOPE_WALK_EFFECTIVE_LENGTH_FACTOR = 3;

  private static final ToblersHikingFunction TOBLER_WALKING_FUNCTION = new ToblersHikingFunction(
    MAX_SLOPE_WALK_EFFECTIVE_LENGTH_FACTOR
  );

  private static final double MAX_ABS_SLOPE = 1.0;

  // Custom uphill slope penalties
  private static final double UPHILL_SLOPE_THRESHOLD = 0.03;
  private static final double CLIMB_COUNT_PENALTY_METERS = 30.0;

  public static SlopeCosts getSlopeCosts(CoordinateSequence elev) {
    Coordinate[] coordinates = elev.toCoordinateArray();
    boolean flattened = false;
    double maxSlope = 0;
    double slopeSpeedEffectiveLength = 0;
    double slopeWorkCost = 0;
    double slopeSafetyCost = 0;
    double effectiveWalkLength = 0;
    boolean inUphill = false;
    double[] lengths = getLengthsFromElevation(elev);
    double trueLength = lengths[0];
    double flatLength = lengths[1];
    if (flatLength < 1e-3) {
      return new SlopeCosts(1.0, 1.0, 0.0, 0.0, 1.0, false, 1.0);
    }
    double lengthMultiplier = trueLength / flatLength;
    for (int i = 0; i < coordinates.length - 1; ++i) {
      double run = coordinates[i + 1].x - coordinates[i].x;
      double rise = coordinates[i + 1].y - coordinates[i].y;
      if (run == 0) {
        continue;
      }
      double slope = rise / run;
      if (slope > MAX_ABS_SLOPE || slope < -MAX_ABS_SLOPE) {
        slope = 0;
        flattened = true;
      }
      if (maxSlope < Math.abs(slope)) {
        maxSlope = Math.abs(slope);
      }

      double slope_or_zero = Math.max(slope, 0);
      double hypotenuse = Math.sqrt(rise * rise + run * run);
      double energy =
        hypotenuse *
        (ENERGY_PER_METER_ON_FLAT +
          ENERGY_SLOPE_FACTOR * slope_or_zero * slope_or_zero * slope_or_zero);
      slopeWorkCost += energy;
      double slopeSpeedCoef = BicycleSlopeSpeedFunction.coefficient(slope, coordinates[i].y);
      slopeSpeedEffectiveLength += run / slopeSpeedCoef;
      double safetyCost = hypotenuse * (slopeSpeedCoef - 1) * 0.25;
      if (safetyCost > 0) {
        slopeSafetyCost += safetyCost;
      }
      effectiveWalkLength += calculateEffectiveWalkLength(run, rise);

      // Count each distinct uphill climb (>= 3% grade)
      if (slope >= UPHILL_SLOPE_THRESHOLD) {
        if (!inUphill) {
          effectiveWalkLength += CLIMB_COUNT_PENALTY_METERS;
          inUphill = true;
        }
      } else {
        inUphill = false;
      }
    }
    return new SlopeCosts(
      slopeSpeedEffectiveLength / flatLength,
      slopeWorkCost / flatLength,
      slopeSafetyCost,
      maxSlope,
      lengthMultiplier,
      flattened,
      effectiveWalkLength / flatLength
    );
  }

  /**
   * Custom walking effective length applying stepped penalties for uphill grades:
   * - >= 8%: 4.0x
   * - >= 5%: 2.5x
   * - >= 3%: 1.5x
   * - otherwise: Tobler's hiking function
   */
  static double calculateEffectiveWalkLength(double run, double rise) {
    double slope = rise / run;
    if (slope >= 0.08) {
      return run * 4.0;
    } else if (slope >= 0.05) {
      return run * 2.5;
    } else if (slope >= 0.03) {
      return run * 1.5;
    }
    return run * TOBLER_WALKING_FUNCTION.calculateHorizontalWalkingDistanceMultiplier(run, rise);
  }

  private static double[] getLengthsFromElevation(CoordinateSequence elev) {
    double trueLength = 0;
    double flatLength = 0;
    double lastX = elev.getX(0);
    double lastY = elev.getY(0);
    for (int i = 1; i < elev.size(); ++i) {
      Coordinate c = elev.getCoordinate(i);
      double x = c.x - lastX;
      double y = c.y - lastY;
      trueLength += Math.sqrt(x * x + y * y);
      flatLength += x;
      lastX = c.x;
      lastY = c.y;
    }
    return new double[] { trueLength, flatLength };
  }
}
