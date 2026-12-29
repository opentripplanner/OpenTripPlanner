package org.opentripplanner.transit.transfer.regular.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.opentripplanner.core.framework.transaction.configure.TransactionFactory;
import org.opentripplanner.core.model.transaction.RepositoryHandle;
import org.opentripplanner.core.model.transaction.RepositoryRegistry;
import org.opentripplanner.core.model.transaction.UpdateManager;
import org.opentripplanner.transit.transfer.regular.RegularTransferRepository;
import org.opentripplanner.transit.transfer.regular.RegularTransferRepositorySnapshot;
import org.opentripplanner.transit.transfer.regular.api.preferences.WalkPreferences;

/**
 * Exercise the lifecycle through the real transaction framework: a write is visible only to
 * requests started after the commit, each transaction writes to a new repository, and a failed
 * write is rolled back.
 */
class RegularTransferRepositoryLifecycleTest {

  private static final WalkPreferences WALK = WalkPreferences.DEFAULT;

  private static final int A = 0;
  private static final int B = 1;
  private static final int C = 2;

  private static final String PATH_AB = "A-B";
  private static final String PATH_AC = "A-C";
  private static final String PATH_BC = "B-C";

  private DefaultRegularTransferBuildRepository<String> buildRepository;
  private RepositoryRegistry registry;
  private UpdateManager updateManager;
  private RepositoryHandle<
    RegularTransferRepositorySnapshot<String, WalkPreferences>,
    RegularTransferRepository<String>
  > handle;

  @BeforeEach
  void setUp() {
    buildRepository = new DefaultRegularTransferBuildRepository<>();
    buildRepository.setPaths(WALK, A, Map.of(B, PATH_AB));

    registry = TransactionFactory.createRepositoryRegistry();
    handle = registry.registerRepository(
      buildRepository.createRuntimeRepository(),
      TestLifecycles.pathsOnly(WALK)
    );
    updateManager = TransactionFactory.createUpdateManagerWithAtomicCommits(
      "test",
      registry,
      Thread.ofPlatform().factory()
    );
  }

  @AfterEach
  void tearDown() {
    updateManager.shutdown();
  }

  @Test
  void initialSnapshotContainsTheGraphBuildPaths() {
    assertEquals(PATH_AB, snapshot().forRequest(WALK).findPath(A, B));
  }

  @Test
  void writeIsVisibleOnlyToScopesCreatedAfterTheCommit() throws Exception {
    var before = snapshot();

    submit(repository -> repository.replaceTransfersFrom(WALK, A, Map.of(C, PATH_AC)));

    var after = snapshot();
    assertNull(before.forRequest(WALK).findPath(A, C));
    assertEquals(PATH_AB, before.forRequest(WALK).findPath(A, B));
    assertEquals(PATH_AC, after.forRequest(WALK).findPath(A, C));
    assertNull(after.forRequest(WALK).findPath(A, B));
  }

  @Test
  void eachTransactionWritesToANewRepository() throws Exception {
    var first = new AtomicReference<RegularTransferRepository<String>>();
    var second = new AtomicReference<RegularTransferRepository<String>>();

    submit(repository -> {
      first.set(repository);
      repository.replaceTransfersFrom(WALK, A, Map.of(C, PATH_AC));
    });
    submit(repository -> {
      second.set(repository);
      repository.replaceTransfersFrom(WALK, B, Map.of(C, PATH_BC));
    });

    assertNotSame(first.get(), second.get());
    var snapshot = snapshot();
    assertEquals(PATH_AC, snapshot.forRequest(WALK).findPath(A, C));
    assertEquals(PATH_BC, snapshot.forRequest(WALK).findPath(B, C));
  }

  @Test
  void writesAreNotVisibleInTheBuildRepository() throws Exception {
    submit(repository -> repository.replaceTransfersFrom(WALK, A, Map.of(C, PATH_AC)));

    assertEquals(1, buildRepository.calculateNumberOfTransferPaths(WALK));
  }

  @Test
  void failedWriteIsRolledBack() throws Exception {
    submit(repository -> repository.replaceTransfersFrom(WALK, A, Map.of(C, PATH_AC)));
    var failed = updateManager.submit(ctx -> {
      var repository = ctx.repository(handle);
      repository.resetTransfersFrom(WALK, A);
      repository.replaceTransfersFrom(WALK, B, Map.of(C, PATH_BC));
      throw new IllegalStateException("Expected failure");
    });
    assertThrows(ExecutionException.class, failed::get);

    // The next transaction continues from the last committed snapshot, not the failed write.
    submit(repository -> repository.replaceTransfersFrom(WALK, C, Map.of()));

    var snapshot = snapshot();
    assertEquals(PATH_AC, snapshot.forRequest(WALK).findPath(A, C));
    assertNull(snapshot.forRequest(WALK).findPath(A, B));
    assertNull(snapshot.forRequest(WALK).findPath(B, C));
  }

  private void submit(Consumer<RegularTransferRepository<String>> write) throws Exception {
    updateManager.submit(ctx -> write.accept(ctx.repository(handle))).get();
  }

  private RegularTransferRepositorySnapshot<String, WalkPreferences> snapshot() {
    return handle.repositorySnapshot(registry.scope());
  }
}
