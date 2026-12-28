package org.opentripplanner.transit.transfer.regular.internal;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.opentripplanner.core.model.basic.Reluctance;
import org.opentripplanner.transit.transfer.regular.api.preferences.WalkPreferences;

class DefaultRegularTransferBuildRepositoryTest {

  private static final WalkPreferences WALK = WalkPreferences.DEFAULT;

  private static final int A = 0;
  private static final int B = 1;
  private static final int C = 2;

  private static final String PATH_AB = "A-B";
  private static final String PATH_AC = "A-C";
  private static final String PATH_BC = "B-C";
  private static final String PATH_AB_NEW = "A-B (new)";

  @Test
  void calculateNumberOfTransferPathsCountsThePathsOfTheGivenPreferencesOnly() {
    var buildRepository = createBuildRepository();
    var other = WalkPreferences.of().withReluctance(Reluctance.of(4.0)).build();
    buildRepository.setPaths(other, A, Map.of(B, PATH_AB));

    assertEquals(3, buildRepository.calculateNumberOfTransferPaths(WALK));
    assertEquals(1, buildRepository.calculateNumberOfTransferPaths(other));
  }

  @Test
  void setPathsKeepsThePathsToOtherStops() {
    var buildRepository = createBuildRepository();

    buildRepository.setPaths(WALK, A, Map.of(B, PATH_AB_NEW));

    var snapshot = TestLifecycles.initialSnapshot(buildRepository, WALK);
    assertEquals(PATH_AB_NEW, snapshot.forRequest(WALK).findPath(A, B));
    assertEquals(PATH_AC, snapshot.forRequest(WALK).findPath(A, C));
    assertEquals(PATH_BC, snapshot.forRequest(WALK).findPath(B, C));
  }

  @Test
  void runtimeRepositoryContainsTheGeneratedPaths() {
    var snapshot = TestLifecycles.initialSnapshot(createBuildRepository(), WALK);

    assertEquals(PATH_AB, snapshot.forRequest(WALK).findPath(A, B));
    assertEquals(PATH_AC, snapshot.forRequest(WALK).findPath(A, C));
    assertEquals(PATH_BC, snapshot.forRequest(WALK).findPath(B, C));
  }

  @Test
  void noProfilesAreRecordedIfNoPathsWereGenerated() {
    var buildRepository = new DefaultRegularTransferBuildRepository<String>();

    assertNull(buildRepository.generatedProfiles());
    assertFalse(buildRepository.hasPathAlternatives());
  }

  @Test
  void theGeneratedProfilesAreSerialized() throws Exception {
    var buildRepository = new DefaultRegularTransferBuildRepository<String>();
    buildRepository.setGeneratedProfiles(Set.of(WALK), true);

    var bytes = new ByteArrayOutputStream();
    try (var out = new ObjectOutputStream(bytes)) {
      out.writeObject(buildRepository);
    }
    try (var in = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
      var copy = (DefaultRegularTransferBuildRepository<?>) in.readObject();
      assertEquals(Set.of(WALK), copy.generatedProfiles());
      assertTrue(copy.hasPathAlternatives());
    }
  }

  @Test
  void createRuntimeRepositorySealsTheBuildRepository() {
    var buildRepository = createBuildRepository();

    buildRepository.createRuntimeRepository();

    var ex = assertThrows(IllegalStateException.class, () ->
      buildRepository.setPaths(WALK, A, Map.of(B, PATH_AB_NEW))
    );
    assertThat(ex.getMessage()).contains("sealed");
    // Reads still work
    assertEquals(3, buildRepository.calculateNumberOfTransferPaths(WALK));
  }

  @Test
  void runtimeWritesDoNotChangeTheBuildRepository() {
    var buildRepository = createBuildRepository();
    var runtimeRepository = buildRepository.createRuntimeRepository();
    var lifecycle = TestLifecycles.<String>pathsOnly(WALK);

    // The paths of the build repository are the base of the runtime repository, a write
    // replaces the paths from stop A in the runtime repository only
    runtimeRepository.replaceTransfersFrom(WALK, A, Map.of(B, PATH_AB_NEW));

    assertEquals(PATH_AB_NEW, lifecycle.freeze(runtimeRepository).forRequest(WALK).findPath(A, B));
    // A new runtime repository starts from the unchanged paths of the build repository
    assertEquals(
      PATH_AB,
      TestLifecycles.initialSnapshot(buildRepository, WALK).forRequest(WALK).findPath(A, B)
    );
  }

  private static DefaultRegularTransferBuildRepository<String> createBuildRepository() {
    var buildRepository = new DefaultRegularTransferBuildRepository<String>();
    buildRepository.setPaths(WALK, A, Map.of(B, PATH_AB, C, PATH_AC));
    buildRepository.setPaths(WALK, B, Map.of(C, PATH_BC));
    return buildRepository;
  }
}
