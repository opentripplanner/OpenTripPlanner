package org.opentripplanner.transit.transfer.regular;

import java.util.Set;

/**
 * Builds a change of the regular transfers against a snapshot, see
 * {@link RegularTransferRepositorySnapshot#changeTransfers()}. The builder is used on one thread,
 * and does not write to the repository: the change it prepares is applied with
 * {@link RegularTransferRepository#apply}.
 */
public interface RegularTransferChangeBuilder {
  /**
   * Close the given facilities, and open all others, see {@link RegularTransferRepository#apply}.
   * If it is not called, the facilities of the snapshot stay closed.
   *
   * @param closedFacilityIds the ids of all closed facilities. The set is copied, not retained.
   */
  RegularTransferChangeBuilder closeFacilities(Set<String> closedFacilityIds);

  /**
   * Create the change: select the paths the transfers use, and re-cost the Raptor transfers of the
   * profiles and the warmup entries. This is the heavy part of the change, and can run on any
   * thread, so it does not have to run on the writer thread. If the closed facilities are the ones of the
   * snapshot, nothing is re-costed, and the change is cheap. May only be called once.
   *
   * @throws IllegalStateException if the change is already prepared
   */
  RegularTransferChange prepare();
}
