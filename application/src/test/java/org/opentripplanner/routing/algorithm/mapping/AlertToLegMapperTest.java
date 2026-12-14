package org.opentripplanner.routing.algorithm.mapping;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.opentripplanner.core.model.id.FeedScopedIdForTestFactory.id;

import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.opentripplanner.core.model.deduplicator.DeduplicatorService;
import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.core.model.time.TimePeriod;
import org.opentripplanner.model.plan.TransitLeg;
import org.opentripplanner.model.plan.leg.ScheduledTransitLegBuilder;
import org.opentripplanner.routing.alertpatch.AlertCalendar;
import org.opentripplanner.routing.alertpatch.EntitySelector;
import org.opentripplanner.routing.alertpatch.TransitAlert;
import org.opentripplanner.routing.impl.TransitAlertServiceImpl;
import org.opentripplanner.service.shape.model.TripShapeFactory;
import org.opentripplanner.transit.model.TransitTestEnvironment;
import org.opentripplanner.transit.model.TransitTestEnvironmentBuilder;
import org.opentripplanner.transit.model.TripInput;
import org.opentripplanner.transit.model.network.Route;
import org.opentripplanner.transit.model.site.RegularStop;
import org.opentripplanner.transit.model.site.Station;
import org.opentripplanner.transit.model.timetable.Direction;
import org.opentripplanner.utils.time.ServiceDateUtils;

class AlertToLegMapperTest {

  private static final TransitTestEnvironmentBuilder ENV_BUILDER = TransitTestEnvironment.of();
  private static final RegularStop STOP_A = ENV_BUILDER.stop("A");
  private static final RegularStop STOP_B = ENV_BUILDER.stop("B");
  private static final Station STATION = ENV_BUILDER.station("S");
  private static final RegularStop PLATFORM_1 = ENV_BUILDER.stopAtStation("P1", "S");
  private static final RegularStop PLATFORM_2 = ENV_BUILDER.stopAtStation("P2", "S");
  private static final Route ROUTE = ENV_BUILDER.route("R");

  private static final String OUTBOUND_TRIP = "outbound";
  private static final String INBOUND_TRIP = "inbound";
  private static final String STATION_TRIP = "station";

  private static final TransitTestEnvironment ENV = ENV_BUILDER.addTrip(
    TripInput.of(OUTBOUND_TRIP).withRoute(ROUTE).addStop(STOP_A, "10:00").addStop(STOP_B, "10:10"),
    trip -> trip.withDirection(Direction.OUTBOUND)
  )
    .addTrip(
      TripInput.of(INBOUND_TRIP).withRoute(ROUTE).addStop(STOP_B, "11:00").addStop(STOP_A, "11:10"),
      trip -> trip.withDirection(Direction.INBOUND)
    )
    .addTrip(
      TripInput.of(STATION_TRIP)
        .withRoute(ROUTE)
        .addStop(PLATFORM_1, "12:00")
        .addStop(STOP_B, "12:10")
    )
    .build();

  private static Stream<EntitySelector> outboundRouteSelectors() {
    return Stream.of(
      new EntitySelector.DirectionAndRoute(ROUTE.getId(), Direction.OUTBOUND),
      new EntitySelector.StopAndRoute(
        STOP_A.getId(),
        ROUTE.getId(),
        Set.of(),
        List.of(Direction.OUTBOUND)
      )
    );
  }

  @ParameterizedTest
  @MethodSource("outboundRouteSelectors")
  void addsAlertForRouteInDirectionOfTrip(EntitySelector selector) {
    var alert = alwaysActiveAlert(selector);
    var subject = mapper(alert);

    var leg = subject.decorateWithAlerts(leg(OUTBOUND_TRIP), true);

    assertEquals(Set.of(alert), leg.listTransitAlerts());
  }

  @ParameterizedTest
  @MethodSource("outboundRouteSelectors")
  void ignoresAlertForRouteInOtherDirection(EntitySelector selector) {
    var subject = mapper(alwaysActiveAlert(selector));

    var leg = subject.decorateWithAlerts(leg(INBOUND_TRIP), true);

    assertEquals(Set.of(), leg.listTransitAlerts());
  }

  @Test
  void ignoresAlertForRouteInDirectionWhenNotActiveDuringLeg() {
    var leg = leg(OUTBOUND_TRIP);
    var afterLeg = leg.endTime().plusMinutes(1).toInstant();
    var alert = TransitAlert.of(id("alert"))
      .addEntity(new EntitySelector.DirectionAndRoute(ROUTE.getId(), Direction.OUTBOUND))
      .withCalendar(AlertCalendar.of(TimePeriod.of(afterLeg, afterLeg.plusSeconds(3600))))
      .build();
    var subject = mapper(alert);

    var decorated = subject.decorateWithAlerts(leg, true);

    assertEquals(Set.of(), decorated.listTransitAlerts());
  }

  private static Stream<EntitySelector> stationSelectors() {
    return stopSelectors(STATION.getId());
  }

  @ParameterizedTest
  @MethodSource("stationSelectors")
  void addsAlertForParentStationOfBoardingStop(EntitySelector selector) {
    var alert = alwaysActiveAlert(selector);
    var subject = mapper(alert);

    var leg = subject.decorateWithAlerts(leg(STATION_TRIP), true);

    assertEquals(Set.of(alert), leg.listTransitAlerts());
  }

  private static Stream<EntitySelector> siblingPlatformSelectors() {
    return stopSelectors(PLATFORM_2.getId());
  }

  @ParameterizedTest
  @MethodSource("siblingPlatformSelectors")
  void ignoresAlertForSiblingPlatformOfBoardingStop(EntitySelector selector) {
    var subject = mapper(alwaysActiveAlert(selector));

    var leg = subject.decorateWithAlerts(leg(STATION_TRIP), true);

    assertEquals(Set.of(), leg.listTransitAlerts());
  }

  /**
   * The stop, stop-and-route and stop-and-trip selectors for the given stop, matching the route
   * and trip of {@link #STATION_TRIP}.
   */
  private static Stream<EntitySelector> stopSelectors(FeedScopedId stopId) {
    return Stream.of(
      new EntitySelector.Stop(stopId),
      new EntitySelector.StopAndRoute(stopId, ROUTE.getId()),
      new EntitySelector.StopAndTrip(stopId, id(STATION_TRIP))
    );
  }

  private static TransitAlert alwaysActiveAlert(EntitySelector selector) {
    return TransitAlert.of(id("alert"))
      .addEntity(selector)
      .withCalendar(AlertCalendar.ofAlwaysActive())
      .build();
  }

  private static AlertToLegMapper mapper(TransitAlert alert) {
    var transitAlertService = new TransitAlertServiceImpl();
    transitAlertService.setAlerts(List.of(alert));
    return new AlertToLegMapper(transitAlertService, station -> null);
  }

  /**
   * A leg from the first to the last stop of the given trip.
   */
  private static TransitLeg leg(String tripId) {
    var tripData = ENV.tripData(tripId);
    var pattern = tripData.tripPattern();
    var tripTimes = tripData.scheduledTripTimes();
    int alightPos = pattern.numberOfStops() - 1;
    var serviceDate = ENV.defaultServiceDate();
    var zoneId = ENV.timeZone();
    return new ScheduledTransitLegBuilder()
      .withTripTimes(tripTimes)
      .withTripPattern(pattern)
      .withTripShape(
        TripShapeFactory.straightLines(pattern.getStopPattern(), DeduplicatorService.NOOP)
      )
      .withBoardStopIndexInPattern(0)
      .withAlightStopIndexInPattern(alightPos)
      .withStartTime(
        ServiceDateUtils.toZonedDateTime(serviceDate, zoneId, tripTimes.getDepartureTime(0))
      )
      .withEndTime(
        ServiceDateUtils.toZonedDateTime(serviceDate, zoneId, tripTimes.getArrivalTime(alightPos))
      )
      .withServiceDate(serviceDate)
      .withZoneId(zoneId)
      .build();
  }
}
