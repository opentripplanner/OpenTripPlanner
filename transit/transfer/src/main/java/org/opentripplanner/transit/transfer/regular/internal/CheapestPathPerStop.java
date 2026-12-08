package org.opentripplanner.transit.transfer.regular.internal;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import org.opentripplanner.raptor.data.stop.RaptorStopIndex;
import org.opentripplanner.raptor.spi.RaptorConstants;
import org.opentripplanner.transit.transfer.regular.spi.TransferPath;

/** Selects the cheapest of the paths a transfer search found, per target stop. */
final class CheapestPathPerStop {

  private CheapestPathPerStop() {}

  /**
   * The cheapest candidate per target stop, by generalized cost. The target stops that are not in
   * the stop index are dropped.
   */
  static <P> Map<Integer, TransferPath<P>> find(
    RaptorStopIndex stopIndex,
    Collection<TransferPath<P>> candidates
  ) {
    Map<Integer, TransferPath<P>> bestPerTargetStop = new HashMap<>();
    for (var candidate : candidates) {
      int toStop = stopIndex.toStopIndex(candidate.toStop());
      if (toStop == RaptorConstants.NOT_FOUND) {
        // The nearby stops may include flex stops, they can not be a target of a regular transfer
        continue;
      }
      var existing = bestPerTargetStop.get(toStop);
      if (existing == null || candidate.criteria().c1() < existing.criteria().c1()) {
        bestPerTargetStop.put(toStop, candidate);
      }
    }
    return bestPerTargetStop;
  }
}
