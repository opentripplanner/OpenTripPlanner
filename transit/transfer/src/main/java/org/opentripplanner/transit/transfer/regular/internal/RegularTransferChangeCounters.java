package org.opentripplanner.transit.transfer.regular.internal;

import java.util.concurrent.atomic.LongAdder;
import org.opentripplanner.transit.transfer.regular.api.report.RegularTransferChangeMetrics;

/**
 * The counters of the changes of all repositories, see {@link RegularTransferChangeMetrics}. The
 * lifecycle owns one instance, and each repository continuing from one of its snapshots counts
 * into it.
 * <p>
 * This class is thread-safe.
 */
final class RegularTransferChangeCounters implements RegularTransferChangeMetrics {

  private final LongAdder preparedAgain = new LongAdder();

  void preparedAgain() {
    preparedAgain.increment();
  }

  @Override
  public long preparedAgainCount() {
    return preparedAgain.sum();
  }
}
