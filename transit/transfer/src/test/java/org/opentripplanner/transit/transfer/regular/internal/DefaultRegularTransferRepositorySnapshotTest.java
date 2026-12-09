package org.opentripplanner.transit.transfer.regular.internal;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.opentripplanner.core.model.basic.Reluctance;
import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.raptor.data.stop.RaptorStopIndex;
import org.opentripplanner.raptor.data.transfers.regular.RaptorRegularTransferService;
import org.opentripplanner.raptor.spi.RaptorTransfer;
import org.opentripplanner.transit.transfer.regular.AlternativePath;
import org.opentripplanner.transit.transfer.regular.FakeRequestMapper;
import org.opentripplanner.transit.transfer.regular.FakeTransferPathProvider;
import org.opentripplanner.transit.transfer.regular.FakeTransferPathProvider.FakePath;
import org.opentripplanner.transit.transfer.regular.RegularTransferRepositorySnapshot;
import org.opentripplanner.transit.transfer.regular.api.maxduration.MaxDurationsPreference;
import org.opentripplanner.transit.transfer.regular.api.parameters.TransferParameters;
import org.opentripplanner.transit.transfer.regular.api.parameters.TransferProfile;
import org.opentripplanner.transit.transfer.regular.api.parameters.TransferProfileType;
import org.opentripplanner.transit.transfer.regular.api.parameters.WarmupParameters;
import org.opentripplanner.transit.transfer.regular.api.preferences.AbstractUserPreferences;
import org.opentripplanner.transit.transfer.regular.api.preferences.WalkPreferences;
import org.opentripplanner.transit.transfer.regular.api.report.UserPreferenceSource;
import org.opentripplanner.transit.transfer.regular.spi.PathCriteria;
import org.opentripplanner.transit.transfer.regular.spi.TransferPath;
import org.opentripplanner.transit.transfer.regular.spi.TransferPathProvider;
import org.opentripplanner.transit.transfer.regular.spi.TransferRequestMapper;
import org.opentripplanner.transit.transfer.regular.spi.TransferSearch;

/**
 * The Raptor transfers of a snapshot: derived from its paths under the request-time preferences,
 * cached, and carried forward to the next snapshot - patched for the stops whose transfers
 * changed.
 */
class DefaultRegularTransferRepositorySnapshotTest {

  /** Enough stops for a change of a few stops to be patched, see {@link RaptorTransfersFactory}. */
  private static final int N_STOPS = 100;

  private static final int A = 0;
  private static final int B = 1;
  private static final int C = 2;
  private static final int D = 3;

  private static final WalkPreferences PROFILE = withReluctance(1.0);
  private static final WalkPreferences REQUEST = withReluctance(2.0);

  private final CountingPathProvider provider = new CountingPathProvider();
  private DefaultRegularTransferRepository<FakePath> repository;
  private RegularTransferRepositorySnapshot<FakePath, WalkPreferences> latest;
  private RegularTransferRepositoryLifecycle<FakePath, WalkPreferences> lifecycle;
  private RegularTransferRepositorySnapshot<FakePath, WalkPreferences> initial;

  /** Graph build: A -> B, A -> C, B -> C */
  @BeforeEach
  void setUp() {
    var buildRepository = new DefaultRegularTransferBuildRepository<FakePath>();
    buildRepository.setPaths(PROFILE, A, Map.of(B, path(A, B, 100), C, path(A, C, 200)));
    buildRepository.setPaths(PROFILE, B, Map.of(C, path(B, C, 300)));
    repository =
      (DefaultRegularTransferRepository<FakePath>) buildRepository.createRuntimeRepository();
    lifecycle = new RegularTransferRepositoryLifecycle<>(
      provider,
      FakeRequestMapper.INSTANCE,
      new TransferParameters<>(
        List.of(new TransferProfile<>("walk", TransferProfileType.WALK, PROFILE, PROFILE))
      ),
      stopIndex().size()
    );
    initial = freeze();
  }

  @Test
  void raptorTransfersAreRecostedUnderTheRequestPreferences() {
    var transfers = initial.forRequest(REQUEST).raptorTransfers();

    // Cost was re-costed under the request's own reluctance (2.0), not the build-time one.
    assertThat(from(transfers, A)).containsExactly(tx(B, 200), tx(C, 400));
    assertThat(from(transfers, B)).containsExactly(tx(C, 600));
    assertThat(to(transfers, C)).containsExactly(tx(A, 400), tx(B, 600));
  }

  @Test
  void closingAFacilityPatchesTheTransfersThatDependOnItWithTheirAlternatives() {
    var buildRepository = new DefaultRegularTransferBuildRepository<FakePath>();
    buildRepository.setPaths(PROFILE, A, Map.of(B, path(A, B, 100), C, path(A, C, 200)));
    buildRepository.setPaths(PROFILE, B, Map.of(C, path(B, C, 300)));
    buildRepository.setAlternativePaths(
      PROFILE,
      A,
      Map.of(
        B,
        List.of(
          new AlternativePath<>(path(A, B, 100), Set.of("e1")),
          new AlternativePath<>(path(A, B, 500), Set.of())
        )
      )
    );
    repository =
      (DefaultRegularTransferRepository<FakePath>) buildRepository.createRuntimeRepository();
    var open = freeze();
    assertThat(from(open.forRequest(REQUEST).raptorTransfers(), A)).containsExactly(
      tx(B, 200),
      tx(C, 400)
    );

    closeFacilities(Set.of("e1"));
    var closed = freeze();

    // Re-costed under the request reluctance, 2.0. The transfers depend on the closed facility, so
    // they are created again from scratch: 1 search
    var searches = provider.searches.get();
    assertThat(from(closed.forRequest(REQUEST).raptorTransfers(), A)).containsExactly(
      tx(B, 1000),
      tx(C, 400)
    );
    assertThat(provider.searches.get()).isEqualTo(searches + 1);
    // The snapshot before still has the facility open
    assertThat(from(open.forRequest(REQUEST).raptorTransfers(), A)).containsExactly(
      tx(B, 200),
      tx(C, 400)
    );

    assertSameAsCreatedFromScratch(closed, closed.forRequest(REQUEST).raptorTransfers());

    closeFacilities(Set.of());
    var reopened = freeze();
    assertThat(from(reopened.forRequest(REQUEST).raptorTransfers(), A)).containsExactly(
      tx(B, 200),
      tx(C, 400)
    );
    assertSameAsCreatedFromScratch(reopened, reopened.forRequest(REQUEST).raptorTransfers());
  }

  @Test
  void findPathAndFindPathsFromReturnTheAlternativeWhileAFacilityIsClosed() {
    var best = path(A, B, 100);
    var detour = path(A, B, 500);
    var buildRepository = new DefaultRegularTransferBuildRepository<FakePath>();
    buildRepository.setPaths(PROFILE, A, Map.of(B, best, C, path(A, C, 200)));
    buildRepository.setAlternativePaths(
      PROFILE,
      A,
      Map.of(
        B,
        List.of(new AlternativePath<>(best, Set.of("e1")), new AlternativePath<>(detour, Set.of()))
      )
    );
    repository =
      (DefaultRegularTransferRepository<FakePath>) buildRepository.createRuntimeRepository();
    freeze();

    closeFacilities(Set.of("e1"));
    var closed = freeze().forRequest(REQUEST);
    assertThat(closed.findPath(A, B)).isSameInstanceAs(detour);
    assertThat(closed.findPathsFrom(A)).containsExactly(detour, path(A, C, 200));

    closeFacilities(Set.of());
    var reopened = freeze().forRequest(REQUEST);
    assertThat(reopened.findPath(A, B)).isSameInstanceAs(best);
    assertThat(reopened.findPathsFrom(A)).containsExactly(best, path(A, C, 200));
  }

  @Test
  void thereIsNoPathWhileEveryPathOfTheTransferDependsOnAClosedFacility() {
    var buildRepository = new DefaultRegularTransferBuildRepository<FakePath>();
    buildRepository.setPaths(PROFILE, A, Map.of(B, path(A, B, 100), C, path(A, C, 200)));
    buildRepository.setAlternativePaths(
      PROFILE,
      A,
      Map.of(B, List.of(new AlternativePath<>(path(A, B, 100), Set.of("e1"))))
    );
    repository =
      (DefaultRegularTransferRepository<FakePath>) buildRepository.createRuntimeRepository();
    freeze();

    closeFacilities(Set.of("e1"));
    var closed = freeze();
    var service = closed.forRequest(REQUEST);

    assertThat(service.findPath(A, B)).isNull();
    assertThat(service.findPathsFrom(A)).containsExactly(path(A, C, 200));
    assertThat(from(service.raptorTransfers(), A)).containsExactly(tx(C, 400));
    assertSameAsCreatedFromScratch(closed, service.raptorTransfers());
  }

  @Test
  void theSearchIsCreatedOncePerCreateAndPerPatch() {
    initial.forRequest(REQUEST).raptorTransfers();

    assertThat(provider.searches.get()).isEqualTo(1);
    assertThat(provider.recosted).isEqualTo(3);

    repository.replaceTransfersFrom(PROFILE, A, Map.of(C, path(A, C, 250), D, path(A, D, 50)));
    freeze().forRequest(REQUEST).raptorTransfers();

    assertThat(provider.searches.get()).isEqualTo(2);
    assertThat(provider.recosted).isEqualTo(5);
  }

  @Test
  void theRequestIsMappedOnceForAllTheTransfersOfTheRequest() {
    var mapper = new CountingRequestMapper();
    var buildRepository = new DefaultRegularTransferBuildRepository<FakePath>();
    buildRepository.setPaths(PROFILE, A, Map.of(B, path(A, B, 100)));
    var lifecycle = new RegularTransferRepositoryLifecycle<>(
      provider,
      mapper,
      new TransferParameters<>(
        List.of(new TransferProfile<>("walk", TransferProfileType.WALK, PROFILE, PROFILE))
      ),
      stopIndex().size()
    );
    var snapshot = lifecycle.freeze(buildRepository.createRuntimeRepository());

    var transfers = snapshot.forRequest(REQUEST);
    transfers.raptorTransfers();
    transfers.raptorTransfers();
    assertThat(transfers.findPath(A, B)).isEqualTo(path(A, B, 100));
    assertThat(transfers.findPath(A, C)).isNull();

    assertThat(mapper.toUserPreferencesCalls).isEqualTo(1);
  }

  /**
   * Two profiles with their own paths: {@code far} (reluctance 10) has the path A -> C, and
   * {@code near} (reluctance 1) has the path A -> B. The warmup entry has the reluctance 3, the
   * profile closest to it is {@code near}.
   */
  private RegularTransferRepositorySnapshot<FakePath, WalkPreferences> snapshotWithWarmup(
    boolean withWarmupEntry
  ) {
    return snapshotWithWarmup(withWarmupEntry, false);
  }

  private RegularTransferRepositorySnapshot<FakePath, WalkPreferences> snapshotWithWarmup(
    boolean withWarmupEntry,
    boolean collectCacheStatistics
  ) {
    var near = withReluctance(1.0);
    var far = withReluctance(10.0);
    var buildRepository = new DefaultRegularTransferBuildRepository<FakePath>();
    buildRepository.setPaths(near, A, Map.of(B, path(A, B, 100)));
    buildRepository.setPaths(far, A, Map.of(C, path(A, C, 200)));
    var warmup = withWarmupEntry
      ? List.of(new WarmupParameters("warm", withReluctance(3.0)))
      : List.<WarmupParameters>of();
    var lifecycle = new RegularTransferRepositoryLifecycle<>(
      provider,
      FakeRequestMapper.INSTANCE,
      new TransferParameters<>(
        List.of(
          new TransferProfile<>("near", TransferProfileType.WALK, near, near),
          new TransferProfile<>("far", TransferProfileType.WALK, far, far)
        ),
        Map.of(TransferProfileType.WALK, MaxDurationsPreference.DEFAULT),
        warmup,
        false
      ),
      stopIndex().size(),
      RegularTransferServiceCache.DEFAULT_MAX_SIZE,
      collectCacheStatistics
    );
    return lifecycle.freeze(buildRepository.createRuntimeRepository());
  }

  @Test
  void warmUpCreatesTheTransfersOfTheProfilesAndTheWarmupEntriesBeforeTheFirstRequest() {
    var snapshot = snapshotWithWarmup(true);
    assertThat(provider.searches.get()).isEqualTo(0);

    snapshot.warmUp();

    // The profiles 'near' and 'far', and the warmup entry
    assertThat(provider.searches.get()).isEqualTo(3);
    // The first request with the preferences of the entry does not create the transfers again
    var transfers = snapshot.forRequest(withReluctance(3.0)).raptorTransfers();
    assertThat(from(transfers, A)).containsExactly(tx(B, 300));
    assertThat(provider.searches.get()).isEqualTo(3);
  }

  @Test
  void warmUpCreatesTheTransfersOfTheProfilesEvenWithoutWarmupEntries() {
    var snapshot = snapshotWithWarmup(false);

    snapshot.warmUp();

    assertThat(provider.searches.get()).isEqualTo(2);
    // A request with the preferences of a profile does not create the transfers again
    var near = snapshot.forRequest(withReluctance(1.0)).raptorTransfers();
    var far = snapshot.forRequest(withReluctance(10.0)).raptorTransfers();
    assertThat(provider.searches.get()).isEqualTo(2);
    assertThat(from(near, A)).containsExactly(tx(B, 100));
    assertThat(from(far, A)).containsExactly(tx(C, 2000));
  }

  @Test
  void withoutWarmUpTheTransfersAreCreatedByTheFirstRequest() {
    var snapshot = snapshotWithWarmup(true);

    snapshot.forRequest(withReluctance(1.0)).raptorTransfers();

    assertThat(provider.searches.get()).isEqualTo(1);
  }

  @Test
  void aRequestWithExactlyThePreferencesOfAWarmupEntryUsesThePathsOfTheClosestProfile() {
    var snapshot = snapshotWithWarmup(true);

    var transfers = snapshot.forRequest(withReluctance(3.0));

    assertThat(transfers.findPath(A, B)).isEqualTo(path(A, B, 100));
    assertThat(transfers.findPath(A, C)).isNull();
  }

  @Test
  void aWarmupEntryDoesNotChangeWhichProfileIsClosest() {
    // The warmup entry (reluctance 3) is closer to 2.5 than the profile 'near' (reluctance 1), but
    // only profiles are matched, so the closest profile is used.
    for (boolean withWarmup : new boolean[] { true, false }) {
      var transfers = snapshotWithWarmup(withWarmup).forRequest(withReluctance(2.5));

      assertThat(transfers.findPath(A, B)).isEqualTo(path(A, B, 100));
      assertThat(transfers.findPath(A, C)).isNull();
    }
  }

  @Test
  void aProfileThatMatchesExactlyIsUsedEvenIfAWarmupEntryIsClose() {
    var snapshot = snapshotWithWarmup(true);

    var transfers = snapshot.forRequest(withReluctance(1.0));

    assertThat(transfers.findPath(A, B)).isEqualTo(path(A, B, 100));
  }

  @Test
  void raptorTransfersAreCachedByPreferences() {
    // Two equal, but separately created preferences - one is mapped for each request
    var first = initial.forRequest(withReluctance(2.0)).raptorTransfers();
    var second = initial.forRequest(withReluctance(2.0)).raptorTransfers();

    assertThat(second).isSameInstanceAs(first);
  }

  @Test
  void aSnapshotWithoutChangesKeepsTheCachedTransfers() {
    var transfers = initial.forRequest(REQUEST).raptorTransfers();

    var next = freeze();

    assertThat(next.forRequest(REQUEST).raptorTransfers()).isSameInstanceAs(transfers);
  }

  @Test
  void aSnapshotPatchesTheTransfersOfTheChangedStopsOnly() {
    var initialTransfers = initial.forRequest(REQUEST).raptorTransfers();
    provider.recosted = 0;

    repository.replaceTransfersFrom(PROFILE, A, Map.of(C, path(A, C, 250), D, path(A, D, 50)));
    var next = freeze();
    var transfers = next.forRequest(REQUEST).raptorTransfers();

    // Only the two new paths from A are re-costed
    assertThat(provider.recosted).isEqualTo(2);
    assertThat(from(transfers, A)).containsExactly(tx(C, 500), tx(D, 100));
    assertThat(from(transfers, B)).containsExactly(tx(C, 600));
    assertThat(to(transfers, B)).isEmpty();
    assertThat(to(transfers, C)).containsExactly(tx(B, 600), tx(A, 500));
    assertThat(to(transfers, D)).containsExactly(tx(A, 100));
    assertSameAsCreatedFromScratch(next, transfers);
    // The transfers of the previous snapshot are not changed
    assertThat(from(initialTransfers, A)).containsExactly(tx(B, 200), tx(C, 400));
  }

  @Test
  void transfersNotUsedForSeveralSnapshotsArePatchedForAllChanges() {
    initial.forRequest(REQUEST).raptorTransfers();

    repository.replaceTransfersFrom(PROFILE, A, Map.of());
    freeze();
    repository.replaceTransfersFrom(PROFILE, C, Map.of(A, path(C, A, 10)));
    freeze();
    repository.resetTransfersFrom(PROFILE, A);
    var last = freeze();
    provider.recosted = 0;
    var transfers = last.forRequest(REQUEST).raptorTransfers();

    // A is back to its two graph-build paths, plus the new path from C
    assertThat(provider.recosted).isEqualTo(3);
    assertThat(from(transfers, A)).containsExactly(tx(B, 200), tx(C, 400));
    assertThat(from(transfers, C)).containsExactly(tx(A, 20));
    assertSameAsCreatedFromScratch(last, transfers);
  }

  @Test
  void transfersFirstUsedAfterAChangeAreCreatedFromScratch() {
    repository.replaceTransfersFrom(PROFILE, A, Map.of());
    var next = freeze();

    var transfers = next.forRequest(REQUEST).raptorTransfers();

    assertThat(from(transfers, A)).isEmpty();
    assertThat(from(transfers, B)).containsExactly(tx(C, 600));
  }

  @Test
  void aRolledBackChangeDoesNotChangeTheCachedTransfers() {
    var transfers = initial.forRequest(REQUEST).raptorTransfers();

    repository.replaceTransfersFrom(PROFILE, A, Map.of());
    // Rollback: the repository is not frozen, the next write continues from the last snapshot
    repository = continueFrom(initial);
    var next = freeze();

    assertThat(next.forRequest(REQUEST).raptorTransfers()).isSameInstanceAs(transfers);
    assertThat(from(next.forRequest(REQUEST).raptorTransfers(), A)).containsExactly(
      tx(B, 200),
      tx(C, 400)
    );
  }

  @Test
  void aChangeWhoseCommitFailedAfterItWasFrozenIsRolledBack() {
    initial.forRequest(REQUEST).raptorTransfers();

    repository.replaceTransfersFrom(PROFILE, A, Map.of());
    // The commit fails after this freeze, so the frozen snapshot is never published
    lifecycle.freeze(repository);

    // The framework passes the last published snapshot to the next write
    repository = continueFrom(initial);
    repository.replaceTransfersFrom(PROFILE, B, Map.of(D, path(B, D, 10)));
    var next = freeze();
    provider.recosted = 0;
    var transfers = next.forRequest(REQUEST).raptorTransfers();

    assertThat(next.forRequest(REQUEST).findPath(A, B)).isEqualTo(path(A, B, 100));
    assertThat(from(transfers, A)).containsExactly(tx(B, 200), tx(C, 400));
    assertThat(from(transfers, B)).containsExactly(tx(D, 20));
    // Patched from the transfers of the published snapshot, for the change of B only
    assertThat(provider.recosted).isEqualTo(1);
    assertSameAsCreatedFromScratch(next, transfers);
  }

  @Test
  void findPathReadsTheReplacedPaths() {
    var newPath = path(A, D, 50);

    repository.replaceTransfersFrom(PROFILE, A, Map.of(D, newPath));
    var next = freeze();

    assertThat(next.forRequest(REQUEST).findPath(A, D)).isSameInstanceAs(newPath);
    assertThat(next.forRequest(REQUEST).findPath(A, B)).isNull();
    assertThat(initial.forRequest(REQUEST).findPath(A, B)).isEqualTo(path(A, B, 100));
  }

  @Test
  void findPathsFromReadsAllPathsFromTheStop() {
    var transfers = initial.forRequest(REQUEST);

    assertThat(transfers.findPathsFrom(A)).containsExactly(path(A, B, 100), path(A, C, 200));
    assertThat(transfers.findPathsFrom(C)).isEmpty();
  }

  @Test
  void findPathsFromCannotModifyTheStoredPaths() {
    var paths = initial.forRequest(REQUEST).findPathsFrom(A);

    assertThrows(UnsupportedOperationException.class, paths::clear);
    assertThat(initial.forRequest(REQUEST).findPath(A, B)).isEqualTo(path(A, B, 100));
  }

  @Test
  void findPathsFromReadsTheReplacedPaths() {
    var newPath = path(A, D, 50);

    repository.replaceTransfersFrom(PROFILE, A, Map.of(D, newPath));
    var next = freeze();

    assertThat(next.forRequest(REQUEST).findPathsFrom(A)).containsExactly(newPath);
    assertThat(initial.forRequest(REQUEST).findPathsFrom(A)).contains(path(A, B, 100));
  }

  @Test
  void findPathsFromIsEmptyWithoutStoredPaths() {
    var snapshot = lifecycle.freeze(
      new DefaultRegularTransferBuildRepository<FakePath>().createRuntimeRepository()
    );

    assertThat(snapshot.forRequest(REQUEST).findPathsFrom(A)).isEmpty();
  }

  @Test
  void aPreparedChangeReCostsTheTransfersOfTheProfileWhenItIsPrepared() {
    var open = withAlternativeFromAToB();
    open.forRequest(PROFILE).raptorTransfers();

    int searches = provider.searches.get();
    var change = open.changeTransfers().closeFacilities(Set.of("e1")).prepare();
    // Only the stop A is patched: 1 search, 2 paths
    assertThat(provider.searches.get()).isEqualTo(searches + 1);

    repository.apply(change, Set.of("e1"));
    var closed = freeze();

    searches = provider.searches.get();
    var transfers = closed.forRequest(PROFILE).raptorTransfers();
    assertThat(provider.searches.get()).isEqualTo(searches);
    assertThat(from(transfers, A)).containsExactly(tx(B, 500), tx(C, 200));
    assertSameAsCreatedFromScratch(closed, transfers, PROFILE);
    // The snapshot before still has the facility open
    assertThat(from(open.forRequest(PROFILE).raptorTransfers(), A)).containsExactly(
      tx(B, 100),
      tx(C, 200)
    );
  }

  @Test
  void otherTransfersThatDependOnTheChangeAreCreatedAgainFromScratch() {
    var open = withAlternativeFromAToB();
    open.forRequest(REQUEST).raptorTransfers();

    repository.apply(open.changeTransfers().closeFacilities(Set.of("e1")).prepare(), Set.of("e1"));
    var closed = freeze();

    int searches = provider.searches.get();
    int recosted = provider.recosted;
    var transfers = closed.forRequest(REQUEST).raptorTransfers();
    assertThat(provider.searches.get()).isEqualTo(searches + 1);
    // All 3 paths, not only the 2 from A
    assertThat(provider.recosted).isEqualTo(recosted + 3);
    assertSameAsCreatedFromScratch(closed, transfers);
  }

  @Test
  void otherTransfersThatDoNotDependOnTheChangeAreKept() {
    var open = withAlternativeFromAToB();
    open.forRequest(REQUEST).raptorTransfers();

    var unknown = Set.of("unknown");
    repository.apply(open.changeTransfers().closeFacilities(unknown).prepare(), unknown);
    var next = freeze();

    int searches = provider.searches.get();
    next.forRequest(REQUEST).raptorTransfers();
    assertThat(provider.searches.get()).isEqualTo(searches);
  }

  @Test
  void aChangeIsPreparedAgainIfTheRepositoryWasWrittenToSinceTheSnapshot() {
    var open = withAlternativeFromAToB();
    open.forRequest(PROFILE).raptorTransfers();
    var change = open.changeTransfers().closeFacilities(Set.of("e1")).prepare();

    closeFacilities(Set.of("unknown"));
    int searches = provider.searches.get();
    repository.apply(change, Set.of("e1"));
    // Prepared again on apply
    assertThat(provider.searches.get()).isEqualTo(searches + 1);
    var closed = freeze();

    var transfers = closed.forRequest(PROFILE).raptorTransfers();
    assertThat(from(transfers, A)).containsExactly(tx(B, 500), tx(C, 200));
    assertSameAsCreatedFromScratch(closed, transfers, PROFILE);
    // The change has the complete set of closed facilities
    assertThat(closedFacilityIds(closed)).containsExactly("e1");
  }

  @Test
  void aChangeIsPreparedAgainIfItIsAppliedAfterAnotherSnapshot() {
    var open = withAlternativeFromAToB();
    open.forRequest(PROFILE).raptorTransfers();
    var change = open.changeTransfers().closeFacilities(Set.of("e1")).prepare();
    freeze();

    int searches = provider.searches.get();
    repository.apply(change, Set.of("e1"));
    assertThat(provider.searches.get()).isEqualTo(searches + 1);
    var closed = freeze();

    assertSameAsCreatedFromScratch(closed, closed.forRequest(PROFILE).raptorTransfers(), PROFILE);
  }

  @Test
  void aChangeCanOnlyBePreparedOnce() {
    var builder = initial.changeTransfers();
    builder.prepare();

    assertThrows(IllegalStateException.class, builder::prepare);
  }

  @Test
  void aChangeIsPreparedAgainForOtherClosedFacilities() {
    var open = withAlternativeFromAToB();
    open.forRequest(PROFILE).raptorTransfers();
    var change = open.changeTransfers().closeFacilities(Set.of("e1")).prepare();

    int searches = provider.searches.get();
    repository.apply(change, Set.of("e1", "unknown"));
    assertThat(provider.searches.get()).isEqualTo(searches + 1);
    var closed = freeze();

    assertThat(closedFacilityIds(closed)).containsExactly("e1", "unknown");
    assertSameAsCreatedFromScratch(closed, closed.forRequest(PROFILE).raptorTransfers(), PROFILE);
  }

  @Test
  void aChangeWithoutClosedFacilitiesKeepsTheFacilitiesOfTheSnapshot() {
    withAlternativeFromAToB();
    closeFacilities(Set.of("e1"));
    var closed = freeze();

    repository.apply(closed.changeTransfers().prepare(), Set.of("e1"));
    var next = freeze();

    assertThat(closedFacilityIds(next)).containsExactly("e1");
  }

  @Test
  void aChangeThatClosesTheFacilitiesOfTheSnapshotReCostsNothing() {
    withAlternativeFromAToB();
    closeFacilities(Set.of("e1"));
    var closed = freeze();
    closed.forRequest(PROFILE).raptorTransfers();

    int searches = provider.searches.get();
    int recosted = provider.recosted;
    var change = closed.changeTransfers().closeFacilities(Set.of("e1")).prepare();
    repository.apply(change, Set.of("e1"));
    var next = freeze();
    next.forRequest(PROFILE).raptorTransfers();

    assertThat(provider.searches.get()).isEqualTo(searches);
    assertThat(provider.recosted).isEqualTo(recosted);
    assertThat(closedFacilityIds(next)).containsExactly("e1");
  }

  private static Set<String> closedFacilityIds(
    RegularTransferRepositorySnapshot<FakePath, WalkPreferences> snapshot
  ) {
    return ((DefaultRegularTransferRepositorySnapshot<FakePath, WalkPreferences>) snapshot)
      .openPaths()
      .closedFacilityIds();
  }

  /**
   * Graph build: A -> B (cost 100, depends on e1, alternative 500), A -> C (200), B -> C (300).
   * Returns the first snapshot.
   */
  private RegularTransferRepositorySnapshot<FakePath, WalkPreferences> withAlternativeFromAToB() {
    var buildRepository = new DefaultRegularTransferBuildRepository<FakePath>();
    buildRepository.setPaths(PROFILE, A, Map.of(B, path(A, B, 100), C, path(A, C, 200)));
    buildRepository.setPaths(PROFILE, B, Map.of(C, path(B, C, 300)));
    buildRepository.setAlternativePaths(
      PROFILE,
      A,
      Map.of(
        B,
        List.of(
          new AlternativePath<>(path(A, B, 100), Set.of("e1")),
          new AlternativePath<>(path(A, B, 500), Set.of())
        )
      )
    );
    repository =
      (DefaultRegularTransferRepository<FakePath>) buildRepository.createRuntimeRepository();
    return freeze();
  }

  /**
   * Publish the paths of the repository, and continue with the repository of the next
   * transaction, as the framework does.
   */
  private RegularTransferRepositorySnapshot<FakePath, WalkPreferences> freeze() {
    var snapshot = lifecycle.freeze(repository);
    repository = continueFrom(snapshot);
    latest = snapshot;
    return snapshot;
  }

  /** Apply a change prepared against the latest snapshot, the one the repository continues from. */
  private void closeFacilities(Set<String> closedFacilityIds) {
    repository.apply(
      latest.changeTransfers().closeFacilities(closedFacilityIds).prepare(),
      closedFacilityIds
    );
  }

  private DefaultRegularTransferRepository<FakePath> continueFrom(
    RegularTransferRepositorySnapshot<FakePath, WalkPreferences> snapshot
  ) {
    return (DefaultRegularTransferRepository<FakePath>) lifecycle.copyOnWrite(snapshot);
  }

  /** Compare patched transfers with transfers created from scratch from the same paths. */
  private void assertSameAsCreatedFromScratch(
    RegularTransferRepositorySnapshot<FakePath, WalkPreferences> snapshot,
    RaptorRegularTransferService transfers
  ) {
    assertSameAsCreatedFromScratch(snapshot, transfers, REQUEST);
  }

  private void assertSameAsCreatedFromScratch(
    RegularTransferRepositorySnapshot<FakePath, WalkPreferences> snapshot,
    RaptorRegularTransferService transfers,
    WalkPreferences userPreferences
  ) {
    var paths = (
      (DefaultRegularTransferRepositorySnapshot<FakePath, WalkPreferences>) snapshot
    ).openPaths();
    var expected = new RaptorTransfersFactory<>(
      N_STOPS,
      provider,
      FakeRequestMapper.INSTANCE,
      Map.<AbstractUserPreferences<?>, WalkPreferences>of(PROFILE, PROFILE)
    ).create(paths, userPreferences, PROFILE);
    for (int stop = 0; stop < N_STOPS; ++stop) {
      assertThat(from(transfers, stop)).containsExactlyElementsIn(from(expected, stop));
      assertThat(to(transfers, stop)).containsExactlyElementsIn(to(expected, stop));
    }
  }

  private static RaptorStopIndex stopIndex() {
    return TestStopIndex.of(
      IntStream.range(0, N_STOPS)
        .mapToObj(i -> FeedScopedId.of("F", "S" + i))
        .toList()
    );
  }

  private static FakePath path(int from, int to, int cost) {
    return new FakePath(FeedScopedId.of("F", "S" + from), FeedScopedId.of("F", "S" + to), cost, 60);
  }

  private static WalkPreferences withReluctance(double reluctance) {
    return WalkPreferences.of().withReluctance(Reluctance.of(reluctance)).build();
  }

  private static Tx tx(int stop, int c1) {
    return new Tx(stop, c1);
  }

  private static List<Tx> from(RaptorRegularTransferService transfers, int stop) {
    return collect(transfers.getTransfersFromStop(stop));
  }

  private static List<Tx> to(RaptorRegularTransferService transfers, int stop) {
    return collect(transfers.getTransfersToStop(stop));
  }

  private static List<Tx> collect(Iterator<? extends RaptorTransfer> it) {
    List<Tx> result = new ArrayList<>();
    while (it.hasNext()) {
      var transfer = it.next();
      result.add(new Tx(transfer.stop(), transfer.c1()));
    }
    return result;
  }

  private record Tx(int stop, int c1) {}

  /** Counts the mapping of requests to user preferences. */
  private static final class CountingRequestMapper
    implements TransferRequestMapper<WalkPreferences>
  {

    private int toUserPreferencesCalls = 0;

    @Override
    public WalkPreferences toRequest(
      AbstractUserPreferences<?> userPreferences,
      WalkPreferences base
    ) {
      return FakeRequestMapper.INSTANCE.toRequest(userPreferences, base);
    }

    @Override
    public AbstractUserPreferences<?> toUserPreferences(WalkPreferences request) {
      ++toUserPreferencesCalls;
      return FakeRequestMapper.INSTANCE.toUserPreferences(request);
    }

    @Override
    public AbstractUserPreferences<?> toUserPreferences(
      TransferProfileType type,
      WalkPreferences request
    ) {
      return FakeRequestMapper.INSTANCE.toUserPreferences(type, request);
    }
  }

  /** Counts the created searches and the re-costed paths. */
  private static final class CountingPathProvider
    implements TransferPathProvider<FakePath, WalkPreferences>
  {

    private final FakeTransferPathProvider delegate = new FakeTransferPathProvider();
    // The warm-up searches in parallel
    private final AtomicInteger searches = new AtomicInteger();
    private int recosted = 0;

    @Override
    public TransferSearch<FakePath> searchFor(WalkPreferences request) {
      searches.incrementAndGet();
      var search = delegate.searchFor(request);
      return new TransferSearch<>() {
        @Override
        public Collection<TransferPath<FakePath>> findNearbyStops(
          FeedScopedId fromStop,
          MaxDurationsPreference maxDurations
        ) {
          return search.findNearbyStops(fromStop, maxDurations);
        }

        @Override
        public Collection<TransferPath<FakePath>> findNearbyStops(
          FeedScopedId fromStop,
          MaxDurationsPreference maxDurations,
          Set<String> closedFacilityIds
        ) {
          return search.findNearbyStops(fromStop, maxDurations, closedFacilityIds);
        }

        @Override
        public Optional<PathCriteria> computePathCriteria(FakePath path) {
          ++recosted;
          return search.computePathCriteria(path);
        }

        @Override
        public boolean accepts(
          FeedScopedId fromStop,
          FeedScopedId toStop,
          PathCriteria criteria,
          MaxDurationsPreference maxDurations
        ) {
          return search.accepts(fromStop, toStop, criteria, maxDurations);
        }
      };
    }
  }

  @Test
  void theCacheReportHasTheKindAndTheNumberOfRequestsOfEachKey() {
    var snapshot = snapshotWithWarmup(true, true);
    snapshot.warmUp();

    snapshot.forRequest(withReluctance(1.0)).raptorTransfers();
    snapshot.forRequest(withReluctance(1.0)).raptorTransfers();
    snapshot.forRequest(withReluctance(3.0)).raptorTransfers();
    snapshot.forRequest(withReluctance(2.5)).raptorTransfers();

    var report = snapshot.cacheReport().entries();

    assertThat(report).hasSize(3);
    var near = report
      .stream()
      .filter(e -> "near".equals(e.id()))
      .findFirst()
      .orElseThrow();
    assertThat(near.source()).isEqualTo(UserPreferenceSource.PROFILE);
    assertThat(near.hits()).isEqualTo(2);
    assertThat(near.cached()).isTrue();
    var warm = report
      .stream()
      .filter(e -> "warm".equals(e.id()))
      .findFirst()
      .orElseThrow();
    assertThat(warm.source()).isEqualTo(UserPreferenceSource.WARMUP);
    assertThat(warm.closestProfileId()).isEqualTo("near");
    assertThat(warm.hits()).isEqualTo(1);
    var onDemand = report
      .stream()
      .filter(e -> e.source() == UserPreferenceSource.ON_DEMAND)
      .findFirst()
      .orElseThrow();
    assertThat(onDemand.id()).isNull();
    // The warmup entry (3.0) is closer to 2.5 than the profile 'near' (1.0), but only profiles are
    // matched
    assertThat(onDemand.closestProfileId()).isEqualTo("near");
    assertThat(onDemand.hits()).isEqualTo(1);
    // The most used key is first
    assertThat(report.getFirst().id()).isEqualTo("near");
  }

  @Test
  void theCacheReportIsEmptyIfTheStatisticsAreNotCollected() {
    var snapshot = snapshotWithWarmup(true, false);

    snapshot.forRequest(withReluctance(1.0)).raptorTransfers();

    assertThat(snapshot.cacheReport().entries()).isEmpty();
  }
}
