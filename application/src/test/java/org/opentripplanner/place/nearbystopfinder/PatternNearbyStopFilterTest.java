package org.opentripplanner.place.nearbystopfinder;

import static com.google.common.truth.Truth.assertThat;

import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.place.api.NearbyStop;
import org.opentripplanner.place.api.TestNearbyStopFactory;
import org.opentripplanner.transit.model._data.TransitRepositoryForTest;
import org.opentripplanner.transit.model.network.TripPattern;
import org.opentripplanner.transit.model.site.RegularStop;
import org.opentripplanner.transit.service.SiteRepository;

class PatternNearbyStopFilterTest {

  private static final TransitRepositoryForTest MODEL = TransitRepositoryForTest.of();
  private static final RegularStop S1 = MODEL.stop("S1").build();
  private static final RegularStop S2 = MODEL.stop("S2").build();
  private static final RegularStop S3 = MODEL.stop("S3").build();
  private static final RegularStop S4 = MODEL.stop("S4").build();
  private static final RegularStop S5 = MODEL.stop("S5").build();
  private static final RegularStop END = MODEL.stop("END").build();
  private static final SiteRepository SITE_REPOSITORY = MODEL.siteRepositoryBuilder()
    .withRegularStops(List.of(S1, S2, S3, S4, S5, END))
    .build();

  private static final TripPattern PATTERN = TransitRepositoryForTest.tripPattern(
    "P",
    TransitRepositoryForTest.route("R").build()
  )
    .withStopPattern(TransitRepositoryForTest.stopPattern(S1, S2, S3, S4, S5, END))
    .build();

  /** A second pattern that visits only the farther stops. */
  private static final TripPattern FAR_PATTERN = TransitRepositoryForTest.tripPattern(
    "FAR",
    TransitRepositoryForTest.route("R2").build()
  )
    .withStopPattern(TransitRepositoryForTest.stopPattern(S4, S5, END))
    .build();

  private static final NearbyStop TO_S1 = nearby(S1, 100);
  private static final NearbyStop TO_S2 = nearby(S2, 200);
  private static final NearbyStop TO_S3 = nearby(S3, 300);
  private static final NearbyStop TO_S4 = nearby(S4, 300);
  private static final NearbyStop TO_S5 = nearby(S5, 400);
  private static final List<NearbyStop> ALL = List.of(TO_S5, TO_S4, TO_S3, TO_S2, TO_S1);

  @Test
  void onlyTheClosestStopOfAPatternIsKept() {
    assertThat(filter(null)).containsExactly(TO_S1);
  }

  @Test
  void theStopsUpToTheFirstStopThatCanNotBeClosedAreKept() {
    assertThat(filter(closable(S1, S2))).containsExactly(TO_S1, TO_S2, TO_S3, TO_S4);
  }

  @Test
  void theClosestStopIsKeptAloneIfItCanNotBeClosed() {
    assertThat(filter(closable(S2, S3))).containsExactly(TO_S1);
  }

  @Test
  void allStopsAreKeptIfAllCanBeClosed() {
    assertThat(filter(closable(S1, S2, S3, S4, S5))).containsExactlyElementsIn(ALL);
  }

  @Test
  void eachPatternHasItsOwnCutOff() {
    // PATTERN is cut off at S3 and keeps S4 of the same weight, FAR_PATTERN at S5
    var result = filter(closable(S1, S2, S4), false, PATTERN, FAR_PATTERN);

    assertThat(result).containsExactly(TO_S1, TO_S2, TO_S3, TO_S4, TO_S5);
  }

  @Test
  void inReverseTheStopsWhereThePatternAlightsAreKept() {
    // The pattern does not alight at S1, its first stop
    var result = filter(closable(S1, S2), true, PATTERN);

    assertThat(result).containsExactly(TO_S2, TO_S3, TO_S4);
  }

  private static Collection<NearbyStop> filter(@Nullable Predicate<NearbyStop> mayBeClosed) {
    return filter(mayBeClosed, false, PATTERN);
  }

  private static Collection<NearbyStop> filter(
    @Nullable Predicate<NearbyStop> mayBeClosed,
    boolean reverseDirection,
    TripPattern... patterns
  ) {
    var subject = new PatternNearbyStopFilter(
      SITE_REPOSITORY,
      stopId ->
        Arrays.stream(patterns)
          .filter(pattern ->
            pattern
              .getStops()
              .stream()
              .anyMatch(s -> s.getId().equals(stopId))
          )
          .toList(),
      mayBeClosed
    );
    return subject.filterToStops(ALL, reverseDirection);
  }

  /** The paths to these stops may be closed. */
  private static Predicate<NearbyStop> closable(RegularStop... stops) {
    Set<FeedScopedId> ids = Set.of(
      Arrays.stream(stops)
        .map(RegularStop::getId)
        .toArray(FeedScopedId[]::new)
    );
    return path -> ids.contains(path.stopId());
  }

  private static NearbyStop nearby(RegularStop stop, double distance) {
    return TestNearbyStopFactory.nearbyStop(stop.getId(), distance);
  }
}
