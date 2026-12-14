package org.opentripplanner.transit.transfer.regular.internal;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.opentripplanner.raptor.data.transfers.regular.RaptorTransferStore;
import org.opentripplanner.transit.transfer.regular.RegularTransferChange;
import org.opentripplanner.transit.transfer.regular.RegularTransferRepository;
import org.opentripplanner.transit.transfer.regular.api.preferences.AbstractUserPreferences;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Default {@link RegularTransferRepository}: the mutable paths of one transaction, only accessed
 * on the writer thread. A repository continues from a snapshot, the base, with a copy of its
 * paths; the first repository continues from the paths generated at graph build instead. Copying
 * the paths copies only the transfers replaced at runtime, see {@link OverlaidTemplatePaths}.
 * <p>
 * Besides the current paths, the repository tracks the stops whose transfers changed since the
 * base, by profile. The Raptor transfers derived from the paths of the base only need to be
 * updated for these stops. A change of the closed facilities also re-costs the Raptor transfers of
 * the profiles and the warmup entries, see {@link #apply}; they are published with the paths.
 * <p>
 * A repository is frozen once, and its paths are published in a snapshot without a copy. Hence,
 * a frozen repository cannot be written to again. A repository that is never frozen, because its
 * transaction failed, is discarded with its changes.
 *
 * @param <P> the street path type
 */
class DefaultRegularTransferRepository<P> implements RegularTransferRepository<P> {

  private static final Logger LOG = LoggerFactory.getLogger(DefaultRegularTransferRepository.class);

  private final OverlaidTemplatePaths<P> paths;

  @Nullable
  private final DefaultRegularTransferRepositorySnapshot<P, ?> base;

  private final RegularTransferChangeCounters changeCounters;
  private final Map<AbstractUserPreferences<?>, Set<Integer>> changedFromStops = new HashMap<>();
  private Set<String> closedFacilityIds;

  /**
   * The Raptor transfers of the retained keys of the cache for the current paths, {@code null} if
   * they are not re-costed in this transaction.
   */
  @Nullable
  private Map<AbstractUserPreferences<?>, RaptorTransferStore> stores;

  private boolean frozen = false;

  /**
   * Create the first repository, with the paths generated at graph build and no base. It is frozen
   * into the first snapshot before any change, so it has counters of its own that are never read.
   */
  DefaultRegularTransferRepository(TemplatePathsByUserProfile<P> graphBuildPaths) {
    this(
      new OverlaidTemplatePaths<>(graphBuildPaths),
      null,
      Set.of(),
      new RegularTransferChangeCounters()
    );
  }

  private DefaultRegularTransferRepository(
    OverlaidTemplatePaths<P> paths,
    @Nullable DefaultRegularTransferRepositorySnapshot<P, ?> base,
    Set<String> closedFacilityIds,
    RegularTransferChangeCounters changeCounters
  ) {
    this.paths = paths;
    this.base = base;
    this.closedFacilityIds = closedFacilityIds;
    this.changeCounters = changeCounters;
  }

  /**
   * Create a repository continuing from {@code base}, with a copy of its paths. It counts its
   * changes into the counters of {@code base}.
   */
  static <P> DefaultRegularTransferRepository<P> continueFrom(
    DefaultRegularTransferRepositorySnapshot<P, ?> base
  ) {
    return new DefaultRegularTransferRepository<>(
      base.openPaths().paths().copy(),
      base,
      base.openPaths().closedFacilityIds(),
      base.changeMetrics()
    );
  }

  @Override
  public void replaceTransfersFrom(
    AbstractUserPreferences<?> profile,
    int fromStop,
    Map<Integer, P> pathsByToStop
  ) {
    assertNotFrozen();
    paths.replace(profile, fromStop, pathsByToStop);
    markChanged(profile, fromStop);
    stores = null;
  }

  @Override
  public void resetTransfersFrom(AbstractUserPreferences<?> profile, int fromStop) {
    assertNotFrozen();
    if (paths.reset(profile, fromStop)) {
      markChanged(profile, fromStop);
      stores = null;
    }
  }

  @Override
  public void apply(RegularTransferChange change, Set<String> closedFacilityIds) {
    assertNotFrozen();
    // the cast is safe: all changes are prepared by DefaultRegularTransferRepositorySnapshot
    DefaultRegularTransferChange<?> prepared = (DefaultRegularTransferChange<?>) change;
    var newClosed = Set.copyOf(closedFacilityIds);
    if (!isCurrent(prepared, newClosed)) {
      LOG.debug(
        "The transfers or the closed facilities changed since the change was prepared, the " +
          "change is prepared again on the writer thread."
      );
      changeCounters.preparedAgain();
      prepared = DefaultRegularTransferChange.prepare(
        base,
        paths,
        this.closedFacilityIds,
        newClosed,
        changedFromStops
      );
    }
    install(prepared);
  }

  /**
   * Take over the closed facilities of a change prepared against the current state, mark the stops
   * it changes, and keep its re-costed Raptor transfers, if any.
   */
  private void install(DefaultRegularTransferChange<?> change) {
    this.closedFacilityIds = change.closedFacilityIds();
    change
      .changedFromStops()
      .forEach((profile, stops) -> stops.forEach(stop -> markChanged(profile, stop)));
    if (change.stores() != null) {
      stores = change.stores();
    }
  }

  /**
   * Whether this repository continues from the base of the change, is still unchanged, and the
   * change is prepared for {@code closedFacilityIds}.
   */
  private boolean isCurrent(DefaultRegularTransferChange<?> change, Set<String> closedFacilityIds) {
    return (
      base != null &&
      change.base() == base &&
      changedFromStops.isEmpty() &&
      stores == null &&
      this.closedFacilityIds.equals(base.openPaths().closedFacilityIds()) &&
      change.closedFacilityIds().equals(closedFacilityIds)
    );
  }

  /**
   * Return the paths, to be published in an immutable snapshot, the base, the stops whose
   * transfers changed since the base, and the re-costed Raptor transfers. The paths are not
   * copied, so the repository cannot be written to or frozen afterward. Only the lifecycle should have access to this, hence the
   * package local access.
   *
   * @throws IllegalStateException if the repository is already frozen
   */
  Frozen<P> freeze() {
    assertNotFrozen();
    frozen = true;
    return new Frozen<>(paths, base, Map.copyOf(changedFromStops), closedFacilityIds, stores);
  }

  private void markChanged(AbstractUserPreferences<?> profile, int fromStop) {
    changedFromStops.computeIfAbsent(profile, p -> new HashSet<>()).add(fromStop);
  }

  private void assertNotFrozen() {
    if (frozen) {
      throw new IllegalStateException(
        "The repository is frozen, write to the repository of a new transaction instead."
      );
    }
  }

  /**
   * The paths of a snapshot, the snapshot they continue from - {@code null} for the paths
   * generated at graph build - and the stops whose transfers changed since then, by profile. The
   * sets of stops must not be modified. The closed facility ids are the ones that are closed in the
   * snapshot. The stores are the Raptor transfers of the retained keys of the cache for the paths,
   * {@code null} if they were not re-costed.
   */
  record Frozen<P>(
    OverlaidTemplatePaths<P> paths,
    @Nullable DefaultRegularTransferRepositorySnapshot<P, ?> base,
    Map<AbstractUserPreferences<?>, Set<Integer>> changedFromStops,
    Set<String> closedFacilityIds,
    @Nullable Map<AbstractUserPreferences<?>, RaptorTransferStore> stores
  ) {}
}
