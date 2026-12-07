package org.opentripplanner.transit.transfer.regular.internal;

import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.opentripplanner.transit.transfer.regular.RegularTransferChange;
import org.opentripplanner.transit.transfer.regular.RegularTransferChangeBuilder;

/** Builds a {@link DefaultRegularTransferChange} against a snapshot. */
class DefaultRegularTransferChangeBuilder<P> implements RegularTransferChangeBuilder {

  private final DefaultRegularTransferRepositorySnapshot<P, ?> base;

  @Nullable
  private Set<String> closedFacilityIds;

  private boolean prepared = false;

  DefaultRegularTransferChangeBuilder(DefaultRegularTransferRepositorySnapshot<P, ?> base) {
    this.base = base;
  }

  @Override
  public RegularTransferChangeBuilder closeFacilities(Set<String> closedFacilityIds) {
    this.closedFacilityIds = Set.copyOf(closedFacilityIds);
    return this;
  }

  @Override
  public RegularTransferChange prepare() {
    if (prepared) {
      throw new IllegalStateException("The change is already prepared.");
    }
    prepared = true;
    var basePaths = base.openPaths();
    var closed = closedFacilityIds == null ? basePaths.closedFacilityIds() : closedFacilityIds;
    return DefaultRegularTransferChange.prepare(
      base,
      basePaths.paths(),
      basePaths.closedFacilityIds(),
      closed,
      Map.of()
    );
  }
}
