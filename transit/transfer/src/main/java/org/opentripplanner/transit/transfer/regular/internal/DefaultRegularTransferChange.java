package org.opentripplanner.transit.transfer.regular.internal;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.opentripplanner.raptor.data.transfers.regular.RaptorTransferStore;
import org.opentripplanner.transit.transfer.regular.RegularTransferChange;
import org.opentripplanner.transit.transfer.regular.api.preferences.AbstractUserPreferences;

/**
 * A change of the closed facilities, prepared against {@code base}.
 *
 * @param base              the snapshot the change is prepared against; {@code null} for the
 *                          paths generated at graph build
 * @param closedFacilityIds the ids of all closed facilities after the change
 * @param changedFromStops  the stops whose transfers the change changes, by profile
 * @param stores            the Raptor transfers after the change, by retained key of the cache;
 *                          {@code null} if no transfer changed
 */
record DefaultRegularTransferChange<P>(
  @Nullable DefaultRegularTransferRepositorySnapshot<P, ?> base,
  Set<String> closedFacilityIds,
  Map<AbstractUserPreferences<?>, Set<Integer>> changedFromStops,
  @Nullable Map<AbstractUserPreferences<?>, RaptorTransferStore> stores
) implements RegularTransferChange {
  /**
   * Prepare the change of the closed facilities from {@code closedBefore} to {@code closedAfter}
   * on {@code paths}: find the stops with a path that depends on a facility that is opened or
   * closed, and re-cost the Raptor transfers of the retained keys of the cache of {@code base} for
   * them and for {@code changedSinceBase}, the stops already changed since {@code base}. Without a
   * base there is no cache, and nothing is re-costed.
   */
  static <P> DefaultRegularTransferChange<P> prepare(
    @Nullable DefaultRegularTransferRepositorySnapshot<P, ?> base,
    OverlaidTemplatePaths<P> paths,
    Set<String> closedBefore,
    Set<String> closedAfter,
    Map<AbstractUserPreferences<?>, Set<Integer>> changedSinceBase
  ) {
    var changedFromStops = fromStopsDependingOnChange(paths, closedBefore, closedAfter);
    if (changedFromStops.isEmpty() || base == null) {
      return new DefaultRegularTransferChange<>(base, closedAfter, changedFromStops, null);
    }
    var stopsToRecost = new HashMap<AbstractUserPreferences<?>, Set<Integer>>();
    changedSinceBase.forEach((profile, stops) -> stopsToRecost.put(profile, new HashSet<>(stops)));
    changedFromStops.forEach((profile, stops) ->
      stopsToRecost.computeIfAbsent(profile, p -> new HashSet<>()).addAll(stops)
    );
    var stores = base.recostRetainedKeys(
      new OpenTemplatePaths<>(paths, closedAfter),
      stopsToRecost
    );
    return new DefaultRegularTransferChange<>(base, closedAfter, changedFromStops, stores);
  }

  /**
   * The stops whose transfers change when the closed facilities change from {@code before} to
   * {@code after}: the stops with a path that depends on a facility that is opened or closed, by
   * profile. Profiles without such a stop are left out.
   */
  private static Map<AbstractUserPreferences<?>, Set<Integer>> fromStopsDependingOnChange(
    OverlaidTemplatePaths<?> paths,
    Set<String> before,
    Set<String> after
  ) {
    var changedIds = new HashSet<>(before);
    changedIds.addAll(after);
    changedIds.removeAll(intersection(before, after));
    if (changedIds.isEmpty()) {
      return Map.of();
    }
    var result = new HashMap<AbstractUserPreferences<?>, Set<Integer>>();
    for (var profile : paths.profiles()) {
      var stops = paths.fromStopsDependingOn(profile, changedIds);
      if (!stops.isEmpty()) {
        result.put(profile, Set.copyOf(stops));
      }
    }
    return Map.copyOf(result);
  }

  private static Set<String> intersection(Set<String> a, Set<String> b) {
    var result = new HashSet<>(a);
    result.retainAll(b);
    return result;
  }
}
