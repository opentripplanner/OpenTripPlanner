package org.opentripplanner.transfer.configure;

import static com.google.common.truth.Truth.assertThat;
import static org.opentripplanner.transit.model._data.TransitRepositoryForTest.stopPattern;
import static org.opentripplanner.transit.model._data.TransitRepositoryForTest.tripPattern;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.opentripplanner.framework.application.OTPFeature;
import org.opentripplanner.place.api.NearbyStop;
import org.opentripplanner.routing.api.request.RouteRequest;
import org.opentripplanner.street.api.path.TestVertexArrival;
import org.opentripplanner.transfer.dataimport.StopsVisitedByPatterns;
import org.opentripplanner.transit.dataimport.TimetableDataImport;
import org.opentripplanner.transit.model._data.TransitRepositoryForTest;
import org.opentripplanner.transit.model.site.RegularStop;
import org.opentripplanner.transit.model.timetable.Trip;
import org.opentripplanner.transit.service.SiteRepository;
import org.opentripplanner.transit.transfer.regular.api.maxduration.MaxDurationsPreference;
import org.opentripplanner.transit.transfer.regular.api.parameters.TransferParameters;
import org.opentripplanner.transit.transfer.regular.api.parameters.TransferProfileType;

class StreetTransferFactoryTest {

  private static final TransitRepositoryForTest MODEL = TransitRepositoryForTest.of();
  private static final RegularStop SCHEDULED = MODEL.stop("scheduled").build();
  private static final RegularStop OTHER_SCHEDULED = MODEL.stop("other-scheduled").build();
  private static final RegularStop REALTIME_ONLY = MODEL.stop("realtime-only")
    .withSometimesUsedRealtime(true)
    .build();
  private static final RegularStop UNUSED = MODEL.stop("unused").build();
  private static final RegularStop NO_TRANSFERS = MODEL.stop("no-transfers")
    .withParentStation(MODEL.station("closed").withTransfersNotAllowed(true).build())
    .build();

  private final SiteRepository siteRepository = MODEL.siteRepositoryBuilder()
    .withRegularStops(List.of(SCHEDULED, OTHER_SCHEDULED, REALTIME_ONLY, UNUSED, NO_TRANSFERS))
    .build();
  private final StopsVisitedByPatterns stopPatterns = createStopPatterns();

  @Test
  void aStopVisitedByAScheduledPatternIsATransferSource() {
    assertThat(isSource(SCHEDULED)).isTrue();
  }

  @Test
  void aStopNoPatternVisitsIsNotATransferSource() {
    assertThat(isSource(UNUSED)).isFalse();
  }

  @Test
  void aStopUsedByRealtimeOnlyIsATransferSourceWhenTheFeatureIsOn() {
    OTPFeature.IncludeStopsUsedRealTimeInTransfers.testOn(() ->
      assertThat(isSource(REALTIME_ONLY)).isTrue()
    );
  }

  @Test
  void aStopUsedByRealtimeOnlyIsNotATransferSourceWhenTheFeatureIsOff() {
    OTPFeature.IncludeStopsUsedRealTimeInTransfers.testOff(() ->
      assertThat(isSource(REALTIME_ONLY)).isFalse()
    );
  }

  @Test
  void anUnusedStopIsNotATransferSourceEvenWhenTheFeatureIsOn() {
    OTPFeature.IncludeStopsUsedRealTimeInTransfers.testOn(() ->
      assertThat(isSource(UNUSED)).isFalse()
    );
  }

  @Test
  void everyStopIsATransferSourceWhenConsideringPatternsIsOff() {
    OTPFeature.ConsiderPatternsForDirectTransfers.testOff(() -> {
      assertThat(isSource(SCHEDULED)).isTrue();
      assertThat(isSource(UNUSED)).isTrue();
      assertThat(isSource(REALTIME_ONLY)).isTrue();
    });
  }

  @Test
  void aStopThatDoesNotAllowTransfersIsNeverATransferSource() {
    OTPFeature.ConsiderPatternsForDirectTransfers.testOff(() ->
      assertThat(isSource(NO_TRANSFERS)).isFalse()
    );
    OTPFeature.ConsiderPatternsForDirectTransfers.testOn(() ->
      assertThat(isSource(NO_TRANSFERS)).isFalse()
    );
  }

  @Test
  void thePatternFilterKeepsOnlyTheClosestStopWithoutAlternativePaths() {
    assertThat(StreetTransferFactory.mayBeClosed(parameters(false))).isNull();
  }

  @Test
  void thePatternFilterKnowsThePathsThatMayBeClosedWithAlternativePaths() {
    var mayBeClosed = StreetTransferFactory.mayBeClosed(parameters(true));

    assertThat(mayBeClosed).isNotNull();
    var nearbyStop = new NearbyStop(SCHEDULED.getId(), 0, TestVertexArrival.ofWalking().build());
    assertThat(mayBeClosed.test(nearbyStop)).isFalse();
  }

  private static TransferParameters<RouteRequest> parameters(boolean pathAlternatives) {
    return new TransferParameters<>(
      List.of(StreetTransferFactory.defaultWalkProfile()),
      Map.of(TransferProfileType.WALK, MaxDurationsPreference.DEFAULT),
      List.of(),
      pathAlternatives
    );
  }

  private boolean isSource(RegularStop stop) {
    return StreetTransferFactory.isTransferSource(siteRepository, stopPatterns, stop.getId());
  }

  private static StopsVisitedByPatterns createStopPatterns() {
    Trip trip = TransitRepositoryForTest.trip("t1").build();
    var pattern = tripPattern("p1", trip.getRoute())
      .withStopPattern(stopPattern(SCHEDULED, OTHER_SCHEDULED))
      .build();
    var timetableDataImport = new TimetableDataImport();
    timetableDataImport.addTripPattern(pattern.getId(), pattern);
    return new StopsVisitedByPatterns(timetableDataImport);
  }
}
