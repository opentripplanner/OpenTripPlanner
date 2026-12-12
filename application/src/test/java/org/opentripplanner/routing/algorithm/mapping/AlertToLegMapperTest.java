package org.opentripplanner.routing.algorithm.mapping;

import static com.google.common.truth.Truth.assertThat;
import static org.opentripplanner.core.model.id.FeedScopedIdForTestFactory.id;

import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.opentripplanner.core.model.deduplicator.DeduplicatorService;
import org.opentripplanner.core.model.time.TimePeriod;
import org.opentripplanner.model.plan.leg.ScheduledTransitLeg;
import org.opentripplanner.routing.alertpatch.AlertCalendar;
import org.opentripplanner.routing.alertpatch.EntitySelector;
import org.opentripplanner.routing.alertpatch.TransitAlert;
import org.opentripplanner.routing.impl.TransitAlertServiceImpl;
import org.opentripplanner.service.shape.model.TripShapeFactory;
import org.opentripplanner.transit.model._data.TransitRepositoryForTest;
import org.opentripplanner.transit.model.network.Route;
import org.opentripplanner.transit.model.timetable.Direction;
import org.opentripplanner.transit.model.timetable.ScheduledTripTimes;

class AlertToLegMapperTest {

  private static final ZonedDateTime START = ZonedDateTime.of(
    2026,
    1,
    1,
    13,
    0,
    0,
    0,
    ZoneOffset.UTC
  );
  private static final ZonedDateTime END = START.plusHours(1);

  @Test
  void addsOnlyActiveAlertsForTheLegsRouteAndDirection() {
    var route = TransitRepositoryForTest.route("R").build();
    var inboundLeg = leg(route, Direction.INBOUND);
    var outboundLeg = leg(route, Direction.OUTBOUND);
    var inbound = new EntitySelector.DirectionAndRoute(route.getId(), Direction.INBOUND);
    var directionalAlert = TransitAlert.of(id("inbound")).addEntity(inbound).build();
    var expiredAlert = TransitAlert.of(id("expired"))
      .addEntity(inbound)
      .withCalendar(
        AlertCalendar.of(
          TimePeriod.of(START.minusHours(2).toInstant(), START.minusHours(1).toInstant())
        )
      )
      .build();
    var otherRouteAlert = TransitAlert.of(id("other-route"))
      .addEntity(new EntitySelector.DirectionAndRoute(id("other-route"), Direction.INBOUND))
      .build();
    var routeAlert = TransitAlert.of(id("route"))
      .addEntity(new EntitySelector.Route(route.getId()))
      .build();
    var service = new TransitAlertServiceImpl();
    service.setAlerts(List.of(directionalAlert, expiredAlert, otherRouteAlert, routeAlert));
    var mapper = new AlertToLegMapper(service, station -> null);

    assertThat(mapper.decorateWithAlerts(inboundLeg, true).listTransitAlerts()).containsExactly(
      directionalAlert,
      routeAlert
    );
    assertThat(mapper.decorateWithAlerts(outboundLeg, true).listTransitAlerts()).containsExactly(
      routeAlert
    );
  }

  private static ScheduledTransitLeg leg(Route route, Direction direction) {
    var model = TransitRepositoryForTest.of();
    var stopA = model.stop("A", 60.0, 10.0).build();
    var stopB = model.stop("B", 60.0, 10.01).build();
    var stopPattern = TransitRepositoryForTest.stopPattern(stopA, stopB);
    var trip = TransitRepositoryForTest.trip("trip-" + direction)
      .withRoute(route)
      .withDirection(direction)
      .build();
    var pattern = TransitRepositoryForTest.tripPattern("pattern", route)
      .withStopPattern(stopPattern)
      .build();
    var shape = TripShapeFactory.straightLines(stopPattern, DeduplicatorService.NOOP);
    return ScheduledTransitLeg.of()
      .withStartTime(START)
      .withEndTime(END)
      .withTripTimes(ScheduledTripTimes.of().withArrivalTimes("13:00 14:00").withTrip(trip).build())
      .withTripPattern(pattern)
      .withTripPatternShape(shape)
      .withBoardStopIndexInPattern(0)
      .withAlightStopIndexInPattern(1)
      .withServiceDate(START.toLocalDate())
      .withZoneId(ZoneOffset.UTC)
      .build();
  }
}
