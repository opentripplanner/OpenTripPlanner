package org.opentripplanner.transit.transfer.regular.internal;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.opentripplanner.core.model.basic.Reluctance;
import org.opentripplanner.transit.transfer.regular.RegularTransferRepositorySnapshot;
import org.opentripplanner.transit.transfer.regular.api.preferences.WalkPreferences;

/**
 * The write side of the runtime repository: replacing and resetting the transfers from a stop,
 * on top of the paths generated at graph build, and tracking the changed stops.
 */
class DefaultRegularTransferRepositoryTest {

  private static final WalkPreferences WALK = WalkPreferences.DEFAULT;
  private static final WalkPreferences UNKNOWN = withReluctance(7.0);

  private static final int A = 0;
  private static final int B = 1;
  private static final int C = 2;
  private static final int D = 3;

  private static final String PATH_AB = "A-B";
  private static final String PATH_AC = "A-C";
  private static final String PATH_BC = "B-C";
  private static final String PATH_AB_NEW = "A-B (new)";
  private static final String PATH_AD = "A-D";
  private static final String PATH_CA = "C-A";

  private DefaultRegularTransferBuildRepository<String> buildRepository;
  private DefaultRegularTransferRepository<String> repository;
  private RegularTransferRepositoryLifecycle<String, WalkPreferences> lifecycle;

  /** Graph build: A -> B, A -> C, B -> C */
  @BeforeEach
  void setUp() {
    buildRepository = new DefaultRegularTransferBuildRepository<>();
    buildRepository.setPaths(WALK, A, Map.of(B, PATH_AB, C, PATH_AC));
    buildRepository.setPaths(WALK, B, Map.of(C, PATH_BC));
    repository =
      (DefaultRegularTransferRepository<String>) buildRepository.createRuntimeRepository();
    lifecycle = TestLifecycles.pathsOnly(WALK);
  }

  @Test
  void withoutWritesTheSnapshotHasTheGraphBuildPaths() {
    var snapshot = freeze();
    assertEquals(PATH_AB, snapshot.forRequest(WALK).findPath(A, B));
    assertEquals(PATH_AC, snapshot.forRequest(WALK).findPath(A, C));
    assertEquals(PATH_BC, snapshot.forRequest(WALK).findPath(B, C));
  }

  @Test
  void replaceHidesAllGraphBuildPathsFromTheStop() {
    repository.replaceTransfersFrom(WALK, A, Map.of(B, PATH_AB_NEW, D, PATH_AD));

    var snapshot = freeze();
    assertEquals(PATH_AB_NEW, snapshot.forRequest(WALK).findPath(A, B));
    assertEquals(PATH_AD, snapshot.forRequest(WALK).findPath(A, D));
    // A -> C is not in the new paths, so it is gone - replace does not merge
    assertNull(snapshot.forRequest(WALK).findPath(A, C));
    // Other stops keep their graph-build paths
    assertEquals(PATH_BC, snapshot.forRequest(WALK).findPath(B, C));
  }

  @Test
  void replaceWithNoPathsRemovesAllTransfersFromTheStop() {
    repository.replaceTransfersFrom(WALK, A, Map.of());

    var snapshot = freeze();
    assertNull(snapshot.forRequest(WALK).findPath(A, B));
    assertNull(snapshot.forRequest(WALK).findPath(A, C));
    assertEquals(PATH_BC, snapshot.forRequest(WALK).findPath(B, C));
  }

  @Test
  void replaceAddsTransfersFromAStopWithoutGraphBuildPaths() {
    repository.replaceTransfersFrom(WALK, C, Map.of(A, PATH_CA));

    assertEquals(PATH_CA, freeze().forRequest(WALK).findPath(C, A));
  }

  @Test
  void theLastReplaceWins() {
    repository.replaceTransfersFrom(WALK, A, Map.of(D, PATH_AD));
    repository.replaceTransfersFrom(WALK, A, Map.of(B, PATH_AB_NEW));

    var snapshot = freeze();
    assertEquals(PATH_AB_NEW, snapshot.forRequest(WALK).findPath(A, B));
    assertNull(snapshot.forRequest(WALK).findPath(A, D));
  }

  @Test
  void replaceDoesNotRetainTheGivenMap() {
    var paths = new HashMap<Integer, String>();
    paths.put(B, PATH_AB_NEW);

    repository.replaceTransfersFrom(WALK, A, paths);
    paths.put(D, PATH_AD);

    assertNull(freeze().forRequest(WALK).findPath(A, D));
  }

  @Test
  void resetRestoresTheGraphBuildPaths() {
    repository.replaceTransfersFrom(WALK, A, Map.of(D, PATH_AD));
    freeze();

    repository.resetTransfersFrom(WALK, A);

    var snapshot = freeze();
    assertEquals(PATH_AB, snapshot.forRequest(WALK).findPath(A, B));
    assertEquals(PATH_AC, snapshot.forRequest(WALK).findPath(A, C));
    assertNull(snapshot.forRequest(WALK).findPath(A, D));
  }

  @Test
  void resetOfAStopWithoutGraphBuildPathsRemovesItsTransfers() {
    repository.replaceTransfersFrom(WALK, C, Map.of(A, PATH_CA));
    repository.resetTransfersFrom(WALK, C);

    assertNull(freeze().forRequest(WALK).findPath(C, A));
  }

  @Test
  void writesToAnUnknownProfileAreRejected() {
    assertThrows(IllegalArgumentException.class, () ->
      repository.replaceTransfersFrom(UNKNOWN, A, Map.of(B, PATH_AB_NEW))
    );
    assertThrows(IllegalArgumentException.class, () -> repository.resetTransfersFrom(UNKNOWN, A));
    assertThat(repository.freeze().changedFromStops()).isEmpty();
  }

  @Test
  void theChangedStopsAreTrackedByProfile() {
    repository.replaceTransfersFrom(WALK, A, Map.of(D, PATH_AD));
    repository.replaceTransfersFrom(WALK, C, Map.of());
    repository.replaceTransfersFrom(WALK, A, Map.of(B, PATH_AB_NEW));

    assertThat(repository.freeze().changedFromStops()).containsExactly(WALK, Set.of(A, C));
  }

  @Test
  void aRepositoryContinuingFromASnapshotStartsWithoutChanges() {
    repository.replaceTransfersFrom(WALK, A, Map.of(D, PATH_AD));
    freeze();

    assertThat(repository.freeze().changedFromStops()).isEmpty();
  }

  @Test
  void aResetIsAChangeOnlyIfTheStopWasReplaced() {
    repository.resetTransfersFrom(WALK, B);
    repository.replaceTransfersFrom(WALK, A, Map.of());
    freeze();

    repository.resetTransfersFrom(WALK, A);
    repository.resetTransfersFrom(WALK, B);
    assertThat(repository.freeze().changedFromStops()).containsExactly(WALK, Set.of(A));
  }

  @Test
  void aFrozenRepositoryCannotBeWrittenToOrFrozenAgain() {
    var frozen = repository;
    lifecycle.freeze(frozen);

    assertThrows(IllegalStateException.class, () -> frozen.replaceTransfersFrom(WALK, A, Map.of()));
    assertThrows(IllegalStateException.class, () -> frozen.resetTransfersFrom(WALK, A));
    assertThrows(IllegalStateException.class, () -> lifecycle.freeze(frozen));
  }

  @Test
  void aLaterTransactionDoesNotChangeThePublishedSnapshot() {
    repository.replaceTransfersFrom(WALK, A, Map.of(D, PATH_AD));
    var first = freeze();

    repository.replaceTransfersFrom(WALK, A, Map.of(B, PATH_AB_NEW));
    repository.replaceTransfersFrom(WALK, C, Map.of(A, PATH_CA));
    var second = freeze();

    assertEquals(PATH_AD, first.forRequest(WALK).findPath(A, D));
    assertNull(first.forRequest(WALK).findPath(A, B));
    assertNull(first.forRequest(WALK).findPath(C, A));
    assertEquals(PATH_AB_NEW, second.forRequest(WALK).findPath(A, B));
    assertEquals(PATH_CA, second.forRequest(WALK).findPath(C, A));
  }

  @Test
  void writesDoNotChangeTheBuildRepository() {
    repository.replaceTransfersFrom(WALK, A, Map.of(D, PATH_AD));
    repository.replaceTransfersFrom(WALK, B, Map.of());

    // A new runtime repository starts from the unchanged paths of the build repository
    var snapshot = TestLifecycles.initialSnapshot(buildRepository, WALK);
    assertEquals(PATH_AB, snapshot.forRequest(WALK).findPath(A, B));
    assertEquals(PATH_AC, snapshot.forRequest(WALK).findPath(A, C));
    assertNull(snapshot.forRequest(WALK).findPath(A, D));
    assertEquals(PATH_BC, snapshot.forRequest(WALK).findPath(B, C));
  }

  @Test
  void aRepositoryThatIsNotPublishedIsDiscarded() {
    repository.replaceTransfersFrom(WALK, A, Map.of(D, PATH_AD));
    var committed = freeze();

    // A failed transaction: its repository is not published
    repository.replaceTransfersFrom(WALK, A, Map.of(B, PATH_AB_NEW));
    repository.replaceTransfersFrom(WALK, C, Map.of(A, PATH_CA));
    repository = (DefaultRegularTransferRepository<String>) lifecycle.copyOnWrite(committed);

    var snapshot = freeze();
    assertEquals(PATH_AD, snapshot.forRequest(WALK).findPath(A, D));
    assertNull(snapshot.forRequest(WALK).findPath(A, B));
    assertNull(snapshot.forRequest(WALK).findPath(C, A));
  }

  @Test
  void writesAreMadeToTheExactProfileAndReadUnderTheClosestOne() {
    var low = withReluctance(1.0);
    var high = withReluctance(4.0);
    var build = new DefaultRegularTransferBuildRepository<String>();
    build.setPaths(low, A, Map.of(B, PATH_AB));
    build.setPaths(high, A, Map.of(B, PATH_AB));
    var repository = build.createRuntimeRepository();

    repository.replaceTransfersFrom(high, A, Map.of(B, PATH_AB_NEW));
    // Close is not exact: a write must name the profile itself
    assertThrows(IllegalArgumentException.class, () ->
      repository.replaceTransfersFrom(withReluctance(3.5), A, Map.of())
    );

    var snapshot = TestLifecycles.<String>pathsOnly(low, high).freeze(repository);
    assertEquals(PATH_AB, snapshot.forRequest(withReluctance(1.5)).findPath(A, B));
    assertEquals(PATH_AB_NEW, snapshot.forRequest(withReluctance(3.5)).findPath(A, B));
  }

  /**
   * Publish the paths of the repository, and continue with the repository of the next
   * transaction, as the framework does.
   */
  private RegularTransferRepositorySnapshot<String, WalkPreferences> freeze() {
    var snapshot = lifecycle.freeze(repository);
    repository = (DefaultRegularTransferRepository<String>) lifecycle.copyOnWrite(snapshot);
    return snapshot;
  }

  private static WalkPreferences withReluctance(double reluctance) {
    return WalkPreferences.of().withReluctance(Reluctance.of(reluctance)).build();
  }
}
