package org.opentripplanner.transfer.configure;

import dagger.Module;
import dagger.Provides;
import jakarta.inject.Singleton;
import java.util.Optional;
import org.opentripplanner.core.framework.transaction.configure.TransitDomain;
import org.opentripplanner.core.model.transaction.RepositoryHandle;
import org.opentripplanner.core.model.transaction.RepositoryRegistry;
import org.opentripplanner.framework.application.OTPFeature;
import org.opentripplanner.routing.api.request.RouteRequest;
import org.opentripplanner.standalone.config.RouterConfig;
import org.opentripplanner.street.api.path.SerializableStreetPath;
import org.opentripplanner.street.graph.Graph;
import org.opentripplanner.transit.service.TransitRepository;
import org.opentripplanner.transit.transfer.regular.RegularTransferBuildRepository;
import org.opentripplanner.transit.transfer.regular.RegularTransferRepository;
import org.opentripplanner.transit.transfer.regular.RegularTransferRepositorySnapshot;
import org.opentripplanner.transit.transfer.regular.api.parameters.TransferParameters;
import org.opentripplanner.transit.transfer.regular.api.report.RegularTransferCacheMetrics;
import org.opentripplanner.transit.transfer.regular.api.report.RegularTransferChangeMetrics;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Wires the regular-transfer repository for routing. The runtime repository is created from the
 * build repository and registered on the transit domain's transaction framework; requests read
 * its snapshot through the returned handle, updaters write through it.
 */
@Module
public class RegularTransferRepositoryModule {

  private static final Logger LOG = LoggerFactory.getLogger(RegularTransferRepositoryModule.class);

  /**
   * Converts the build repository into the runtime repository, and seals it. From now on regular
   * transfers are only updated through the handle. See
   * {@link StreetTransferFactory#registerRepository}.
   * <p>
   * A warning is logged if an elevator status updater is configured, but the graph has no
   * alternative transfer paths.
   * <p>
   * Registration is not thread-safe, so the handle must be created at startup, before the updaters
   * start - not lazily by the first request. The transit repository must be indexed.
   * <p>
   * The street parameters of the transfers that are different from the {@code routingDefaults} of
   * the router configuration are logged as a warning for each profile type.
   */
  @Provides
  @Singleton
  public static RepositoryHandle<
    RegularTransferRepositorySnapshot<SerializableStreetPath, RouteRequest>,
    RegularTransferRepository<SerializableStreetPath>
  > regularTransferRepositoryHandle(
    @TransitDomain RepositoryRegistry repositoryRegistry,
    RegularTransferBuildRepository<SerializableStreetPath> buildRepository,
    TransferParameters<RouteRequest> transferParameters,
    RouterConfig routerConfig,
    Graph graph,
    TransitRepository transitRepository
  ) {
    for (var warning : TransferRequestDifferences.warnings(
      transferParameters,
      routerConfig.routingRequestDefaults()
    )) {
      LOG.warn(warning);
    }
    missingElevatorAlternativesWarning(
      buildRepository.hasPathAlternatives(),
      routerConfig.updaterConfig().getSiriFmElevatorUpdaterParameters().size()
    ).ifPresent(LOG::warn);
    return StreetTransferFactory.registerRepository(
      repositoryRegistry,
      buildRepository,
      transferParameters,
      graph,
      transitRepository,
      routerConfig.transitTuningConfig().transferCacheMaxSize(),
      OTPFeature.ReportApi.isOn()
    );
  }

  /**
   * The warning to log if the elevator status is updated at runtime, but the graph has no
   * alternative transfer paths. The transfers then do not follow the elevator status.
   *
   * @param pathAlternatives        whether the graph was built with alternative transfer paths
   * @param elevatorStatusUpdaters  the number of elevator status updaters configured
   */
  static Optional<String> missingElevatorAlternativesWarning(
    boolean pathAlternatives,
    int elevatorStatusUpdaters
  ) {
    if (pathAlternatives || elevatorStatusUpdaters == 0) {
      return Optional.empty();
    }
    return Optional.of(
      "An elevator status updater (siri-fm-elevator) is configured, but the graph was built " +
        "without 'elevatorAlternatives' in the transfer configuration. The regular transfers do " +
        "not follow the elevator status: a transfer can keep using an elevator that is out of " +
        "service, or stay missing after it is back in service, until OTP is restarted. Build the " +
        "graph with 'elevatorAlternatives' set to true."
    );
  }

  /**
   * The counters of the cache of the Raptor transfers, for the monitoring. They are shared by all
   * snapshots, so the counters of the first snapshot are the ones of every snapshot.
   */
  @Provides
  @Singleton
  public static RegularTransferCacheMetrics regularTransferCacheMetrics(
    @TransitDomain RepositoryRegistry repositoryRegistry,
    RepositoryHandle<
      RegularTransferRepositorySnapshot<SerializableStreetPath, RouteRequest>,
      RegularTransferRepository<SerializableStreetPath>
    > regularTransferRepositoryHandle
  ) {
    return regularTransferRepositoryHandle
      .repositorySnapshot(repositoryRegistry.scope())
      .cacheMetrics();
  }

  /**
   * The counters of the changes of the transfers, for the monitoring. They are shared by all
   * snapshots, so the counters of the first snapshot are the ones of every snapshot.
   */
  @Provides
  @Singleton
  public static RegularTransferChangeMetrics regularTransferChangeMetrics(
    @TransitDomain RepositoryRegistry repositoryRegistry,
    RepositoryHandle<
      RegularTransferRepositorySnapshot<SerializableStreetPath, RouteRequest>,
      RegularTransferRepository<SerializableStreetPath>
    > regularTransferRepositoryHandle
  ) {
    return regularTransferRepositoryHandle
      .repositorySnapshot(repositoryRegistry.scope())
      .changeMetrics();
  }
}
