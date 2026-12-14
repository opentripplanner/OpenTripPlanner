package org.opentripplanner.transit.transfer.regular.internal;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.opentripplanner.core.model.transaction.RepositoryLifecycle;
import org.opentripplanner.raptor.data.transfers.regular.RaptorTransferStore;
import org.opentripplanner.transit.transfer.regular.RegularTransferRepository;
import org.opentripplanner.transit.transfer.regular.RegularTransferRepositorySnapshot;
import org.opentripplanner.transit.transfer.regular.api.parameters.TransferParameters;
import org.opentripplanner.transit.transfer.regular.api.preferences.AbstractUserPreferences;
import org.opentripplanner.transit.transfer.regular.api.report.UserPreferenceSource;
import org.opentripplanner.transit.transfer.regular.spi.TransferPathProvider;
import org.opentripplanner.transit.transfer.regular.spi.TransferRequestMapper;

/**
 * Copy-on-write / freeze lifecycle for the regular-transfer repository. Each transaction that
 * writes transfers gets a new repository continuing from the last published snapshot, see
 * {@link #copyOnWrite}, and {@link #freeze} publishes its paths in a new immutable snapshot. Every
 * snapshot is created by {@link #freeze}, including the initial one, from the repository created
 * by the build repository.
 * <p>
 * Neither direction copies the paths generated at graph build, only the transfers replaced at
 * runtime, see {@link OverlaidTemplatePaths}. The cache of the Raptor transfers derived from the
 * paths is carried forward from the snapshot a repository continues from: a cached value is only
 * updated for the stops whose transfers changed, see
 * {@link RegularTransferServiceCache#carryForward}. If the repository re-costed the Raptor
 * transfers of the profiles and the warmup entries, they are put in the cache instead, and the
 * other values derived from changed paths are dropped, see
 * {@link RegularTransferServiceCache#carryForward(java.util.function.Function, Map)}.
 * <p>
 * <b>Rollback.</b> A repository that is not published is discarded with its changes, whether its
 * transaction failed before or after it was frozen. The next transaction gets a new repository
 * continuing from the last published snapshot.
 * <p>
 * This class is only accessed on the writer thread, except the statistics of the cache. They are
 * shared by all snapshots, and are thread-safe.
 *
 * @param <P> the street path type
 * @param <R> the request type
 */
public class RegularTransferRepositoryLifecycle<
  P,
  R
> implements
  RepositoryLifecycle<RegularTransferRepositorySnapshot<P, R>, RegularTransferRepository<P>> {

  private final RaptorTransfersFactory<P, R> raptorTransfersFactory;
  private final TransferRequestMapper<R> mapper;
  private final ProfileMatcher matcher;
  private final RegularTransferCacheReporter reporter;
  private final int cacheMaxSize;
  private final Set<AbstractUserPreferences<?>> retainedKeys;
  private final RegularTransferCacheCounters cacheCounters = new RegularTransferCacheCounters();
  private final RegularTransferChangeCounters changeCounters = new RegularTransferChangeCounters();

  /**
   * The statistics of the cache are not collected, and the cache has the default size, see
   * {@link #RegularTransferRepositoryLifecycle(TransferPathProvider, TransferRequestMapper,
   * TransferParameters, int, int, boolean)}.
   */
  public RegularTransferRepositoryLifecycle(
    TransferPathProvider<P, R> pathProvider,
    TransferRequestMapper<R> mapper,
    TransferParameters<R> profiles,
    int numberOfStops
  ) {
    this(
      pathProvider,
      mapper,
      profiles,
      numberOfStops,
      RegularTransferServiceCache.DEFAULT_MAX_SIZE,
      false
    );
  }

  /**
   * @param profiles               the configuration of the profiles, which must be the profiles
   *                               the paths are stored under. The Raptor transfers are derived with
   *                               the request of the profile closest to the request
   * @param cacheMaxSize           the max number of Raptor transfers cached for other preferences
   *                               than the ones of the profiles and the warmup entries, which are
   *                               always cached
   * @param collectCacheStatistics whether to count the requests that use each key of the cache,
   *                               for the report of the cache, see
   *                               {@link RegularTransferRepositorySnapshot#cacheReport}
   */
  public RegularTransferRepositoryLifecycle(
    TransferPathProvider<P, R> pathProvider,
    TransferRequestMapper<R> mapper,
    TransferParameters<R> profiles,
    int numberOfStops,
    int cacheMaxSize,
    boolean collectCacheStatistics
  ) {
    this(
      pathProvider,
      mapper,
      requestsByProfile(profiles, mapper),
      List.copyOf(ProfileUserPreferences.resolveAll(profiles, mapper).keySet()),
      warmupEntries(profiles, mapper),
      numberOfStops,
      cacheMaxSize,
      collectCacheStatistics
    );
  }

  RegularTransferRepositoryLifecycle(
    TransferPathProvider<P, R> pathProvider,
    TransferRequestMapper<R> mapper,
    Map<AbstractUserPreferences<?>, R> profileRequests,
    int numberOfStops
  ) {
    this(
      pathProvider,
      mapper,
      profileRequests,
      List.copyOf(profileRequests.keySet()),
      List.of(),
      numberOfStops,
      RegularTransferServiceCache.DEFAULT_MAX_SIZE,
      false
    );
  }

  private RegularTransferRepositoryLifecycle(
    TransferPathProvider<P, R> pathProvider,
    TransferRequestMapper<R> mapper,
    Map<AbstractUserPreferences<?>, R> profileRequests,
    List<AbstractUserPreferences<?>> declaredProfiles,
    List<WarmupEntry> warmup,
    int numberOfStops,
    int cacheMaxSize,
    boolean collectCacheStatistics
  ) {
    this.matcher = new ProfileMatcher(declaredProfiles);
    this.cacheMaxSize = cacheMaxSize;
    this.retainedKeys = warmup
      .stream()
      .map(WarmupEntry::userPreferences)
      .collect(Collectors.toUnmodifiableSet());
    this.reporter = new RegularTransferCacheReporter(
      warmup,
      collectCacheStatistics
        ? RegularTransferCacheStatistics.of(cacheMaxSize)
        : RegularTransferCacheStatistics.NONE
    );
    this.mapper = Objects.requireNonNull(mapper);
    this.raptorTransfersFactory = new RaptorTransfersFactory<>(
      numberOfStops,
      Objects.requireNonNull(pathProvider),
      mapper,
      profileRequests
    );
  }

  private static <R> Map<AbstractUserPreferences<?>, R> requestsByProfile(
    TransferParameters<R> parameters,
    TransferRequestMapper<R> mapper
  ) {
    var result = new LinkedHashMap<AbstractUserPreferences<?>, R>();
    ProfileUserPreferences.resolveAll(parameters, mapper).forEach((preferences, profile) ->
      result.put(preferences, profile.routingRequest())
    );
    return result;
  }

  /**
   * The user preferences to create the Raptor transfers for at start: the preferences of every
   * profile, and then the ones of the warmup entries.
   */
  private static <R> List<WarmupEntry> warmupEntries(
    TransferParameters<R> parameters,
    TransferRequestMapper<R> mapper
  ) {
    var result = new ArrayList<WarmupEntry>();
    ProfileUserPreferences.resolveAll(parameters, mapper).forEach((preferences, profile) ->
      result.add(new WarmupEntry(profile.id(), UserPreferenceSource.PROFILE, preferences))
    );
    for (var warmup : parameters.warmup()) {
      result.add(
        new WarmupEntry(warmup.id(), UserPreferenceSource.WARMUP, warmup.userPreferences())
      );
    }
    return List.copyOf(result);
  }

  @Override
  public RegularTransferRepository<P> copyOnWrite(
    RegularTransferRepositorySnapshot<P, R> snapshot
  ) {
    // the cast is safe: all snapshots are created by freeze() below
    return DefaultRegularTransferRepository.continueFrom(
      (DefaultRegularTransferRepositorySnapshot<P, R>) Objects.requireNonNull(snapshot)
    );
  }

  @Override
  public RegularTransferRepositorySnapshot<P, R> freeze(RegularTransferRepository<P> repository) {
    // the cast is safe: all repositories are created by the build repository or copyOnWrite()
    var frozen = ((DefaultRegularTransferRepository<P>) repository).freeze();
    var cache = cacheOf(frozen);
    cacheCounters.setLatest(cache);
    return new DefaultRegularTransferRepositorySnapshot<>(
      new OpenTemplatePaths<>(frozen.paths(), frozen.closedFacilityIds()),
      cache,
      raptorTransfersFactory,
      mapper,
      matcher,
      reporter,
      changeCounters
    );
  }

  /**
   * The cache of the snapshot of {@code frozen}. The paths generated at graph build get an empty
   * cache. Otherwise the cache of the base is carried forward:
   * <ul>
   *   <li>If the repository re-costed the Raptor transfers of the retained keys, because the closed
   *   facilities changed, they get the re-costed values, and the other values derived from changed
   *   paths are dropped. No request has to patch a value because of the change.</li>
   *   <li>Otherwise the values derived from changed paths are marked stale, and the first request
   *   for one patches it. This is the case if no transfer changed, or the transfers were replaced
   *   or reset from stops.</li>
   * </ul>
   */
  private RegularTransferServiceCache<RaptorTransferStore> cacheOf(
    DefaultRegularTransferRepository.Frozen<P> frozen
  ) {
    if (frozen.base() == null) {
      return new RegularTransferServiceCache<>(cacheMaxSize, retainedKeys, cacheCounters);
    }
    var baseCache = frozen.base().cache();
    Function<AbstractUserPreferences<?>, Set<Integer>> changedFromStops = userPreferences ->
      changedFromStops(frozen, userPreferences);
    if (frozen.stores() != null) {
      return baseCache.carryForward(changedFromStops, frozen.stores());
    }
    return baseCache.carryForward(changedFromStops);
  }

  /**
   * The stops whose transfers changed under the profile the Raptor transfers for
   * {@code userPreferences} are derived from.
   */
  private Set<Integer> changedFromStops(
    DefaultRegularTransferRepository.Frozen<?> frozen,
    AbstractUserPreferences<?> userPreferences
  ) {
    var profile = matcher.closestProfile(userPreferences);
    if (profile == null) {
      return Set.of();
    }
    return frozen.changedFromStops().getOrDefault(profile, Set.of());
  }
}
