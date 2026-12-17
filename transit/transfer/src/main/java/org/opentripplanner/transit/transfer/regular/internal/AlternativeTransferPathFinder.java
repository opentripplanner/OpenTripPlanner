package org.opentripplanner.transit.transfer.regular.internal;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;
import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.raptor.data.stop.RaptorStopIndex;
import org.opentripplanner.transit.transfer.regular.AlternativePath;
import org.opentripplanner.transit.transfer.regular.RegularTransferBuildRepository;
import org.opentripplanner.transit.transfer.regular.spi.PathCriteria;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Finds the alternative paths of the regular transfers whose best path depends on closable
 * facility ids, at graph build, and stores them in the build repository. An alternative is the
 * best path of the transfer that avoids some of these ids. The stops may be searched in parallel.
 *
 * @param <P> the street path type
 * @param <R> the request type
 */
class AlternativeTransferPathFinder<P, R> {

  private static final Logger LOG = LoggerFactory.getLogger(AlternativeTransferPathFinder.class);

  /**
   * The max number of closable facility ids on a best path to search an alternative for each
   * non-empty subset of them: 255 searches. A path with more ids gets one search that avoids all of
   * them. Real transfer paths have few, mostly one or two.
   */
  static final int MAX_IDS_FOR_ALL_SUBSETS = 8;

  /** The max number of stops listed in the warning about transfers with many ids. */
  private static final int MAX_STOPS_IN_WARNING = 10;

  /**
   * The order of the alternative paths of a transfer: by the cost of the search of the profile,
   * then by duration.
   */
  private static final Comparator<PathCriteria> PROFILE_COST_ORDER = Comparator.comparingInt(
    PathCriteria::c1
  ).thenComparingInt(PathCriteria::durationInSeconds);

  private final RaptorStopIndex stopIndex;
  private final RegularTransferBuildRepository<P> buildRepository;

  /**
   * The number of searches that avoid closable facility ids, in addition to the discovery
   * searches.
   */
  private final LongAdder alternativeSearches = new LongAdder();

  /** The number of paths stored for the transfers that depend on ids. */
  private final LongAdder alternativePaths = new LongAdder();

  /**
   * The number of transfers with more than {@link #MAX_IDS_FOR_ALL_SUBSETS} closable facility ids
   * on the best path.
   */
  private final LongAdder transfersWithManyIds = new LongAdder();

  /** The stops these transfers start at. */
  private final Set<FeedScopedId> stopsWithManyIds = ConcurrentHashMap.newKeySet();

  AlternativeTransferPathFinder(
    RaptorStopIndex stopIndex,
    RegularTransferBuildRepository<P> buildRepository
  ) {
    this.stopIndex = stopIndex;
    this.buildRepository = buildRepository;
  }

  /**
   * Find the alternatives of the transfers from the stop that depend on ids and store all paths of
   * these transfers. For each non-empty subset {@code S} of the closable facility ids of a best
   * path, the best path of the transfer that avoids {@code S} is an alternative. There is one
   * search for each distinct subset, it is shared by all the transfers that need it. A transfer
   * without a path that avoids {@code S} has no alternative for {@code S}. If several subsets give
   * paths with the same closable facility ids and criteria, only the first is stored: the paths are
   * chosen by these alone, so the others would never be used. The number of searches
   * grows as 2^n for a path with n closable facility ids, so a path with more than
   * {@link #MAX_IDS_FOR_ALL_SUBSETS} ids gets one search that avoids all of them: the transfer then
   * uses that path as soon as one of the ids is closed.
   * <p>
   * The paths of a transfer are stored in the cost order of the profile: the best path first, so
   * its closable facility ids are known, then the alternatives by the cost the search of this
   * profile found them with, then by duration and by their closable facility ids. Choosing the
   * first path without a closed facility thus gives the path the profile itself would find if the
   * facilities were closed. The alternatives are not shared with other profiles, they are found
   * with the search of this profile.
   */
  void findAndStore(
    TransferProfileState<P, R> profile,
    FeedScopedId fromStopId,
    int fromStop,
    Map<Integer, AlternativePath<P>> bestPaths
  ) {
    var bestByToStop = new HashMap<Integer, AlternativePath<P>>();
    var foundByToStop = new HashMap<Integer, Map<FoundPathKey, FoundPath<P>>>();
    var toStopsByAvoidedIds = new HashMap<Set<String>, List<Integer>>();
    for (var entry : bestPaths.entrySet()) {
      int toStop = entry.getKey();
      var best = entry.getValue();
      var ids = best.closableFacilityIds();
      if (ids.isEmpty()) {
        continue;
      }
      bestByToStop.put(toStop, best);
      foundByToStop.put(toStop, new HashMap<>());
      for (var subset : idsToAvoid(fromStopId, ids)) {
        toStopsByAvoidedIds.computeIfAbsent(subset, k -> new ArrayList<>()).add(toStop);
      }
    }

    for (var entry : toStopsByAvoidedIds.entrySet()) {
      var avoidedIds = entry.getKey();
      var toStops = entry.getValue();
      alternativeSearches.increment();
      var found = CheapestPathPerStop.find(
        stopIndex,
        profile.search().findNearbyStops(fromStopId, profile.maxDurations(), avoidedIds)
      );
      for (int toStop : toStops) {
        var alternative = found.get(toStop);
        if (alternative != null) {
          foundByToStop
            .get(toStop)
            .putIfAbsent(
              new FoundPathKey(alternative.closableFacilityIds(), alternative.criteria()),
              new FoundPath<>(
                new AlternativePath<>(alternative.path(), alternative.closableFacilityIds()),
                alternative.criteria()
              )
            );
        }
      }
    }

    var stored = new HashMap<Integer, List<AlternativePath<P>>>();
    for (var entry : bestByToStop.entrySet()) {
      int toStop = entry.getKey();
      var sortedAlternatives = foundByToStop
        .get(toStop)
        .values()
        .stream()
        .sorted(
          Comparator.comparing(FoundPath<P>::criteria, PROFILE_COST_ORDER).thenComparing(f ->
            idsKey(f.path())
          )
        )
        .map(FoundPath::path)
        .toList();
      var paths = new ArrayList<AlternativePath<P>>();
      paths.add(entry.getValue());
      paths.addAll(sortedAlternatives);
      stored.put(toStop, List.copyOf(paths));
      alternativePaths.add(paths.size());
    }
    // Stops are generated in parallel, the build repository is not thread-safe
    synchronized (buildRepository) {
      buildRepository.setAlternativePaths(profile.userPreferences(), fromStop, stored);
    }
  }

  /** Log the number of searches and paths, and warn about the transfers with many ids. */
  void logSummary() {
    LOG.info(
      "Transfer alternatives: {} extra searches, {} paths stored for the transfers with closable facility ids.",
      alternativeSearches.sum(),
      alternativePaths.sum()
    );
    if (transfersWithManyIds.sum() > 0) {
      LOG.warn(
        "{} transfers have more than {} closable facility ids on the best path. Their only " +
          "alternative is the path that avoids all of them. The transfers start at {} stops: {}",
        transfersWithManyIds.sum(),
        MAX_IDS_FOR_ALL_SUBSETS,
        stopsWithManyIds.size(),
        stopsWithManyIds
          .stream()
          .map(FeedScopedId::toString)
          .sorted()
          .limit(MAX_STOPS_IN_WARNING)
          .toList()
      );
    }
  }

  /** The sorted closable facility ids, a stable key to order paths that cost the same. */
  private static String idsKey(AlternativePath<?> path) {
    return path.closableFacilityIds().stream().sorted().toList().toString();
  }

  /**
   * The sets of ids to search an alternative for: each non-empty subset of the ids, or, if there
   * are more than {@link #MAX_IDS_FOR_ALL_SUBSETS}, only all of them.
   */
  private List<Set<String>> idsToAvoid(FeedScopedId fromStopId, Set<String> ids) {
    if (ids.size() > MAX_IDS_FOR_ALL_SUBSETS) {
      transfersWithManyIds.increment();
      stopsWithManyIds.add(fromStopId);
      return List.of(ids);
    }
    return nonEmptySubsets(ids);
  }

  /** All non-empty subsets of the ids, there are 2^n - 1 of them. */
  private static List<Set<String>> nonEmptySubsets(Set<String> ids) {
    var list = List.copyOf(ids);
    var subsets = new ArrayList<Set<String>>();
    for (int mask = 1; mask < 1 << list.size(); ++mask) {
      var subset = new HashSet<String>();
      for (int i = 0; i < list.size(); ++i) {
        if ((mask & (1 << i)) != 0) {
          subset.add(list.get(i));
        }
      }
      subsets.add(Set.copyOf(subset));
    }
    return subsets;
  }

  /**
   * What an alternative path is chosen and ordered by. The path itself is not part of it: the same
   * street path found by two searches may not be equal.
   */
  private record FoundPathKey(Set<String> closableFacilityIds, PathCriteria criteria) {}

  /** An alternative path and the criteria the search of the profile found it with. */
  private record FoundPath<P>(AlternativePath<P> path, PathCriteria criteria) {}
}
