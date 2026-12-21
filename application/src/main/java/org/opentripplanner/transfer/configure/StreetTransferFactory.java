package org.opentripplanner.transfer.configure;

import java.util.function.Predicate;
import org.jspecify.annotations.Nullable;
import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.core.model.transaction.RepositoryHandle;
import org.opentripplanner.core.model.transaction.RepositoryRegistry;
import org.opentripplanner.ext.flex.FlexIndex;
import org.opentripplanner.framework.application.OTPFeature;
import org.opentripplanner.place.api.NearbyStop;
import org.opentripplanner.routing.api.request.RouteRequest;
import org.opentripplanner.street.api.path.SerializableStreetPath;
import org.opentripplanner.street.graph.Graph;
import org.opentripplanner.transfer.dataimport.StopsVisitedByPatterns;
import org.opentripplanner.transfer.streetadapter.ClosableFacilities;
import org.opentripplanner.transfer.streetadapter.RaptorStopIndexAdaptor;
import org.opentripplanner.transfer.streetadapter.RegularTransferPreferencesMapper;
import org.opentripplanner.transfer.streetadapter.StreetTransferPathProvider;
import org.opentripplanner.transit.model.site.RegularStop;
import org.opentripplanner.transit.service.SiteRepository;
import org.opentripplanner.transit.service.TransitRepository;
import org.opentripplanner.transit.transfer.regular.RegularTransferBuildRepository;
import org.opentripplanner.transit.transfer.regular.RegularTransferGenerator;
import org.opentripplanner.transit.transfer.regular.RegularTransferRepository;
import org.opentripplanner.transit.transfer.regular.RegularTransferRepositorySnapshot;
import org.opentripplanner.transit.transfer.regular.api.parameters.TransferParameters;
import org.opentripplanner.transit.transfer.regular.api.parameters.TransferProfile;
import org.opentripplanner.transit.transfer.regular.api.parameters.TransferProfileType;
import org.opentripplanner.transit.transfer.regular.configure.RegularTransferFactory;
import org.opentripplanner.transit.transfer.regular.spi.AllowedModesLookup;

/**
 * Connects the regular-transfer module to the street graph: creates the module's generator and
 * repository with a street-search-backed {@link StreetTransferPathProvider} and the
 * {@link RegularTransferPreferencesMapper}, with {@code P = SerializableStreetPath} and
 * {@code R = RouteRequest}. This is the only place those are wired together, so the graph build
 * and the routing use the same mapping.
 */
public final class StreetTransferFactory {

  private StreetTransferFactory() {}

  /**
   * The profile used if no profile is configured: a walk profile with id {@code walk}, its
   * preferences are the ones of the default request.
   */
  public static TransferProfile<RouteRequest> defaultWalkProfile() {
    return new TransferProfile<>(
      "walk",
      TransferProfileType.WALK,
      null,
      RouteRequest.defaultValue()
    );
  }

  /**
   * Create the graph-build generator, writing the transfers of all stops into
   * {@code buildRepository}.
   *
   * @param stopPatterns the trip patterns visiting the stops. With the feature
   *                     {@code ConsiderPatternsForDirectTransfers} only the stops visited by a
   *                     pattern have transfers from them, and only the closest stop of each pattern
   *                     is a transfer to; see {@link #isTransferSource}. With
   *                     {@link TransferParameters#pathAlternatives()}, also the stops that are the
   *                     closest when elevators are out of service.
   * @param allowedModes the modes the stops are allowed for, to select the max duration of the
   *                     transfers, see {@code MaxDurationsPreference}
   * @param flexIndex    the flex trips to consider when the transfer stops are found, or
   *                     {@code null} to ignore flex trips
   */
  public static RegularTransferGenerator createGenerator(
    Graph graph,
    TransitRepository transitRepository,
    TransferParameters<RouteRequest> parameters,
    RegularTransferBuildRepository<SerializableStreetPath> buildRepository,
    StopsVisitedByPatterns stopPatterns,
    AllowedModesLookup allowedModes,
    @Nullable FlexIndex flexIndex
  ) {
    return RegularTransferFactory.createTransferGenerator(
      new RaptorStopIndexAdaptor(transitRepository.getSiteRepository()),
      parameters,
      new StreetTransferPathProvider(
        graph,
        StreetTransferPathProvider.createNearbyStopFinder(
          graph,
          transitRepository,
          stopPatterns,
          flexIndex,
          mayBeClosed(parameters)
        ),
        stopId -> isTransferSource(transitRepository.getSiteRepository(), stopPatterns, stopId),
        stopId -> transfersAllowed(transitRepository.getSiteRepository(), stopId),
        allowedModes
      ),
      new RegularTransferPreferencesMapper(),
      buildRepository
    );
  }

  /**
   * Convert the build repository into the runtime repository, register it on the transaction
   * framework, and seal the build repository. The snapshots derive the Raptor transfers from their
   * paths with the path provider created here, which does not search - only re-costs paths.
   * <p>
   * Registration is not thread-safe, so the handle must be created at startup, before the updaters
   * start. The transit repository must be indexed.
   *
   * @param cacheMaxSize           the max number of Raptor transfers cached for other user
   *                               preferences than the ones of the profiles and the warmup entries
   * @param collectCacheStatistics whether to count the requests that use each key of the cache of
   *                               the Raptor transfers, for the report of the cache
   */
  public static RepositoryHandle<
    RegularTransferRepositorySnapshot<SerializableStreetPath, RouteRequest>,
    RegularTransferRepository<SerializableStreetPath>
  > registerRepository(
    RepositoryRegistry repositoryRegistry,
    RegularTransferBuildRepository<SerializableStreetPath> buildRepository,
    TransferParameters<RouteRequest> parameters,
    Graph graph,
    TransitRepository transitRepository,
    int cacheMaxSize,
    boolean collectCacheStatistics
  ) {
    return RegularTransferFactory.registerRepository(
      repositoryRegistry,
      buildRepository,
      parameters,
      createPathProvider(graph, transitRepository),
      new RegularTransferPreferencesMapper(),
      transitRepository.getSiteRepository().stopIndexSize(),
      cacheMaxSize,
      collectCacheStatistics
    );
  }

  /** The routing path provider only re-costs paths, it does not search for transfers. */
  private static StreetTransferPathProvider createPathProvider(
    Graph graph,
    TransitRepository transitRepository
  ) {
    return new StreetTransferPathProvider(
      graph,
      StreetTransferPathProvider.createNearbyStopFinder(graph, transitRepository)
    );
  }

  /**
   * Whether a path can be closed later, if alternative paths are generated, or {@code null} to
   * keep only the closest stop of each pattern.
   */
  static @Nullable Predicate<NearbyStop> mayBeClosed(TransferParameters<?> parameters) {
    return parameters.pathAlternatives()
      ? stop -> ClosableFacilities.mayBeClosed(stop.toSerializablePath())
      : null;
  }

  /**
   * A stop has transfers from it if its station allows transfers. If the feature
   * {@link OTPFeature#ConsiderPatternsForDirectTransfers} is off, that is all: every stop is a
   * source, as the transfers were created before the regular transfers had profiles. If it is on,
   * the stop must also be visited by a scheduled pattern, or, with the feature
   * {@link OTPFeature#IncludeStopsUsedRealTimeInTransfers}, be likely to be used by real-time
   * trips.
   */
  static boolean isTransferSource(
    SiteRepository siteRepository,
    StopsVisitedByPatterns stopPatterns,
    FeedScopedId stopId
  ) {
    if (!transfersAllowed(siteRepository, stopId)) {
      return false;
    }
    if (!OTPFeature.ConsiderPatternsForDirectTransfers.isOn()) {
      return true;
    }
    return stopPatterns.contains(stopId) || isUsedRealtime(siteRepository, stopId);
  }

  private static boolean isUsedRealtime(SiteRepository siteRepository, FeedScopedId stopId) {
    return (
      OTPFeature.IncludeStopsUsedRealTimeInTransfers.isOn() &&
      siteRepository.getRegularStop(stopId) instanceof RegularStop stop &&
      stop.isSometimesUsedRealtime()
    );
  }

  /** A stop of a station that does not allow transfers has no transfers from or to it. */
  private static boolean transfersAllowed(SiteRepository siteRepository, FeedScopedId stopId) {
    var stop = siteRepository.getStopLocation(stopId);
    return stop != null && !stop.transfersNotAllowed();
  }
}
