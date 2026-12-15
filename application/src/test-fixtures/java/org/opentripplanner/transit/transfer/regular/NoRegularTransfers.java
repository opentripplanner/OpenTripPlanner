package org.opentripplanner.transit.transfer.regular;

import java.util.Collections;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.opentripplanner.raptor.data.transfers.regular.RaptorRegularTransferService;
import org.opentripplanner.raptor.spi.RaptorTransfer;
import org.opentripplanner.routing.api.request.RouteRequest;
import org.opentripplanner.street.api.path.SerializableStreetPath;
import org.opentripplanner.transit.transfer.regular.api.RegularTransfersService;
import org.opentripplanner.transit.transfer.regular.api.report.RegularTransferCacheMetrics;
import org.opentripplanner.transit.transfer.regular.api.report.RegularTransferCacheReport;
import org.opentripplanner.transit.transfer.regular.api.report.RegularTransferChangeMetrics;

/**
 * A regular-transfer snapshot without any transfers, for tests that route without regular
 * transfers. Use {@code TestServerContext.createRegularTransfers} to route with the transfers
 * generated from the test graph.
 */
public final class NoRegularTransfers {

  private NoRegularTransfers() {}

  public static RegularTransferRepositorySnapshot<SerializableStreetPath, RouteRequest> snapshot() {
    return SNAPSHOT;
  }

  public static RegularTransfersService<SerializableStreetPath> transfers() {
    return TRANSFERS;
  }

  public static RaptorRegularTransferService service() {
    return SERVICE;
  }

  private static final RaptorRegularTransferService SERVICE = new RaptorRegularTransferService() {
    @Override
    public Iterator<? extends RaptorTransfer> getTransfersFromStop(int fromStop) {
      return Collections.emptyIterator();
    }

    @Override
    public Iterator<? extends RaptorTransfer> getTransfersToStop(int toStop) {
      return Collections.emptyIterator();
    }
  };

  private static final RegularTransfersService<SerializableStreetPath> TRANSFERS =
    new RegularTransfersService<>() {
      @Override
      public RaptorRegularTransferService raptorTransfers() {
        return SERVICE;
      }

      @Nullable
      @Override
      public SerializableStreetPath findPath(int fromStop, int toStop) {
        return null;
      }

      @Override
      public Map<Integer, SerializableStreetPath> findPathsFrom(int fromStop) {
        return Map.of();
      }
    };

  private static final RegularTransferRepositorySnapshot<
    SerializableStreetPath,
    RouteRequest
  > SNAPSHOT = new RegularTransferRepositorySnapshot<>() {
    @Override
    public RegularTransfersService<SerializableStreetPath> forRequest(RouteRequest request) {
      return TRANSFERS;
    }

    @Override
    public void warmUp() {}

    @Override
    public RegularTransferCacheReport cacheReport() {
      return RegularTransferCacheReport.DISABLED;
    }

    @Override
      public RegularTransferChangeMetrics changeMetrics() {
        return () -> 0;
      }

      @Override
    public RegularTransferCacheMetrics cacheMetrics() {
      return new RegularTransferCacheMetrics() {
        @Override
        public long size() {
          return 0;
        }

        @Override
        public long hitCount() {
          return 0;
        }

        @Override
        public long missCount() {
          return 0;
        }

        @Override
        public long putCount() {
          return 0;
        }

        @Override
        public long evictionCount() {
          return 0;
        }

        @Override
        public long loadFailureCount() {
          return 0;
        }

        @Override
        public long totalLoadTimeNanos() {
          return 0;
        }
      };
    }
@Override
      public RegularTransferChange prepareClosedFacilities(Set<String> closedFacilityIds) {
        throw new UnsupportedOperationException("There are no transfers to change");
      }
    };
}
