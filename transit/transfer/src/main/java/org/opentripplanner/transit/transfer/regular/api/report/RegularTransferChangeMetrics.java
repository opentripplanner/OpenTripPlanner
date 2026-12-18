package org.opentripplanner.transit.transfer.regular.api.report;

/**
 * The counters of the changes of the transfers, for monitoring. They are cumulative and shared by
 * the repositories and snapshots of all transactions, so they keep counting when a new snapshot is
 * published.
 * <p>
 * Implementations are thread-safe.
 */
public interface RegularTransferChangeMetrics {
  /**
   * The number of changes prepared again on the writer thread, because the transfers or the closed
   * facilities changed between preparing the change and applying it.
   */
  long preparedAgainCount();
}
