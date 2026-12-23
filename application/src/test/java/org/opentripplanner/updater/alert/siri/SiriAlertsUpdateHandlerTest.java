package org.opentripplanner.updater.alert.siri;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.micrometer.core.instrument.Metrics;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.math.BigInteger;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.opentripplanner.GtfsTest;
import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.core.model.time.TimePeriod;
import org.opentripplanner.framework.application.OTPFeature;
import org.opentripplanner.routing.alertpatch.AlertSeverity;
import org.opentripplanner.routing.alertpatch.AlertUrl;
import org.opentripplanner.routing.alertpatch.EntityKey;
import org.opentripplanner.routing.alertpatch.EntitySelector;
import org.opentripplanner.routing.alertpatch.StopCondition;
import org.opentripplanner.routing.alertpatch.StopConditionsHelper;
import org.opentripplanner.routing.alertpatch.TransitAlert;
import org.opentripplanner.routing.algorithm.raptoradapter.transit.RaptorTransitDataTestFactory;
import org.opentripplanner.service.transitalert.TransitAlertService;
import org.opentripplanner.service.transitalert.internal.DefaultTransitAlertRepository;
import org.opentripplanner.service.transitalert.internal.DefaultTransitAlertService;
import org.opentripplanner.transit.model.timetable.Direction;
import org.opentripplanner.transit.repository.DefaultTimetableRepository;
import org.opentripplanner.transit.service.DefaultTransitService;
import org.opentripplanner.transit.service.TransitService;
import org.opentripplanner.updater.DefaultTransitRealTimeUpdateContext;
import org.opentripplanner.updater.TransitRealTimeUpdateContext;
import org.opentripplanner.updater.trip.UpdateIncrementality;
import uk.org.ifopt.siri21.StopPlaceRef;
import uk.org.siri.siri21.AffectedLineStructure;
import uk.org.siri.siri21.AffectedRouteStructure;
import uk.org.siri.siri21.AffectedStopPlaceStructure;
import uk.org.siri.siri21.AffectedStopPointStructure;
import uk.org.siri.siri21.AffectedVehicleJourneyStructure;
import uk.org.siri.siri21.AffectsScopeStructure;
import uk.org.siri.siri21.DataFrameRefStructure;
import uk.org.siri.siri21.DatedVehicleJourneyRef;
import uk.org.siri.siri21.DefaultedTextStructure;
import uk.org.siri.siri21.DirectionRefStructure;
import uk.org.siri.siri21.DirectionStructure;
import uk.org.siri.siri21.FramedVehicleJourneyRefStructure;
import uk.org.siri.siri21.HalfOpenTimestampOutputRangeStructure;
import uk.org.siri.siri21.InfoLinkStructure;
import uk.org.siri.siri21.LineRef;
import uk.org.siri.siri21.PtSituationElement;
import uk.org.siri.siri21.ReportTypeEnumeration;
import uk.org.siri.siri21.RoutePointTypeEnumeration;
import uk.org.siri.siri21.ServiceDelivery;
import uk.org.siri.siri21.SeverityEnumeration;
import uk.org.siri.siri21.SituationExchangeDeliveryStructure;
import uk.org.siri.siri21.SituationNumber;
import uk.org.siri.siri21.StopPointRefStructure;
import uk.org.siri.siri21.VehicleJourneyRef;
import uk.org.siri.siri21.WorkflowStatusEnumeration;

public class SiriAlertsUpdateHandlerTest extends GtfsTest {

  private static final String FEED_ID = "FEED";

  SiriAlertsUpdateHandler alertsUpdateHandler;

  private DefaultTransitAlertRepository repository;

  TransitService transitService;

  private TransitRealTimeUpdateContext realTimeUpdateContext;

  @Override
  public String getFeedName() {
    return "gtfs/interlining";
  }

  @BeforeEach
  @Override
  public void setUp() throws Exception {
    super.setUp();

    repository = new DefaultTransitAlertRepository();
    realTimeUpdateContext = new DefaultTransitRealTimeUpdateContext(
      transitRepository,
      new DefaultTimetableRepository(
        RaptorTransitDataTestFactory.empty(),
        timetableDataImport.toScheduledTimetableData()
      ),
      () -> {
        throw new UnsupportedOperationException(
          "The realtime-vehicle repository is not available in this test context"
        );
      },
      () -> {
        throw new UnsupportedOperationException(
          "The shape repository is not available in this test context"
        );
      },
      () -> {
        throw new UnsupportedOperationException(
          "The elevator status repository is not available in this test context"
        );
      },
      () -> {
        throw new UnsupportedOperationException(
          "The regular transfer repository is not available in this test context"
        );
      },
      () -> repository
    );
    transitService = new DefaultTransitService(
      transitRepository,
      DefaultTimetableRepository.scheduledOnly(timetableDataImport.toScheduledTimetableData())
    );
    alertsUpdateHandler = new SiriAlertsUpdateHandler(FEED_ID, Duration.ZERO);
  }

  /**
   * A read-only view of the alerts the handler has written to the repository so far.
   */
  private TransitAlertService transitAlertService() {
    return new DefaultTransitAlertService(repository.freeze());
  }

  @Test
  public void testSiriSxUpdateForStop() {
    assertTrue(transitAlertService().getAllAlerts().isEmpty());

    final String situationNumber = "TST:SituationNumber:1234";
    final FeedScopedId stopId = new FeedScopedId(FEED_ID, "stop0");
    List<RoutePointTypeEnumeration> stopConditions = Arrays.asList(
      RoutePointTypeEnumeration.DESTINATION,
      RoutePointTypeEnumeration.NOT_STOPPING,
      RoutePointTypeEnumeration.REQUEST_STOP
    );

    PtSituationElement ptSituation = createPtSituationElement(
      situationNumber,
      ZonedDateTime.parse("2014-01-01T00:00:00+01:00"),
      ZonedDateTime.parse("2014-01-01T23:59:59+01:00"),
      createAffectsStop(stopConditions, stopId.getId())
    );

    Integer priorityValue = 3;
    ptSituation.setPriority(BigInteger.valueOf(priorityValue));

    InfoLinkStructure infoLink = new InfoLinkStructure();
    final String infoLinkUri = "http://www.test.com";
    final String infoLinkLabel = "testlabel";

    infoLink.setUri(infoLinkUri);
    infoLink.getLabels().add(createDefaultedTextStructure(infoLinkLabel));

    ptSituation.setInfoLinks(new PtSituationElement.InfoLinks());
    ptSituation.getInfoLinks().getInfoLinks().add(infoLink);

    final ReportTypeEnumeration reportType = ReportTypeEnumeration.INCIDENT;
    ptSituation.setReportType(reportType);
    ptSituation.setSeverity(SeverityEnumeration.SEVERE);

    final ServiceDelivery serviceDelivery = createServiceDelivery(ptSituation);
    alertsUpdateHandler.update(
      serviceDelivery,
      UpdateIncrementality.DIFFERENTIAL,
      realTimeUpdateContext
    );

    assertFalse(transitAlertService().getAllAlerts().isEmpty());

    final Collection<TransitAlert> stopPatches = transitAlertService().getStopAlerts(stopId);

    assertNotNull(stopPatches);
    assertEquals(1, stopPatches.size());
    final TransitAlert transitAlert = stopPatches.iterator().next();

    assertEquals(situationNumber, transitAlert.getId().getId());
    assertEquals(reportType.value(), transitAlert.type());
    assertEquals(AlertSeverity.SEVERE, transitAlert.severity());
    assertEquals(priorityValue, transitAlert.priority());

    assertTrue(containsOnlyEntitiesOfClass(transitAlert, EntitySelector.Stop.class));
    assertTrue(matchesEntity(transitAlert, stopId));

    assertEquals(1, transitAlert.entities().size());
    EntitySelector entitySelector = transitAlert.entities().iterator().next();
    assertTrue(
      ((EntitySelector.Stop) entitySelector).stopConditions().contains(StopCondition.DESTINATION)
    );
    assertTrue(
      StopConditionsHelper.matchesStopCondition(entitySelector, Set.of(StopCondition.DESTINATION))
    );

    assertTrue(
      ((EntitySelector.Stop) entitySelector).stopConditions().contains(StopCondition.NOT_STOPPING)
    );
    assertTrue(
      StopConditionsHelper.matchesStopCondition(entitySelector, Set.of(StopCondition.NOT_STOPPING))
    );

    assertTrue(
      ((EntitySelector.Stop) entitySelector).stopConditions().contains(StopCondition.REQUEST_STOP)
    );
    assertTrue(
      StopConditionsHelper.matchesStopCondition(entitySelector, Set.of(StopCondition.REQUEST_STOP))
    );

    // The following StopConditions are not added to the EntitySelector, and should not match
    assertFalse(
      ((EntitySelector.Stop) entitySelector).stopConditions().contains(StopCondition.START_POINT)
    );
    assertFalse(
      StopConditionsHelper.matchesStopCondition(entitySelector, Set.of(StopCondition.START_POINT))
    );

    assertFalse(
      ((EntitySelector.Stop) entitySelector)
        .stopConditions()
        .contains(StopCondition.EXCEPTIONAL_STOP)
    );
    assertFalse(
      StopConditionsHelper.matchesStopCondition(
        entitySelector,
        Set.of(StopCondition.EXCEPTIONAL_STOP)
      )
    );

    assertNotNull(transitAlert.siriUrls());
    assertFalse(transitAlert.siriUrls().isEmpty());

    final List<AlertUrl> alertUrlList = transitAlert.siriUrls();
    AlertUrl alertUrl = alertUrlList.getFirst();
    assertEquals(infoLinkUri, alertUrl.uri());
    assertEquals(infoLinkLabel, alertUrl.label());
  }

  @Test
  public void testSiriSxUpdateForStopMultipleValidityPeriods() {
    assertTrue(transitAlertService().getAllAlerts().isEmpty());

    final String situationNumber = "TST:SituationNumber:1234";

    final FeedScopedId stopId = new FeedScopedId(FEED_ID, "stop0");

    List<RoutePointTypeEnumeration> stopConditions = Arrays.asList(
      RoutePointTypeEnumeration.DESTINATION,
      RoutePointTypeEnumeration.NOT_STOPPING,
      RoutePointTypeEnumeration.REQUEST_STOP
    );

    PtSituationElement ptSituation = createPtSituationElement(
      situationNumber,
      null,
      null,
      createAffectsStop(stopConditions, stopId.getId())
    );

    final ZonedDateTime startTimePeriod_1 = ZonedDateTime.parse("2014-01-01T10:00:00+01:00");
    final ZonedDateTime endTimePeriod_1 = ZonedDateTime.parse("2014-01-01T11:00:00+01:00");
    final ZonedDateTime startTimePeriod_2 = ZonedDateTime.parse("2014-01-02T10:00:00+01:00");
    final ZonedDateTime endTimePeriod_2 = ZonedDateTime.parse("2014-01-02T11:00:00+01:00");

    HalfOpenTimestampOutputRangeStructure period_1 = new HalfOpenTimestampOutputRangeStructure();
    period_1.setStartTime(startTimePeriod_1);
    period_1.setEndTime(endTimePeriod_1);
    ptSituation.getValidityPeriods().add(period_1);

    HalfOpenTimestampOutputRangeStructure period_2 = new HalfOpenTimestampOutputRangeStructure();
    period_2.setStartTime(startTimePeriod_2);
    period_2.setEndTime(endTimePeriod_2);
    ptSituation.getValidityPeriods().add(period_2);

    final ReportTypeEnumeration reportType = ReportTypeEnumeration.INCIDENT;
    ptSituation.setReportType(reportType);
    ptSituation.setSeverity(SeverityEnumeration.SEVERE);

    final ServiceDelivery serviceDelivery = createServiceDelivery(ptSituation);
    alertsUpdateHandler.update(
      serviceDelivery,
      UpdateIncrementality.DIFFERENTIAL,
      realTimeUpdateContext
    );

    assertFalse(transitAlertService().getAllAlerts().isEmpty());

    final Collection<TransitAlert> stopPatches = transitAlertService().getStopAlerts(stopId);

    assertNotNull(stopPatches);
    assertEquals(1, stopPatches.size());
    final TransitAlert transitAlert = stopPatches.iterator().next();

    assertTrue(matchesEntity(transitAlert, stopId));

    assertValidity("period 1", transitAlert, startTimePeriod_1, endTimePeriod_1);

    assertValidity("period 2", transitAlert, startTimePeriod_2, endTimePeriod_2);
  }

  @Test
  public void testSiriSxUpdateForMultipleStops() {
    assertTrue(transitAlertService().getAllAlerts().isEmpty());

    final String situationNumber = "TST:SituationNumber:1234";

    final FeedScopedId stopId0 = new FeedScopedId(FEED_ID, "stop0");
    final FeedScopedId stopId1 = new FeedScopedId(FEED_ID, "stop1");

    PtSituationElement ptSituation = createPtSituationElement(
      situationNumber,
      ZonedDateTime.parse("2014-01-01T00:00:00+01:00"),
      ZonedDateTime.parse("2014-01-01T23:59:59+01:00"),
      createAffectsStop(List.of(), stopId0.getId(), stopId1.getId())
    );

    final ReportTypeEnumeration reportType = ReportTypeEnumeration.INCIDENT;
    ptSituation.setReportType(reportType);

    final SeverityEnumeration severity = SeverityEnumeration.SEVERE;
    ptSituation.setSeverity(severity);

    final ServiceDelivery serviceDelivery = createServiceDelivery(ptSituation);
    alertsUpdateHandler.update(
      serviceDelivery,
      UpdateIncrementality.DIFFERENTIAL,
      realTimeUpdateContext
    );

    assertFalse(transitAlertService().getAllAlerts().isEmpty());

    Collection<TransitAlert> stopPatches = transitAlertService().getStopAlerts(stopId0);

    assertNotNull(stopPatches);
    assertEquals(1, stopPatches.size());
    TransitAlert transitAlert = stopPatches.iterator().next();
    assertTrue(containsOnlyEntitiesOfClass(transitAlert, EntitySelector.Stop.class));
    assertTrue(matchesEntity(transitAlert, stopId0));

    boolean foundStartPointStopCondition = false;
    boolean foundDestinationStopCondition = false;
    for (EntitySelector entity : transitAlert.entities()) {
      if (((EntitySelector.Stop) entity).stopConditions().contains(StopCondition.START_POINT)) {
        foundStartPointStopCondition = true;
      }
      if (((EntitySelector.Stop) entity).stopConditions().contains(StopCondition.DESTINATION)) {
        foundDestinationStopCondition = true;
      }
    }
    assertTrue(
      foundStartPointStopCondition,
      "Alert does not contain default condition START_POINT"
    );
    assertTrue(
      foundDestinationStopCondition,
      "Alert does not contain default condition DESTINATION"
    );

    stopPatches = transitAlertService().getStopAlerts(stopId1);

    assertNotNull(stopPatches);
    assertEquals(1, stopPatches.size());
    transitAlert = stopPatches.iterator().next();

    assertTrue(containsOnlyEntitiesOfClass(transitAlert, EntitySelector.Stop.class));
    assertTrue(matchesEntity(transitAlert, stopId1));

    foundStartPointStopCondition = false;
    foundDestinationStopCondition = false;
    for (EntitySelector entity : transitAlert.entities()) {
      if (((EntitySelector.Stop) entity).stopConditions().contains(StopCondition.START_POINT)) {
        foundStartPointStopCondition = true;
      }
      if (((EntitySelector.Stop) entity).stopConditions().contains(StopCondition.DESTINATION)) {
        foundDestinationStopCondition = true;
      }
    }

    assertTrue(
      foundStartPointStopCondition,
      "Alert does not contain default condition START_POINT"
    );
    assertTrue(
      foundDestinationStopCondition,
      "Alert does not contain default condition DESTINATION"
    );
  }

  @Test
  public void testSiriSxUpdateForTrip() {
    final FeedScopedId tripId = new FeedScopedId(FEED_ID, "route0-trip1");

    assertTrue(transitAlertService().getAllAlerts().isEmpty());

    final String situationNumber = "TST:SituationNumber:1234";
    final ZonedDateTime startTime = ZonedDateTime.parse("2014-01-01T00:00:00+01:00");
    final ZonedDateTime endTime = ZonedDateTime.parse("2014-01-01T23:59:59+01:00");

    PtSituationElement ptSituation = createPtSituationElement(
      situationNumber,
      startTime,
      endTime,
      createAffectsFramedVehicleJourney(tripId.getId(), "2014-01-01")
    );

    alertsUpdateHandler.update(
      createServiceDelivery(ptSituation),
      UpdateIncrementality.DIFFERENTIAL,
      realTimeUpdateContext
    );

    assertFalse(transitAlertService().getAllAlerts().isEmpty());

    LocalDate serviceDate = LocalDate.of(2014, 1, 1);
    final Collection<TransitAlert> tripPatches = transitAlertService().getTripAlerts(
      tripId,
      serviceDate
    );

    assertNotNull(tripPatches);
    assertEquals(1, tripPatches.size());
    final TransitAlert transitAlert = tripPatches.iterator().next();

    assertTrue(containsOnlyEntitiesOfClass(transitAlert, EntitySelector.Trip.class));
    assertTrue(matchesEntity(transitAlert, tripId));

    assertEquals(situationNumber, transitAlert.getId().getId());

    // Effective validity should be calculated based on the actual departures when Operating dat/service date is provided
    final ZonedDateTime effectiveStartDate = ZonedDateTime.ofInstant(
      transitAlert.getEffectiveStartDate(),
      startTime.getZone()
    );
    final ZonedDateTime effectiveEndDate = ZonedDateTime.ofInstant(
      transitAlert.getEffectiveEndDate(),
      endTime.getZone()
    );

    assertEquals(effectiveStartDate, startTime);
    assertEquals(effectiveEndDate, endTime);
  }

  @Test
  public void testSiriSxUpdateForTripWithoutSpecificDate() {
    final FeedScopedId tripId = new FeedScopedId(FEED_ID, "route0-trip1");

    assertTrue(transitAlertService().getAllAlerts().isEmpty());

    final String situationNumber = "TST:SituationNumber:1234";
    final ZonedDateTime startTime = ZonedDateTime.parse("2014-01-01T00:00:00+01:00");
    final ZonedDateTime endTime = ZonedDateTime.parse("2014-01-01T23:59:59+01:00");

    PtSituationElement ptSituation = createPtSituationElement(
      situationNumber,
      startTime,
      endTime,
      createAffectsFramedVehicleJourney(tripId.getId(), null)
    );

    alertsUpdateHandler.update(
      createServiceDelivery(ptSituation),
      UpdateIncrementality.DIFFERENTIAL,
      realTimeUpdateContext
    );

    assertFalse(transitAlertService().getAllAlerts().isEmpty());

    // Verify that requesting specific date does include alert for all dates
    LocalDate serviceDate = LocalDate.of(2014, 1, 1);
    Collection<TransitAlert> tripPatches = transitAlertService().getTripAlerts(tripId, serviceDate);

    assertNotNull(tripPatches);
    assertEquals(1, tripPatches.size());
    final TransitAlert datedTransitAlert = tripPatches.iterator().next();

    // Verify that NOT requesting specific date includes alert for all dates
    tripPatches = transitAlertService().getTripAlerts(tripId);

    assertNotNull(tripPatches);
    assertEquals(1, tripPatches.size());

    final TransitAlert transitAlert = tripPatches.iterator().next();

    assertEquals(transitAlert, datedTransitAlert);

    assertTrue(containsOnlyEntitiesOfClass(transitAlert, EntitySelector.Trip.class));
    assertTrue(matchesEntity(transitAlert, tripId));

    assertEquals(situationNumber, transitAlert.getId().getId());

    // Effective validity should be calculated based on the actual departures when Operating dat/service date is provided
    final ZonedDateTime effectiveStartDate = ZonedDateTime.ofInstant(
      transitAlert.getEffectiveStartDate(),
      startTime.getZone()
    );
    final ZonedDateTime effectiveEndDate = ZonedDateTime.ofInstant(
      transitAlert.getEffectiveEndDate(),
      endTime.getZone()
    );

    assertEquals(effectiveStartDate, startTime);
    assertEquals(effectiveEndDate, endTime);
  }

  @Test
  public void testSiriSxUpdateForTripByVehicleJourney() {
    final FeedScopedId tripId = new FeedScopedId(FEED_ID, "route0-trip1");

    assertTrue(transitAlertService().getAllAlerts().isEmpty());

    var modelZoneId = transitRepository.getTimeZone();
    var situationNumber = "TST:SituationNumber:1234";
    var startTime = LocalDateTime.parse("2014-01-01T00:00:00").atZone(modelZoneId);
    var endTime = LocalDateTime.parse("2014-01-01T23:59:59").atZone(modelZoneId);

    PtSituationElement ptSituation = createPtSituationElement(
      situationNumber,
      startTime,
      endTime,
      createAffectsVehicleJourney(tripId.getId(), startTime)
    );

    alertsUpdateHandler.update(
      createServiceDelivery(ptSituation),
      UpdateIncrementality.DIFFERENTIAL,
      realTimeUpdateContext
    );

    assertFalse(transitAlertService().getAllAlerts().isEmpty());

    LocalDate serviceDate = LocalDate.of(2014, 1, 1);
    final Collection<TransitAlert> tripPatches = transitAlertService().getTripAlerts(
      tripId,
      serviceDate
    );

    assertNotNull(tripPatches);
    assertEquals(1, tripPatches.size());
    final TransitAlert transitAlert = tripPatches.iterator().next();

    assertEquals(situationNumber, transitAlert.getId().getId());
    assertTrue(containsOnlyEntitiesOfClass(transitAlert, EntitySelector.Trip.class));
    assertTrue(matchesEntity(transitAlert, tripId));
  }

  @Test
  public void testSiriSxUpdateForTripAndStopByVehicleJourney() {
    final FeedScopedId tripId = new FeedScopedId(FEED_ID, "route0-trip1");
    final FeedScopedId stopId0 = new FeedScopedId(FEED_ID, "stop0");
    final FeedScopedId stopId1 = new FeedScopedId(FEED_ID, "stop1");

    assertTrue(transitAlertService().getAllAlerts().isEmpty());

    ZoneId zoneId = transitRepository.getTimeZone();
    final String situationNumber = "TST:SituationNumber:1234";
    final ZonedDateTime startTime = LocalDateTime.parse("2014-01-01T00:00:00").atZone(zoneId);
    final ZonedDateTime endTime = LocalDateTime.parse("2014-01-01T23:59:59").atZone(zoneId);

    PtSituationElement ptSituation = createPtSituationElement(
      situationNumber,
      startTime,
      endTime,
      createAffectsVehicleJourney(tripId.getId(), startTime, stopId0.getId(), stopId1.getId())
    );

    alertsUpdateHandler.update(
      createServiceDelivery(ptSituation),
      UpdateIncrementality.DIFFERENTIAL,
      realTimeUpdateContext
    );

    assertFalse(transitAlertService().getAllAlerts().isEmpty());

    final LocalDate serviceDate = LocalDate.of(2014, 1, 1);

    Collection<TransitAlert> tripPatches = transitAlertService().getStopAndTripAlerts(
      stopId0,
      tripId,
      serviceDate
    );

    assertNotNull(tripPatches);
    assertEquals(1, tripPatches.size());
    TransitAlert transitAlert = tripPatches.iterator().next();
    assertEquals(situationNumber, transitAlert.getId().getId());
    assertTrue(matchesEntity(transitAlert, stopId0, tripId, serviceDate));

    tripPatches = transitAlertService().getStopAndTripAlerts(stopId1, tripId, serviceDate);
    assertNotNull(tripPatches);
    assertEquals(1, tripPatches.size());
    transitAlert = tripPatches.iterator().next();

    assertEquals(situationNumber, transitAlert.getId().getId());
    assertTrue(containsOnlyEntitiesOfClass(transitAlert, EntitySelector.StopAndTrip.class));
    assertTrue(matchesEntity(transitAlert, stopId1, tripId, serviceDate));
  }

  @Test
  public void testSiriSxUpdateForTripByDatedVehicleJourney() {
    final FeedScopedId tripId = new FeedScopedId(FEED_ID, "route0-trip1");

    assertTrue(transitAlertService().getAllAlerts().isEmpty());

    final String situationNumber = "TST:SituationNumber:1234";
    final ZonedDateTime startTime = ZonedDateTime.parse("2014-01-01T00:00:00+01:00");
    final ZonedDateTime endTime = ZonedDateTime.parse("2014-01-01T23:59:59+01:00");

    PtSituationElement ptSituation = createPtSituationElement(
      situationNumber,
      startTime,
      endTime,
      createAffectsDatedVehicleJourney(tripId.getId())
    );

    alertsUpdateHandler.update(
      createServiceDelivery(ptSituation),
      UpdateIncrementality.DIFFERENTIAL,
      realTimeUpdateContext
    );

    assertFalse(transitAlertService().getAllAlerts().isEmpty());

    LocalDate serviceDate = LocalDate.of(2014, 1, 1);
    final Collection<TransitAlert> tripPatches = transitAlertService().getTripAlerts(
      tripId,
      serviceDate
    );

    assertNotNull(tripPatches);
    assertEquals(1, tripPatches.size());
    final TransitAlert transitAlert = tripPatches.iterator().next();

    assertEquals(situationNumber, transitAlert.getId().getId());
    assertTrue(containsOnlyEntitiesOfClass(transitAlert, EntitySelector.Trip.class));
    assertTrue(matchesEntity(transitAlert, tripId));
  }

  @Test
  public void testSiriSxUpdateForLine() {
    final FeedScopedId lineRef = new FeedScopedId(FEED_ID, "route0");

    assertTrue(transitAlertService().getAllAlerts().isEmpty());

    final String situationNumber = "TST:SituationNumber:1234";
    final ZonedDateTime startTime = ZonedDateTime.parse("2014-01-01T00:00:00+01:00");
    final ZonedDateTime endTime = ZonedDateTime.parse("2014-01-01T23:59:59+01:00");

    PtSituationElement ptSituation = createPtSituationElement(
      situationNumber,
      startTime,
      endTime,
      createAffectsLine(lineRef.getId())
    );

    final ServiceDelivery serviceDelivery = createServiceDelivery(ptSituation);
    alertsUpdateHandler.update(
      serviceDelivery,
      UpdateIncrementality.DIFFERENTIAL,
      realTimeUpdateContext
    );

    assertFalse(transitAlertService().getAllAlerts().isEmpty());

    final Collection<TransitAlert> tripPatches = transitAlertService().getRouteAlerts(lineRef);

    assertNotNull(tripPatches);
    assertEquals(1, tripPatches.size());
    final TransitAlert transitAlert = tripPatches.iterator().next();

    assertTrue(containsOnlyEntitiesOfClass(transitAlert, EntitySelector.Route.class));
    assertTrue(matchesEntity(transitAlert, lineRef));
    assertEquals(situationNumber, transitAlert.getId().getId());

    // Effective validity should be calculated based on the actual departures when Operating dat/service date is provided
    final ZonedDateTime effectiveStartDate = ZonedDateTime.ofInstant(
      transitAlert.getEffectiveStartDate(),
      startTime.getZone()
    );
    final ZonedDateTime effectiveEndDate = ZonedDateTime.ofInstant(
      transitAlert.getEffectiveEndDate(),
      endTime.getZone()
    );

    assertEquals(startTime, effectiveStartDate);
    assertEquals(endTime, effectiveEndDate);
  }

  @Test
  public void testSiriSxUpdateForLineThenExpiry() {
    final FeedScopedId lineRef = new FeedScopedId(FEED_ID, "route0");

    assertTrue(transitAlertService().getAllAlerts().isEmpty());

    final String situationNumber = "TST:SituationNumber:1234";
    final ZonedDateTime startTime = ZonedDateTime.parse("2014-01-01T00:00:00+01:00");
    final ZonedDateTime endTime = ZonedDateTime.parse("2014-01-01T23:59:59+01:00");

    PtSituationElement ptSituation = createPtSituationElement(
      situationNumber,
      startTime,
      endTime,
      createAffectsLine(lineRef.getId())
    );

    alertsUpdateHandler.update(
      createServiceDelivery(ptSituation),
      UpdateIncrementality.DIFFERENTIAL,
      realTimeUpdateContext
    );

    assertFalse(transitAlertService().getAllAlerts().isEmpty());

    Collection<TransitAlert> tripPatches = transitAlertService().getRouteAlerts(lineRef);

    assertNotNull(tripPatches);
    assertEquals(1, tripPatches.size());
    final TransitAlert transitAlert = tripPatches.iterator().next();
    assertTrue(containsOnlyEntitiesOfClass(transitAlert, EntitySelector.Route.class));
    assertTrue(matchesEntity(transitAlert, lineRef));
    assertEquals(situationNumber, transitAlert.getId().getId());

    ptSituation = createPtSituationElement(
      situationNumber,
      startTime,
      endTime,
      createAffectsLine(lineRef.getId())
    );

    ptSituation.setProgress(WorkflowStatusEnumeration.CLOSED);

    alertsUpdateHandler.update(
      createServiceDelivery(ptSituation),
      UpdateIncrementality.DIFFERENTIAL,
      realTimeUpdateContext
    );

    tripPatches = transitAlertService().getRouteAlerts(lineRef);

    assertNotNull(tripPatches);
    assertTrue(tripPatches.isEmpty());
  }

  @Test
  public void testSiriSxUpdateWithoutTextRemovesPreviousVersion() {
    final FeedScopedId lineRef = new FeedScopedId(FEED_ID, "route0");
    final String situationNumber = "TST:SituationNumber:1234";
    final ZonedDateTime startTime = ZonedDateTime.parse("2014-01-01T00:00:00+01:00");
    final ZonedDateTime endTime = ZonedDateTime.parse("2014-01-01T23:59:59+01:00");
    PtSituationElement ptSituation = createPtSituationElement(
      situationNumber,
      startTime,
      endTime,
      createAffectsLine(lineRef.getId())
    );
    alertsUpdateHandler.update(
      createServiceDelivery(ptSituation),
      UpdateIncrementality.DIFFERENTIAL,
      realTimeUpdateContext
    );
    assertEquals(1, transitAlertService().getRouteAlerts(lineRef).size());
    // A new version without any text cannot be mapped to an alert
    ptSituation = createPtSituationElement(
      situationNumber,
      startTime,
      endTime,
      createAffectsLine(lineRef.getId())
    );
    ptSituation.getDescriptions().clear();
    ptSituation.getSummaries().clear();
    alertsUpdateHandler.update(
      createServiceDelivery(ptSituation),
      UpdateIncrementality.DIFFERENTIAL,
      realTimeUpdateContext
    );
    assertTrue(transitAlertService().getAllAlerts().isEmpty());
  }

  @Test
  public void testSiriSxFullDatasetReplacesPreviousAlerts() {
    final FeedScopedId lineRef = new FeedScopedId(FEED_ID, "route0");
    final ZonedDateTime startTime = ZonedDateTime.parse("2014-01-01T00:00:00+01:00");
    final ZonedDateTime endTime = ZonedDateTime.parse("2014-01-01T23:59:59+01:00");
    alertsUpdateHandler.update(
      createServiceDelivery(
        List.of(
          createPtSituationElement("TST:1", startTime, endTime, createAffectsLine(lineRef.getId())),
          createPtSituationElement("TST:2", startTime, endTime, createAffectsLine(lineRef.getId()))
        )
      ),
      UpdateIncrementality.FULL_DATASET,
      realTimeUpdateContext
    );
    assertEquals(2, transitAlertService().getAllAlerts().size());
    // Situation TST:1 is no longer part of the full data set
    alertsUpdateHandler.update(
      createServiceDelivery(
        createPtSituationElement("TST:2", startTime, endTime, createAffectsLine(lineRef.getId()))
      ),
      UpdateIncrementality.FULL_DATASET,
      realTimeUpdateContext
    );
    var alerts = transitAlertService().getAllAlerts();
    assertEquals(1, alerts.size());
    assertEquals("TST:2", alerts.iterator().next().getId().getId());
  }

  @Test
  public void testSiriSxUpdateForTripAndStop() {
    final FeedScopedId tripId = new FeedScopedId(FEED_ID, "route0-trip1");

    assertTrue(transitAlertService().getAllAlerts().isEmpty());

    final String situationNumber = "TST:SituationNumber:1234";
    final FeedScopedId stopId0 = new FeedScopedId(FEED_ID, "stop0");
    final FeedScopedId stopId1 = new FeedScopedId(FEED_ID, "stop1");

    PtSituationElement ptSituation = createPtSituationElement(
      situationNumber,
      ZonedDateTime.parse("2014-01-01T00:00:00+01:00"),
      ZonedDateTime.parse("2014-01-01T23:59:59+01:00"),
      createAffectsFramedVehicleJourney(
        tripId.getId(),
        "2014-01-01",
        stopId0.getId(),
        stopId1.getId()
      )
    );

    final ServiceDelivery serviceDelivery = createServiceDelivery(ptSituation);
    alertsUpdateHandler.update(
      serviceDelivery,
      UpdateIncrementality.DIFFERENTIAL,
      realTimeUpdateContext
    );

    assertFalse(transitAlertService().getAllAlerts().isEmpty());

    /*
     * Trip and stop-alerts should result in several TransitAlertes. One for each tripId/stop combination
     */

    final LocalDate serviceDate = LocalDate.of(2014, 1, 1);
    Collection<TransitAlert> tripPatches = transitAlertService().getStopAndTripAlerts(
      stopId0,
      tripId,
      serviceDate
    );

    assertNotNull(tripPatches);
    assertEquals(1, tripPatches.size());
    TransitAlert transitAlert = tripPatches.iterator().next();

    assertEquals(situationNumber, transitAlert.getId().getId());
    assertTrue(containsOnlyEntitiesOfClass(transitAlert, EntitySelector.StopAndTrip.class));
    assertTrue(matchesEntity(transitAlert, stopId0, tripId, serviceDate));

    tripPatches = transitAlertService().getStopAndTripAlerts(stopId1, tripId, serviceDate);

    assertNotNull(tripPatches);
    assertEquals(1, tripPatches.size());
    transitAlert = tripPatches.iterator().next();
    assertEquals(situationNumber, transitAlert.getId().getId());
    assertTrue(containsOnlyEntitiesOfClass(transitAlert, EntitySelector.StopAndTrip.class));
    assertTrue(matchesEntity(transitAlert, stopId1, tripId, serviceDate));
  }

  @Test
  public void testSiriSxUpdateForLineAndStop() {
    final String routeId = "route0";

    assertTrue(transitAlertService().getAllAlerts().isEmpty());

    final String situationNumber = "TST:SituationNumber:1234";
    final String stopId0 = "stop0";
    final String stopId1 = "stop1";
    PtSituationElement ptSituation = createPtSituationElement(
      situationNumber,
      ZonedDateTime.parse("2014-01-01T00:00:00+01:00"),
      ZonedDateTime.parse("2014-01-01T23:59:59+01:00"),
      createAffectsLine(routeId, stopId0, stopId1)
    );

    final ServiceDelivery serviceDelivery = createServiceDelivery(ptSituation);
    alertsUpdateHandler.update(
      serviceDelivery,
      UpdateIncrementality.DIFFERENTIAL,
      realTimeUpdateContext
    );

    assertFalse(transitAlertService().getAllAlerts().isEmpty());

    /*
     * Line and stop-alerts should result in several TransitAlertes. One for each routeId/stop combination
     */

    assertLineAndStopAlerts(situationNumber, routeId, stopId0, stopId1);
  }

  @Test
  public void testSiriSxUpdateForLineAndExternallyDefinedStopPoint() {
    final String routeId = "route0";

    assertTrue(transitAlertService().getAllAlerts().isEmpty());

    final String situationNumber = "TST:SituationNumber:1234";
    final String stopId0 = "stop0";
    final String stopId1 = "stop1";
    PtSituationElement ptSituation = createPtSituationElement(
      situationNumber,
      ZonedDateTime.parse("2014-01-01T00:00:00+01:00"),
      ZonedDateTime.parse("2014-01-01T23:59:59+01:00"),
      createAffectsLineWithExternallyDefinedStopPoints(routeId, stopId0, stopId1)
    );

    final ServiceDelivery serviceDelivery = createServiceDelivery(ptSituation);
    alertsUpdateHandler.update(
      serviceDelivery,
      UpdateIncrementality.DIFFERENTIAL,
      realTimeUpdateContext
    );

    assertFalse(transitAlertService().getAllAlerts().isEmpty());

    assertSeparateLineAndStopAlerts(situationNumber, routeId, stopId0, stopId1);
  }

  @Test
  public void testSiriSxUpdateForLineAndStopAndDirection() {
    var routeId = "route0";
    var stopId0 = "stop0";
    var stopId1 = "stop1";
    var situationNumber1 = "TST:SituationNumber:1";
    var situationNumber2 = "TST:SituationNumber:2";

    var outbound = createServiceDelivery(
      createPtSituationElement(
        situationNumber1,
        ZonedDateTime.parse("2014-01-01T00:00:00+01:00"),
        ZonedDateTime.parse("2014-01-01T23:59:59+01:00"),
        createAffectsLineAndDirection(routeId, List.of("OUTBOUND"), stopId0, stopId1)
      )
    );
    var inbound = createServiceDelivery(
      createPtSituationElement(
        situationNumber2,
        ZonedDateTime.parse("2014-01-01T00:00:00+01:00"),
        ZonedDateTime.parse("2014-01-01T23:59:59+01:00"),
        createAffectsLineAndDirection(routeId, List.of("INBOUND"), stopId0, stopId1)
      )
    );

    alertsUpdateHandler.update(outbound, UpdateIncrementality.DIFFERENTIAL, realTimeUpdateContext);
    alertsUpdateHandler.update(inbound, UpdateIncrementality.DIFFERENTIAL, realTimeUpdateContext);

    // Line and stop-alerts should result in several TransitAlerts. One for each routeId/stop combination
    var feedRouteId = new FeedScopedId(FEED_ID, routeId);
    var feedStop_0_id = new FeedScopedId(FEED_ID, stopId0);
    var feedStop_1_id = new FeedScopedId(FEED_ID, stopId1);

    var alerts = transitAlertService().getStopAndRouteAlerts(
      feedStop_0_id,
      feedRouteId,
      Set.of(),
      Direction.OUTBOUND
    );
    assertEquals(1, alerts.size());

    var alert = alerts.iterator().next();
    assertEquals(situationNumber1, alert.getId().getId());
    assertThat(alert.entities()).containsExactly(
      new EntitySelector.StopAndRoute(
        feedStop_0_id,
        feedRouteId,
        Set.of(StopCondition.START_POINT, StopCondition.DESTINATION),
        List.of(Direction.OUTBOUND)
      ),
      new EntitySelector.StopAndRoute(
        feedStop_1_id,
        feedRouteId,
        Set.of(StopCondition.START_POINT, StopCondition.DESTINATION),
        List.of(Direction.OUTBOUND)
      )
    );
  }

  /// For backwards compatability reasons we ignore directions that we don't recognize
  @Test
  public void testSiriSxUpdateForLineAndStopAndUnknownDirection() {
    var routeId = "route0";
    var stopId0 = "stop0";
    var stopId1 = "stop1";
    var situationNumber1 = "TST:SituationNumber:1";

    var unknown = createServiceDelivery(
      createPtSituationElement(
        situationNumber1,
        ZonedDateTime.parse("2014-01-01T00:00:00+01:00"),
        ZonedDateTime.parse("2014-01-01T23:59:59+01:00"),
        createAffectsLineAndDirection(routeId, List.of("SomeUnknownString"), stopId0, stopId1)
      )
    );

    alertsUpdateHandler.update(unknown, UpdateIncrementality.DIFFERENTIAL, realTimeUpdateContext);

    var feedRouteId = new FeedScopedId(FEED_ID, routeId);
    var feedStop_0_id = new FeedScopedId(FEED_ID, stopId0);
    var feedStop_1_id = new FeedScopedId(FEED_ID, stopId1);

    var alerts = transitAlertService().getStopAndRouteAlerts(
      feedStop_0_id,
      feedRouteId,
      Set.of(),
      Direction.OUTBOUND
    );
    assertEquals(1, alerts.size());

    var alert = alerts.iterator().next();
    assertEquals(situationNumber1, alert.getId().getId());
    assertThat(alert.entities()).containsExactly(
      new EntitySelector.StopAndRoute(
        feedStop_0_id,
        feedRouteId,
        Set.of(StopCondition.START_POINT, StopCondition.DESTINATION),
        null
      ),
      new EntitySelector.StopAndRoute(
        feedStop_1_id,
        feedRouteId,
        Set.of(StopCondition.START_POINT, StopCondition.DESTINATION),
        null
      )
    );
  }

  @ParameterizedTest
  @CsvSource({
    "0, OUTBOUND",
    "1, INBOUND",
    "OUTBOUND, OUTBOUND",
    "inbound, INBOUND",
    "Clockwise, CLOCKWISE",
    "ANTICLOCKWISE, ANTICLOCKWISE",
  })
  void testSiriSxUpdateForLineAndDirection(String directionRef, Direction expected) {
    var routeId = new FeedScopedId(FEED_ID, "route0");
    var situationNumber = "TST:SituationNumber:1";
    var delivery = createServiceDelivery(
      createPtSituationElement(
        situationNumber,
        ZonedDateTime.parse("2014-01-01T00:00:00+01:00"),
        ZonedDateTime.parse("2014-01-01T23:59:59+01:00"),
        createAffectsLineAndDirection(routeId.getId(), List.of(directionRef))
      )
    );

    alertsUpdateHandler.update(delivery, UpdateIncrementality.DIFFERENTIAL, realTimeUpdateContext);

    var alert = transitAlertService().getAllAlerts().iterator().next();
    assertEquals(situationNumber, alert.getId().getId());
    assertThat(alert.entities()).containsExactly(
      new EntitySelector.DirectionAndRoute(routeId, expected)
    );
  }

  @Test
  public void testSiriSxUpdateForLineAndUnknownDirection() {
    var registry = new SimpleMeterRegistry();
    Metrics.globalRegistry.add(registry);
    try {
      OTPFeature.ActuatorAPI.testOn(() ->
        alertsUpdateHandler.update(
          createServiceDelivery(
            createPtSituationElement(
              "TST:SituationNumber:1",
              ZonedDateTime.parse("2014-01-01T00:00:00+01:00"),
              ZonedDateTime.parse("2014-01-01T23:59:59+01:00"),
              createAffectsLineAndDirection("route0", List.of("2"))
            )
          ),
          UpdateIncrementality.DIFFERENTIAL,
          realTimeUpdateContext
        )
      );

      var alert = transitAlertService().getAllAlerts().iterator().next();
      assertThat(alert.entities()).containsExactly(
        new EntitySelector.Route(new FeedScopedId(FEED_ID, "route0"))
      );
      var counter = registry
        .get(SiriSXMetrics.UNMAPPED_DIRECTION_REF)
        .tag("feedId", FEED_ID)
        .counter();
      assertEquals(1.0, counter.count());
    } finally {
      Metrics.globalRegistry.remove(registry);
    }
  }

  @Test
  public void testSiriSxWithUnboundedEndValidity() {
    assertTrue(transitAlertService().getAllAlerts().isEmpty());

    final String situationNumber = "TST:SituationNumber:1234";
    final String stopId0 = "stop0";

    PtSituationElement ptSituation = createPtSituationElement(
      situationNumber,
      null,
      null,
      createAffectsStop(new ArrayList<>(), stopId0)
    );

    // Add period with start- and endtime
    HalfOpenTimestampOutputRangeStructure period_1 = new HalfOpenTimestampOutputRangeStructure();
    period_1.setStartTime(ZonedDateTime.parse("2020-01-01T10:00:00+01:00"));
    period_1.setEndTime(ZonedDateTime.parse("2020-02-01T11:00:00+01:00"));
    ptSituation.getValidityPeriods().add(period_1);

    // Add period with start-, but NO endtime - i.e. an unbounded end
    HalfOpenTimestampOutputRangeStructure period_2 = new HalfOpenTimestampOutputRangeStructure();
    period_2.setStartTime(ZonedDateTime.parse("2020-02-02T10:00:00+01:00"));
    period_2.setEndTime(null);
    ptSituation.getValidityPeriods().add(period_2);

    final ServiceDelivery serviceDelivery = createServiceDelivery(ptSituation);
    alertsUpdateHandler.update(
      serviceDelivery,
      UpdateIncrementality.DIFFERENTIAL,
      realTimeUpdateContext
    );

    assertFalse(transitAlertService().getAllAlerts().isEmpty());

    final FeedScopedId stopId = new FeedScopedId(FEED_ID, stopId0);

    Collection<TransitAlert> tripPatches = transitAlertService().getStopAlerts(stopId);

    assertNotNull(tripPatches);
    assertEquals(1, tripPatches.size());
    TransitAlert transitAlert = tripPatches.iterator().next();
    assertEquals(situationNumber, transitAlert.getId().getId());

    assertNotNull(transitAlert.getEffectiveStartDate());

    assertEquals(period_1.getStartTime().toInstant(), transitAlert.getEffectiveStartDate());

    assertNull(transitAlert.getEffectiveEndDate());
  }

  @Test
  public void testSiriSxUpdateForLineAndExternallyDefinedStopPlace() {
    final String routeId = "route0";

    assertTrue(transitAlertService().getAllAlerts().isEmpty());

    final String situationNumber = "TST:SituationNumber:1234";
    final String stopId0 = "stop0";
    final String stopId1 = "stop1";
    PtSituationElement ptSituation = createPtSituationElement(
      situationNumber,
      ZonedDateTime.parse("2014-01-01T00:00:00+01:00"),
      ZonedDateTime.parse("2014-01-01T23:59:59+01:00"),
      createAffectsLineWithExternallyDefinedStopPlaces(routeId, stopId0, stopId1)
    );

    final ServiceDelivery serviceDelivery = createServiceDelivery(ptSituation);
    alertsUpdateHandler.update(
      serviceDelivery,
      UpdateIncrementality.DIFFERENTIAL,
      realTimeUpdateContext
    );

    assertFalse(transitAlertService().getAllAlerts().isEmpty());
    assertSeparateLineAndStopAlerts(situationNumber, routeId, stopId0, stopId1);
  }

  @Test
  public void testSiriSxUpdateForUnknownEntity() {
    assertTrue(transitAlertService().getAllAlerts().isEmpty());

    final String situationNumber = "TST:SituationNumber:1234";
    PtSituationElement ptSituation = createPtSituationElement(
      situationNumber,
      ZonedDateTime.parse("2014-01-01T00:00:00+01:00"),
      ZonedDateTime.parse("2014-01-01T23:59:59+01:00"),
      null
    );

    final ServiceDelivery serviceDelivery = createServiceDelivery(ptSituation);
    alertsUpdateHandler.update(
      serviceDelivery,
      UpdateIncrementality.DIFFERENTIAL,
      realTimeUpdateContext
    );

    Collection<TransitAlert> alerts = transitAlertService().getAllAlerts();
    assertEquals(1, alerts.size());
    TransitAlert transitAlert = alerts.iterator().next();
    assertTrue(containsOnlyEntitiesOfClass(transitAlert, EntitySelector.Unknown.class));
  }

  private PtSituationElement createPtSituationElement(
    String situationNumber,
    @Nullable ZonedDateTime startTime,
    @Nullable ZonedDateTime endTime,
    AffectsScopeStructure affects
  ) {
    PtSituationElement element = new PtSituationElement();
    element.setCreationTime(ZonedDateTime.now());
    element.setProgress(WorkflowStatusEnumeration.OPEN);
    if (startTime != null || endTime != null) {
      HalfOpenTimestampOutputRangeStructure period = new HalfOpenTimestampOutputRangeStructure();

      if (startTime != null) {
        period.setStartTime(startTime);
      }

      if (endTime != null) {
        period.setEndTime(endTime);
      }
      element.getValidityPeriods().add(period);
    }

    SituationNumber sn = new SituationNumber();
    sn.setValue(situationNumber);
    element.setSituationNumber(sn);

    element.setAffects(affects);

    element.getDescriptions().add(createDefaultedTextStructure("description"));
    element.getSummaries().add(createDefaultedTextStructure("summary"));

    return element;
  }

  private AffectsScopeStructure createAffectsStop(
    List<RoutePointTypeEnumeration> stopConditions,
    String... stopIds
  ) {
    AffectsScopeStructure affects = new AffectsScopeStructure();

    AffectsScopeStructure.StopPoints stopPoints = new AffectsScopeStructure.StopPoints();

    for (String stopId : stopIds) {
      StopPointRefStructure stopPointRef = new StopPointRefStructure();
      stopPointRef.setValue(stopId);
      AffectedStopPointStructure affectedStopPoint = new AffectedStopPointStructure();
      affectedStopPoint.setStopPointRef(stopPointRef);
      affectedStopPoint.getStopConditions().addAll(stopConditions);
      stopPoints.getAffectedStopPoints().add(affectedStopPoint);
    }

    affects.setStopPoints(stopPoints);

    return affects;
  }

  private DefaultedTextStructure createDefaultedTextStructure(String value) {
    DefaultedTextStructure textStructure = new DefaultedTextStructure();
    textStructure.setValue(value);
    return textStructure;
  }

  private ServiceDelivery createServiceDelivery(PtSituationElement situationElement) {
    return createServiceDelivery(List.of(situationElement));
  }

  private boolean containsOnlyEntitiesOfClass(TransitAlert transitAlert, Class<?> cls) {
    long totalEntityCount = transitAlert.entities().size();
    long clsEntityCount = transitAlert.entities().stream().filter(cls::isInstance).count();
    return clsEntityCount > 0 && clsEntityCount == totalEntityCount;
  }

  private boolean matchesEntity(TransitAlert transitAlert, FeedScopedId feedScopedEntityId) {
    boolean foundMatch = false;
    for (EntitySelector entity : transitAlert.entities()) {
      if (!foundMatch) {
        if (entity instanceof EntitySelector.Stop entitySelector) {
          foundMatch = entitySelector.stopId().equals(feedScopedEntityId);
        } else if (entity instanceof EntitySelector.Trip entitySelector) {
          foundMatch = entitySelector.tripId().equals(feedScopedEntityId);
        } else if (entity instanceof EntitySelector.Route entitySelector) {
          foundMatch = entitySelector.routeId().equals(feedScopedEntityId);
        }
      }
    }
    return foundMatch;
  }

  private ServiceDelivery createServiceDelivery(List<PtSituationElement> situationElement) {
    ServiceDelivery delivery = new ServiceDelivery();
    SituationExchangeDeliveryStructure sxDeliveries = new SituationExchangeDeliveryStructure();
    SituationExchangeDeliveryStructure.Situations situations =
      new SituationExchangeDeliveryStructure.Situations();
    situations.getPtSituationElements().addAll(situationElement);
    sxDeliveries.setSituations(situations);
    delivery.getSituationExchangeDeliveries().add(sxDeliveries);

    return delivery;
  }

  private void assertValidity(
    String label,
    TransitAlert transitAlert,
    ZonedDateTime startTimePeriod_1,
    ZonedDateTime endTimePeriod_1
  ) {
    // TimePeriod ends BEFORE first validityPeriod starts
    assertFalse(
      transitAlert.isActiveDuring(
        TimePeriod.of(
          startTimePeriod_1.toInstant().minusSeconds(200),
          startTimePeriod_1.toInstant().minusSeconds(100)
        )
      ),
      "TimePeriod ends BEFORE first validityPeriod starts: " + label
    );

    // TimePeriod ends AFTER first validityPeriod starts, BEFORE it ends
    assertTrue(
      transitAlert.isActiveDuring(
        TimePeriod.of(
          startTimePeriod_1.toInstant().minusSeconds(1000),
          endTimePeriod_1.toInstant().minusSeconds(100)
        )
      ),
      "TimePeriod ends AFTER first validityPeriod starts, BEFORE it ends: " + label
    );

    // TimePeriod starts AFTER first validityPeriod starts, BEFORE it ends
    assertTrue(
      transitAlert.isActiveDuring(
        TimePeriod.of(
          startTimePeriod_1.toInstant().plusSeconds(100),
          endTimePeriod_1.toInstant().minusSeconds(100)
        )
      ),
      "TimePeriod starts AFTER first validityPeriod starts, BEFORE it ends: " + label
    );

    // TimePeriod starts AFTER first validityPeriod starts, ends AFTER it ends
    assertTrue(
      transitAlert.isActiveDuring(
        TimePeriod.of(
          startTimePeriod_1.toInstant().plusSeconds(100),
          endTimePeriod_1.toInstant().plusSeconds(100)
        )
      ),
      "TimePeriod starts AFTER first validityPeriod starts, ends AFTER it ends: " + label
    );

    // TimePeriod starts AFTER first validityPeriod ends
    assertFalse(
      transitAlert.isActiveDuring(
        TimePeriod.of(
          endTimePeriod_1.toInstant().plusSeconds(100),
          endTimePeriod_1.toInstant().plusSeconds(200)
        )
      ),
      "TimePeriod starts AFTER first validityPeriod ends: " + label
    );
  }

  private AffectsScopeStructure createAffectsFramedVehicleJourney(
    String datedVehicleJourney,
    @Nullable String dataFrameValue,
    String... stopIds
  ) {
    AffectsScopeStructure affects = new AffectsScopeStructure();
    AffectsScopeStructure.VehicleJourneys vehicleJourneys =
      new AffectsScopeStructure.VehicleJourneys();
    AffectedVehicleJourneyStructure affectedVehicleJourney = new AffectedVehicleJourneyStructure();
    FramedVehicleJourneyRefStructure framedVehicleJourneyRef =
      new FramedVehicleJourneyRefStructure();
    framedVehicleJourneyRef.setDatedVehicleJourneyRef(datedVehicleJourney);
    if (dataFrameValue != null) {
      DataFrameRefStructure dataFrameRef = new DataFrameRefStructure();
      dataFrameRef.setValue(dataFrameValue);
      framedVehicleJourneyRef.setDataFrameRef(dataFrameRef);
    }
    affectedVehicleJourney.setFramedVehicleJourneyRef(framedVehicleJourneyRef);

    if (stopIds.length > 0) {
      AffectedRouteStructure affectedRoute = new AffectedRouteStructure();
      AffectedRouteStructure.StopPoints stopPoints = createAffectedStopPoints(stopIds);
      affectedRoute.setStopPoints(stopPoints);
      affectedVehicleJourney.getRoutes().add(affectedRoute);
    }

    vehicleJourneys.getAffectedVehicleJourneies().add(affectedVehicleJourney);
    affects.setVehicleJourneys(vehicleJourneys);

    return affects;
  }

  private AffectedRouteStructure.StopPoints createAffectedStopPoints(String... stopIds) {
    AffectedRouteStructure.StopPoints stopPoints = new AffectedRouteStructure.StopPoints();
    for (String stopId : stopIds) {
      AffectedStopPointStructure affectedStopPoint = new AffectedStopPointStructure();
      StopPointRefStructure stopPointRef = new StopPointRefStructure();
      stopPointRef.setValue(stopId);
      affectedStopPoint.setStopPointRef(stopPointRef);
      stopPoints.getAffectedStopPointsAndLinkProjectionToNextStopPoints().add(affectedStopPoint);
    }
    return stopPoints;
  }

  private AffectsScopeStructure createAffectsVehicleJourney(
    String vehicleJourneyRef,
    ZonedDateTime originAimedDepartureTime,
    String... stopIds
  ) {
    AffectsScopeStructure affects = new AffectsScopeStructure();
    AffectsScopeStructure.VehicleJourneys vehicleJourneys =
      new AffectsScopeStructure.VehicleJourneys();
    AffectedVehicleJourneyStructure affectedVehicleJourney = new AffectedVehicleJourneyStructure();

    VehicleJourneyRef vehicleJourney = new VehicleJourneyRef();
    vehicleJourney.setValue(vehicleJourneyRef);
    affectedVehicleJourney.getVehicleJourneyReves().add(vehicleJourney);
    affectedVehicleJourney.setOriginAimedDepartureTime(originAimedDepartureTime);

    if (stopIds.length > 0) {
      AffectedRouteStructure affectedRoute = new AffectedRouteStructure();
      AffectedRouteStructure.StopPoints stopPoints = createAffectedStopPoints(stopIds);
      affectedRoute.setStopPoints(stopPoints);
      affectedVehicleJourney.getRoutes().add(affectedRoute);
    }

    vehicleJourneys.getAffectedVehicleJourneies().add(affectedVehicleJourney);
    affects.setVehicleJourneys(vehicleJourneys);

    return affects;
  }

  private AffectsScopeStructure createAffectsDatedVehicleJourney(
    String datedVehicleJourneyRef,
    String... stopIds
  ) {
    AffectsScopeStructure affects = new AffectsScopeStructure();
    AffectsScopeStructure.VehicleJourneys vehicleJourneys =
      new AffectsScopeStructure.VehicleJourneys();
    AffectedVehicleJourneyStructure affectedVehicleJourney = new AffectedVehicleJourneyStructure();

    DatedVehicleJourneyRef datedVehicleJourney = new DatedVehicleJourneyRef();
    datedVehicleJourney.setValue(datedVehicleJourneyRef);
    affectedVehicleJourney.getDatedVehicleJourneyReves().add(datedVehicleJourney);

    if (stopIds.length > 0) {
      AffectedRouteStructure affectedRoute = new AffectedRouteStructure();
      AffectedRouteStructure.StopPoints stopPoints = createAffectedStopPoints(stopIds);
      affectedRoute.setStopPoints(stopPoints);
      affectedVehicleJourney.getRoutes().add(affectedRoute);
    }

    vehicleJourneys.getAffectedVehicleJourneies().add(affectedVehicleJourney);
    affects.setVehicleJourneys(vehicleJourneys);

    return affects;
  }

  private boolean matchesEntity(
    TransitAlert transitAlert,
    FeedScopedId stopId,
    FeedScopedId routeOrTripId
  ) {
    return matchesEntity(transitAlert, stopId, routeOrTripId, null);
  }

  private boolean matchesEntity(
    TransitAlert transitAlert,
    FeedScopedId stopId,
    FeedScopedId routeOrTripId,
    @Nullable LocalDate serviceDate
  ) {
    boolean foundMatch = false;
    for (EntitySelector entity : transitAlert.entities()) {
      if (!foundMatch) {
        if (entity.key() instanceof EntityKey.StopAndRoute stopAndRoute) {
          foundMatch = stopAndRoute.equals(new EntityKey.StopAndRoute(stopId, routeOrTripId));
        } else if (entity instanceof EntitySelector.StopAndTrip stopAndTrip) {
          foundMatch =
            stopAndTrip.key().equals(new EntityKey.StopAndTrip(stopId, routeOrTripId)) &&
            stopAndTrip.serviceDate().equals(serviceDate);
        }
      }
    }
    return foundMatch;
  }

  private AffectsScopeStructure createAffectsLine(String line, String... stopIds) {
    return createAffectsLineAndDirection(line, List.of(), stopIds);
  }

  private AffectsScopeStructure createAffectsLineAndDirection(
    String line,
    List<String> directions,
    String... stopIds
  ) {
    AffectsScopeStructure affects = new AffectsScopeStructure();

    AffectsScopeStructure.Networks networks = new AffectsScopeStructure.Networks();
    AffectsScopeStructure.Networks.AffectedNetwork affectedNetwork =
      new AffectsScopeStructure.Networks.AffectedNetwork();
    AffectedLineStructure affectedLine = new AffectedLineStructure();
    LineRef lineRef = new LineRef();
    lineRef.setValue(line);
    affectedLine.setLineRef(lineRef);
    affectedNetwork.getAffectedLines().add(affectedLine);

    if (stopIds.length > 0) {
      AffectedLineStructure.Routes routes = new AffectedLineStructure.Routes();
      AffectedRouteStructure affectedRoute = new AffectedRouteStructure();

      AffectedRouteStructure.StopPoints stopPoints = createAffectedStopPoints(stopIds);

      affectedRoute.setStopPoints(stopPoints);
      routes.getAffectedRoutes().add(affectedRoute);
      affectedLine.setRoutes(routes);
    }

    for (String direction : directions) {
      var directionRef = new DirectionRefStructure();
      directionRef.setValue(direction);
      var directionStructure = new DirectionStructure();
      directionStructure.setDirectionRef(directionRef);
      affectedLine.getDirections().add(directionStructure);
    }

    networks.getAffectedNetworks().add(affectedNetwork);
    affects.setNetworks(networks);

    return affects;
  }

  private void assertLineAndStopAlerts(
    String situationNumber,
    String routeId,
    String stopId0,
    String stopId1
  ) {
    /*
     * Line and stop-alerts should result in several TransitAlertes. One for each routeId/stop combination
     */

    final FeedScopedId feedRouteId = new FeedScopedId(FEED_ID, routeId);
    final FeedScopedId feedStop_0_id = new FeedScopedId(FEED_ID, stopId0);
    Collection<TransitAlert> tripPatches = transitAlertService().getStopAndRouteAlerts(
      feedStop_0_id,
      feedRouteId
    );

    assertNotNull(tripPatches);
    assertEquals(1, tripPatches.size());
    TransitAlert transitAlert = tripPatches.iterator().next();

    assertEquals(situationNumber, transitAlert.getId().getId());

    assertTrue(containsOnlyEntitiesOfClass(transitAlert, EntitySelector.StopAndRoute.class));
    assertTrue(matchesEntity(transitAlert, feedStop_0_id, feedRouteId));

    final FeedScopedId feedStop_1_id = new FeedScopedId(FEED_ID, stopId1);
    tripPatches = transitAlertService().getStopAndRouteAlerts(feedStop_1_id, feedRouteId);

    assertNotNull(tripPatches);
    assertEquals(1, tripPatches.size());
    transitAlert = tripPatches.iterator().next();

    assertEquals(situationNumber, transitAlert.getId().getId());

    assertTrue(containsOnlyEntitiesOfClass(transitAlert, EntitySelector.StopAndRoute.class));
    assertTrue(matchesEntity(transitAlert, feedStop_1_id, feedRouteId));
  }

  private AffectsScopeStructure createAffectsLineWithExternallyDefinedStopPoints(
    String line,
    String... stopIds
  ) {
    AffectsScopeStructure affects = new AffectsScopeStructure();

    AffectsScopeStructure.Networks networks = new AffectsScopeStructure.Networks();
    AffectsScopeStructure.Networks.AffectedNetwork affectedNetwork =
      new AffectsScopeStructure.Networks.AffectedNetwork();
    AffectedLineStructure affectedLine = new AffectedLineStructure();
    LineRef lineRef = new LineRef();
    lineRef.setValue(line);
    affectedLine.setLineRef(lineRef);
    affectedNetwork.getAffectedLines().add(affectedLine);

    networks.getAffectedNetworks().add(affectedNetwork);
    affects.setNetworks(networks);
    if (stopIds.length > 0) {
      AffectsScopeStructure.StopPoints stopPoints = new AffectsScopeStructure.StopPoints();
      for (String stopId : stopIds) {
        AffectedStopPointStructure affectedStopPoint = new AffectedStopPointStructure();
        StopPointRefStructure stopPointRef = new StopPointRefStructure();
        stopPointRef.setValue(stopId);
        affectedStopPoint.setStopPointRef(stopPointRef);
        stopPoints.getAffectedStopPoints().add(affectedStopPoint);
      }
      affects.setStopPoints(stopPoints);
    }

    return affects;
  }

  private void assertSeparateLineAndStopAlerts(
    String situationNumber,
    String routeId,
    String stopId0,
    String stopId1
  ) {
    /*
     * Line and external stop-alerts should result in several AlertPatches. One for each routeId AND for each stop
     */

    final FeedScopedId feedRouteId = new FeedScopedId(FEED_ID, routeId);
    Collection<TransitAlert> tripPatches = transitAlertService().getRouteAlerts(feedRouteId);

    assertNotNull(tripPatches);
    assertEquals(1, tripPatches.size());
    TransitAlert transitAlert = tripPatches.iterator().next();
    assertEquals(situationNumber, transitAlert.getId().getId());
    assertTrue(matchesEntity(transitAlert, feedRouteId));

    FeedScopedId feedStopId = new FeedScopedId(FEED_ID, stopId0);
    tripPatches = transitAlertService().getStopAlerts(feedStopId);

    assertNotNull(tripPatches);
    assertEquals(1, tripPatches.size());
    transitAlert = tripPatches.iterator().next();
    assertEquals(situationNumber, transitAlert.getId().getId());
    assertTrue(matchesEntity(transitAlert, feedStopId));

    feedStopId = new FeedScopedId(FEED_ID, stopId1);
    tripPatches = transitAlertService().getStopAlerts(feedStopId);

    assertNotNull(tripPatches);
    assertEquals(1, tripPatches.size());
    transitAlert = tripPatches.iterator().next();
    assertEquals(situationNumber, transitAlert.getId().getId());
    assertTrue(matchesEntity(transitAlert, feedStopId));
  }

  private AffectsScopeStructure createAffectsLineWithExternallyDefinedStopPlaces(
    String line,
    String... stopIds
  ) {
    AffectsScopeStructure affects = new AffectsScopeStructure();

    AffectsScopeStructure.Networks networks = new AffectsScopeStructure.Networks();
    AffectsScopeStructure.Networks.AffectedNetwork affectedNetwork =
      new AffectsScopeStructure.Networks.AffectedNetwork();
    AffectedLineStructure affectedLine = new AffectedLineStructure();
    LineRef lineRef = new LineRef();
    lineRef.setValue(line);
    affectedLine.setLineRef(lineRef);
    affectedNetwork.getAffectedLines().add(affectedLine);

    networks.getAffectedNetworks().add(affectedNetwork);
    affects.setNetworks(networks);
    if (stopIds.length > 0) {
      AffectsScopeStructure.StopPlaces stopPlaces = new AffectsScopeStructure.StopPlaces();
      for (String stopId : stopIds) {
        AffectedStopPlaceStructure affectedStopPlaceStructure = new AffectedStopPlaceStructure();
        StopPlaceRef stopPlaceRef = new StopPlaceRef();
        stopPlaceRef.setValue(stopId);
        affectedStopPlaceStructure.setStopPlaceRef(stopPlaceRef);
        stopPlaces.getAffectedStopPlaces().add(affectedStopPlaceStructure);
      }
      affects.setStopPlaces(stopPlaces);
    }

    return affects;
  }
}
