package org.opentripplanner.transit.transfer.regular;

import java.io.Serializable;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.opentripplanner.transit.transfer.regular.api.preferences.AbstractUserPreferences;

/**
 * The regular-transfer path templates generated at graph build, keyed by
 * {@code (userPreferences, fromStop, toStop)}, and serialized with the graph. Written by the
 * {@link RegularTransferGenerator}.
 * <p>
 * This repository is only used at graph build, it is not the runtime repository. When the
 * application starts, it is converted into the {@link RegularTransferRepository}, which is then
 * only updated inside the transaction framework - see {@link #createRuntimeRepository}. The
 * conversion seals this repository: writing to it afterward throws an
 * {@link IllegalStateException}.
 *
 * @param <P> the street path type
 */
public interface RegularTransferBuildRepository<P> extends Serializable {
  /**
   * Create the first runtime {@link RegularTransferRepository} from the paths generated at graph
   * build, and seal the build repository: from now on regular transfers can only be updated
   * through the runtime repositories. They share the paths of the build repository instead of
   * copying them; the seal keeps them unchanged, writes to the build repository after this throw.
   */
  RegularTransferRepository<P> createRuntimeRepository();

  /**
   * Store the path templates for all transfers from {@code fromStop}, keyed by {@code toStop}.
   * Existing paths to other stops are kept. The given map is copied, not retained. Thread-safe.
   *
   * @throws IllegalStateException if the repository is sealed
   */
  void setPaths(
    AbstractUserPreferences<?> userPreferences,
    int fromStop,
    Map<Integer, P> pathsByToStop
  );

  /**
   * Store, for the transfers from {@code fromStop} that depend on ids, all the paths of the
   * transfer, keyed by {@code toStop}: the best path first, then the paths that avoid some of its
   * closable facility ids, see {@link AlternativePath}. The list is in the cost order of the
   * profile: while facilities are closed, the transfer uses the first path that depends on none of
   * them. The best path is also stored with
   * {@link #setPaths}, the paths here are an addition, used to choose another path when a facility
   * is unavailable. Existing entries for other stops are kept. The given map is copied, not
   * retained. Thread-safe.
   *
   * @throws IllegalStateException if the repository is sealed
   */
  void setAlternativePaths(
    AbstractUserPreferences<?> userPreferences,
    int fromStop,
    Map<Integer, List<AlternativePath<P>>> pathsByToStop
  );

  /**
   * Record the profiles the paths are generated for, by their user preferences, and whether the
   * alternative paths are generated, see {@link #setAlternativePaths}. This replaces the record of
   * an earlier generation.
   * <p>
   * The profiles are stored with the paths, also the profiles without any path, so the model
   * knows a profile that is generated, but finds no transfers.
   *
   * @throws IllegalStateException if the repository is sealed
   */
  void setGeneratedProfiles(Set<AbstractUserPreferences<?>> profiles, boolean pathAlternatives);

  /**
   * The user preferences of the profiles the paths are generated for, including the profiles
   * without any path. {@code null} if no paths were generated.
   */
  @Nullable
  Set<AbstractUserPreferences<?>> generatedProfiles();

  /** Whether the alternative paths are generated, {@code false} if no paths were generated. */
  boolean hasPathAlternatives();

  /** The number of paths stored under exactly the given user preferences. */
  int calculateNumberOfTransferPaths(AbstractUserPreferences<?> userPreferences);
}
