package org.opentripplanner.street.path;

import org.opentripplanner.core.model.basic.Cost;

/// Converts the weight of a street search into a generalized [Cost].
final class WeightMapper {

  /// The largest weight which fits into a [Cost], which stores centiseconds in an `int`:
  /// `Integer.MAX_VALUE` centiseconds are about 21.5 million seconds or 248 days. Larger weights
  /// are far beyond any sensible cost and are capped to it.
  static final double MAX_WEIGHT = Integer.MAX_VALUE / 100.0;

  private WeightMapper() {}

  /// The generalized cost of the given weight, capped to [#MAX_WEIGHT] so that it doesn't
  /// overflow.
  static Cost toCost(double weight) {
    return Cost.costOfSeconds(Math.min(weight, MAX_WEIGHT));
  }
}
