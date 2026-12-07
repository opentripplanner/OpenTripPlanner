package org.opentripplanner.transit.transfer.regular;

/**
 * A change of the regular transfers, prepared against a snapshot by a
 * {@link RegularTransferChangeBuilder}, and applied with {@link RegularTransferRepository#apply}.
 * The heavy work, re-costing the transfers, is done when the change is prepared, so applying it
 * only stores the result.
 * <p>
 * The change is not immutable: it is owned by one thread at a time. After it is handed over to the
 * writer thread, the thread that prepared it must not use it.
 */
public interface RegularTransferChange {}
