package org.opentripplanner.transit.transfer.regular;

import java.util.Map;
import java.util.Set;
import org.opentripplanner.transit.transfer.regular.api.preferences.AbstractUserPreferences;

/**
 * Mutable side of the regular-transfer repository. It holds every {@code P} path template, keyed
 * by {@code (profile, fromStop, toStop)}: the paths generated at graph build, with the transfers
 * from some stops replaced at runtime.
 * <p>
 * The repository is part of the transaction framework and only exists at runtime: write access is
 * only available through a {@code WriteContext} on the writer thread, requests read the immutable
 * {@link RegularTransferRepositorySnapshot} published on each commit. The repository is created
 * from the {@link RegularTransferBuildRepository}.
 * <p>
 * The unit of change is all transfers from one stop under one profile. The caller computes the
 * complete set of transfers a stop should have; the repository does not merge, and it does not
 * track why a stop's transfers were replaced. A profile is the exact user preferences the paths
 * were generated under at graph build.
 *
 * @param <P> the street path type
 */
public interface RegularTransferRepository<P> {
  /**
   * Replace all transfers from {@code fromStop} under {@code profile} with the given paths, keyed
   * by {@code toStop}. An empty map removes all transfers from the stop. The given map is copied,
   * not retained.
   *
   * @throws IllegalArgumentException if no paths were generated for {@code profile} at graph build
   */
  void replaceTransfersFrom(
    AbstractUserPreferences<?> profile,
    int fromStop,
    Map<Integer, P> pathsByToStop
  );

  /**
   * Undo {@link #replaceTransfersFrom}: the transfers from {@code fromStop} under
   * {@code profile} are the ones generated at graph build again. Does nothing if they were not
   * replaced.
   *
   * @throws IllegalArgumentException if no paths were generated for {@code profile} at graph build
   */
  void resetTransfersFrom(AbstractUserPreferences<?> profile, int fromStop);

  /**
   * Close the given facilities, and open all others. A path is not used as a transfer if one of
   * its {@code TransferPath#closableFacilityIds()} is in the set; the first stored path of the
   * transfer without a closed facility is used instead, and the pair has no transfer if there is
   * none. The stored paths are in the cost order of the profile, and only avoid subsets of the
   * facilities of the best path. The request preferences only re-cost that path, they do not
   * choose another one. See {@code RegularTransferBuildRepository#setAlternativePaths}.
   * <p>
   * The set is the complete state: every facility that is not in the set is open. Calling the
   * method twice with the same set changes nothing (idempotent). The repository compares the set
   * with the previous one, and only the stops that have a path that depends on a facility that was
   * opened or closed are updated. An empty set opens everything. An id that no path depends on is
   * kept and ignored. A facility can be an elevator or any other part of the street network that
   * can be closed, the transfer module only sees opaque ids.
   * <p>
   * The closed facilities are independent of the transfers replaced with
   * {@link #replaceTransfersFrom}: the paths given there have no alternatives, so they are used
   * whatever is closed.
   *
   * <p>
   * The Raptor transfers of the profiles and the warmup entries are re-costed here, on the calling
   * thread. To do this off the writer thread, prepare a {@link RegularTransferChange}, and
   * {@link #apply} it.
   *
   * @param closedFacilityIds the ids of all closed facilities. The set is copied, not retained.
   */
  void closeFacilities(Set<String> closedFacilityIds);

  /**
   * Close the given facilities with a change prepared against a snapshot. If the repository
   * continues from that snapshot, was not written to in this transaction, and the change was
   * prepared for the same closed facilities, the prepared result is stored as it is. Otherwise the
   * change is prepared again here, from the state of the repository, with
   * {@link #closeFacilities}.
   *
   * @param closedFacilityIds the ids of all closed facilities after the change, see
   *                          {@link #closeFacilities}. The set is copied, not retained.
   */
  void apply(RegularTransferChange change, Set<String> closedFacilityIds);
}
