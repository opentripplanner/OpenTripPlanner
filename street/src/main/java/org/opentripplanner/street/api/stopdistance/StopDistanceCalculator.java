package org.opentripplanner.street.api.stopdistance;

import java.util.List;
import org.opentripplanner.core.model.id.FeedScopedId;

/// Compares the straight-line distance between nearby transit stops with the walking distance along
/// the street network. Large differences, or stops that cannot be reached at all, usually point to
/// problems in the OSM data.
///
/// Implementations must be thread-safe, so that [#calculate] can be called for many stops in
/// parallel.
public interface StopDistanceCalculator {
  /// Calculate the distances from the given stop to every other stop within the straight-line
  /// radius.
  List<StopDistance> calculate(FeedScopedId originStopId);
}
