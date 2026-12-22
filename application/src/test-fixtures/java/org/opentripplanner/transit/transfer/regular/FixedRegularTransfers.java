package org.opentripplanner.transit.transfer.regular;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.opentripplanner.raptor.data.transfers.regular.RaptorRegularTransferService;
import org.opentripplanner.routing.api.request.RouteRequest;
import org.opentripplanner.street.api.path.SerializableStreetPath;
import org.opentripplanner.transit.model.site.StopLocation;
import org.opentripplanner.transit.transfer.regular.api.RegularTransfersService;
import org.opentripplanner.transit.transfer.regular.api.report.RegularTransferCacheMetrics;
import org.opentripplanner.transit.transfer.regular.api.report.RegularTransferCacheReport;
import org.opentripplanner.transit.transfer.regular.api.report.RegularTransferChangeMetrics;

/**
 * A regular-transfer snapshot with a fixed set of transfer paths, for tests that only recover the
 * path of a transfer. The same paths are returned for every request, and there are no Raptor
 * transfers. Use {@link NoRegularTransfers} for a snapshot without any transfers.
 */
public final class FixedRegularTransfers {

  private final Map<Key, SerializableStreetPath> paths = new HashMap<>();

  private FixedRegularTransfers() {}

  public static FixedRegularTransfers of() {
    return new FixedRegularTransfers();
  }

  /** Add the path of the transfer from {@code from} to {@code to}. */
  public FixedRegularTransfers add(
    StopLocation from,
    StopLocation to,
    SerializableStreetPath path
  ) {
    paths.put(new Key(from.getIndex(), to.getIndex()), path);
    return this;
  }

  public RegularTransferRepositorySnapshot<SerializableStreetPath, RouteRequest> snapshot() {
    var paths = Map.copyOf(this.paths);
    var transfers = new RegularTransfersService<SerializableStreetPath>() {
      @Override
      public RaptorRegularTransferService raptorTransfers() {
        return NoRegularTransfers.service();
      }

      @Nullable
      @Override
      public SerializableStreetPath findPath(int fromStop, int toStop) {
        return paths.get(new Key(fromStop, toStop));
      }

      @Override
      public Map<Integer, SerializableStreetPath> findPathsFrom(int fromStop) {
        return paths
          .entrySet()
          .stream()
          .filter(e -> e.getKey().fromStop() == fromStop)
          .collect(Collectors.toUnmodifiableMap(e -> e.getKey().toStop(), Map.Entry::getValue));
      }
    };
    var noTransfers = NoRegularTransfers.snapshot();

    return new RegularTransferRepositorySnapshot<>() {
      @Override
      public RegularTransfersService<SerializableStreetPath> forRequest(RouteRequest request) {
        return transfers;
      }

      @Override
      public void warmUp() {}

      @Override
      public RegularTransferCacheReport cacheReport() {
        return noTransfers.cacheReport();
      }

      @Override
      public RegularTransferCacheMetrics cacheMetrics() {
        return noTransfers.cacheMetrics();
      }

      @Override
      public RegularTransferChangeMetrics changeMetrics() {
        return noTransfers.changeMetrics();
      }

      @Override
      public RegularTransferChange prepareClosedFacilities(Set<String> closedFacilityIds) {
        throw new UnsupportedOperationException("The fixed transfers can not be changed");
      }
    };
  }

  private record Key(int fromStop, int toStop) {}
}
