package org.opentripplanner.transit.transfer.regular;

import java.util.Set;
import org.opentripplanner.transit.transfer.regular.api.RegularTransfersService;
import org.opentripplanner.transit.transfer.regular.api.report.RegularTransferCacheMetrics;
import org.opentripplanner.transit.transfer.regular.api.report.RegularTransferCacheReport;
import org.opentripplanner.transit.transfer.regular.api.report.RegularTransferChangeMetrics;
import org.opentripplanner.transit.transfer.regular.spi.TransferRequestMapper;

/**
 * A read-only snapshot of the {@link RegularTransferRepository}, and the read access to the
 * regular transfers. A new snapshot is published each time a transaction that touched the
 * repository commits. A request resolves one snapshot at its start and uses it for both routing
 * and recovering the path of a transfer used in an itinerary, so the two are always consistent.
 * <p>
 * The paths are immutable. The only mutable state is a cache of the Raptor transfers derived from
 * them, see {@link RegularTransfersService#raptorTransfers}.
 *
 * @param <P> the street path type
 * @param <R> the request type, see {@link TransferRequestMapper}
 */
public interface RegularTransferRepositorySnapshot<P, R> {
  /**
   * The regular transfers of {@code request}. The request is mapped to user preferences, and the
   * closest profile is found, once; use the returned view for everything the request needs, both
   * routing and recovering the paths of the transfers used in an itinerary.
   */
  RegularTransfersService<P> forRequest(R request);

  /**
   * Create the Raptor transfers of the profiles and of the warmup entries of the configuration, and
   * put them in the cache. Call it when the server starts, before the first request, so the
   * requests with these preferences do not wait for the transfers to be created. The cache is
   * carried forward to the next snapshots, so this is only needed for the first snapshot. Does
   * nothing if the snapshot has no profiles configured.
   */
  void warmUp();

  /**
   * A report of the keys of the cache of the Raptor transfers, and how many requests used each.
   * The report is empty if the statistics are not enabled.
   */
  RegularTransferCacheReport cacheReport();

  /**
   * The counters of the cache of the Raptor transfers, for monitoring. The counters are shared by
   * the snapshots, so they keep counting when a new snapshot is published.
   */
  RegularTransferCacheMetrics cacheMetrics();

  /**
   * The counters of the changes of the transfers, for monitoring. The counters are shared by the
   * snapshots, so they keep counting when a new snapshot is published.
   */
  RegularTransferChangeMetrics changeMetrics();

  /**
   * Prepare a change that closes the given facilities and opens all others, against this snapshot:
   * select the paths the transfers use, and re-cost the Raptor transfers of the profiles and the
   * warmup entries. This is the heavy part of the change, and can run on any thread, so it does not
   * have to run on the writer thread. If the closed facilities are the ones of the snapshot, nothing
   * is re-costed, and the change is cheap. The snapshot is not changed: the change is applied with
   * {@link RegularTransferRepository#apply}.
   *
   * @param closedFacilityIds the ids of all closed facilities. The set is copied, not retained.
   */
  RegularTransferChange prepareClosedFacilities(Set<String> closedFacilityIds);
}
