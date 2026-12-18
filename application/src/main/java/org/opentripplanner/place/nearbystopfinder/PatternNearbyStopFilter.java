package org.opentripplanner.place.nearbystopfinder;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import org.jspecify.annotations.Nullable;
import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.framework.application.OTPFeature;
import org.opentripplanner.place.api.NearbyStop;
import org.opentripplanner.transit.model.network.TripPattern;
import org.opentripplanner.transit.model.site.RegularStop;
import org.opentripplanner.transit.model.site.StopLocation;
import org.opentripplanner.transit.service.SiteRepository;
import org.opentripplanner.utils.collection.MinMap;

/**
 * Filters nearby stops based on trip pattern availability.
 * <p>
 * This filter ensures that transfers are only generated between stops that are served by trip
 * patterns. For each trip pattern passing nearby, it keeps only the closest stop where boarding or
 * alighting is possible (depending on direction).
 * <p>
 * Stops without patterns may still be included if they are marked as sometimes-used by real-time
 * updates (when the IncludeStopsUsedRealTimeInTransfers feature is enabled).
 * <p>
 * A path can be closed later, for example if an elevator on it goes out of service. Then another
 * stop of the pattern may be the closest. With {@code mayBeClosed}, the stops of a pattern are kept
 * in the order of their weight up to the first stop whose path can not be closed. Closing a path
 * does not make the others shorter, so the closest stop is one of them. This holds as long as the
 * street search finds the same paths: with a duration limit, it may reach a stop it did not reach
 * before.
 */
class PatternNearbyStopFilter implements NearbyStopFilter {

  private final SiteRepository siteRepository;
  private final PatternsByStopLookup patternsByStopLookup;

  @Nullable
  private final Predicate<NearbyStop> mayBeClosed;

  /**
   * @param patternsByStopLookup the scheduled trip patterns visiting a stop
   * @param mayBeClosed          whether a path can be closed later, or {@code null} to keep only
   *                             the closest stop of each pattern
   */
  PatternNearbyStopFilter(
    SiteRepository siteRepository,
    PatternsByStopLookup patternsByStopLookup,
    @Nullable Predicate<NearbyStop> mayBeClosed
  ) {
    this.siteRepository = siteRepository;
    this.patternsByStopLookup = patternsByStopLookup;
    this.mayBeClosed = mayBeClosed;
  }

  @Override
  public boolean includeFromStop(FeedScopedId id, boolean reverseDirection) {
    var stop = siteRepository.getRegularStop(id);
    boolean hasPatterns = !findPatternsForStop(stop, !reverseDirection).isEmpty();
    return hasPatterns || includeStopUsedRealtime(stop);
  }

  @Override
  public Collection<NearbyStop> filterToStops(
    Collection<NearbyStop> nearbyStops,
    boolean reverseDirection
  ) {
    if (mayBeClosed != null) {
      return filterToStopsThatMayBeClosest(nearbyStops, reverseDirection);
    }
    // Track the closest stop on each pattern passing nearby.
    MinMap<FeedScopedId, NearbyStop> closestStopForPattern = MinMap.ofNaturalOrder();

    // The end result
    Set<NearbyStop> uniqueStopsResult = new HashSet<>();

    for (var it : nearbyStops) {
      StopLocation stop = siteRepository.getStopLocation(it.stopId());

      if (stop instanceof RegularStop regularStop) {
        var patternsForStop = findPatternsForStop(regularStop, reverseDirection);

        if (patternsForStop.isEmpty() && includeStopUsedRealtime(regularStop)) {
          uniqueStopsResult.add(it);
        }

        for (var pattern : patternsForStop) {
          closestStopForPattern.putMin(pattern, it);
        }
      }
    }
    uniqueStopsResult.addAll(closestStopForPattern.values());

    return uniqueStopsResult;
  }

  /**
   * For each pattern, keep the stops in the order of their weight up to the first stop whose path
   * can not be closed, and the stops of the same weight as that stop. If the paths to all the stops
   * of the pattern may be closed, all of them are kept.
   */
  private Collection<NearbyStop> filterToStopsThatMayBeClosest(
    Collection<NearbyStop> nearbyStops,
    boolean reverseDirection
  ) {
    Map<FeedScopedId, List<NearbyStop>> stopsForPattern = new HashMap<>();
    Set<NearbyStop> uniqueStopsResult = new HashSet<>();

    for (var it : nearbyStops) {
      StopLocation stop = siteRepository.getStopLocation(it.stopId());

      if (stop instanceof RegularStop regularStop) {
        var patternsForStop = findPatternsForStop(regularStop, reverseDirection);

        if (patternsForStop.isEmpty() && includeStopUsedRealtime(regularStop)) {
          uniqueStopsResult.add(it);
        }

        for (var pattern : patternsForStop) {
          stopsForPattern.computeIfAbsent(pattern, k -> new ArrayList<>()).add(it);
        }
      }
    }
    for (var stops : stopsForPattern.values()) {
      stops.sort(null);
      NearbyStop cutOff = null;
      for (var it : stops) {
        if (cutOff != null && it.compareTo(cutOff) > 0) {
          break;
        }
        uniqueStopsResult.add(it);
        if (cutOff == null && !mayBeClosed.test(it)) {
          cutOff = it;
        }
      }
    }
    return uniqueStopsResult;
  }

  /**
   * Find all candidate patterns for the given destination {@code stop}. Only return patterns where
   * we can board(forward direction) or alight(reverse direction) at the given stop.
   */
  private List<FeedScopedId> findPatternsForStop(RegularStop stop, boolean reverseDirection) {
    return patternsByStopLookup
      .findPatterns(stop.getId())
      .stream()
      .filter(reverseDirection ? p -> p.alightingExist(stop) : p -> p.boardingExist(stop))
      .map(TripPattern::getId)
      .toList();
  }

  private boolean includeStopUsedRealtime(RegularStop stop) {
    return OTPFeature.IncludeStopsUsedRealTimeInTransfers.isOn() && stop.isSometimesUsedRealtime();
  }
}
