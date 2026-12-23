package org.opentripplanner.transit.model.timetable;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.opentripplanner.core.model.accessibility.Accessibility;
import org.opentripplanner.core.model.i18n.NonLocalizedString;
import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.core.model.id.FeedScopedIdForTestFactory;
import org.opentripplanner.transit.model._data.TransitRepositoryForTest;
import org.opentripplanner.transit.model.basic.SubMode;
import org.opentripplanner.transit.model.basic.TransitMode;
import org.opentripplanner.transit.model.calendar.ServiceDateSet;
import org.opentripplanner.transit.model.network.BikeAccess;
import org.opentripplanner.transit.model.network.CarAccess;
import org.opentripplanner.transit.model.network.Route;
import org.opentripplanner.transit.model.organization.Operator;

class TripTest {

  private static final String ID = "1";
  private static final String SHORT_NAME = "name";
  private static final Accessibility WHEELCHAIR_ACCESSIBILITY = Accessibility.POSSIBLE;
  public static final Route ROUTE = TransitRepositoryForTest.route("routeId").build();
  private static final Direction DIRECTION = Direction.INBOUND;
  public static final NonLocalizedString HEAD_SIGN = new NonLocalizedString("head sign");
  private static final BikeAccess BIKE_ACCESS = BikeAccess.ALLOWED;
  private static final CarAccess CAR_ACCESS = CarAccess.ALLOWED;
  private static final TransitMode TRANSIT_MODE = TransitMode.BUS;
  private static final String BLOCK_ID = "blockId";
  private static final TripAlteration TRIP_ALTERATION = TripAlteration.CANCELLATION;
  private static final LocalDate SERVICE_DATE = LocalDate.of(2026, 12, 2);
  private static final ServiceDateSet CANCELED_OR_REPLACED_DATES = ServiceDateSet.of(
    List.of(SERVICE_DATE)
  );
  private static final String NETEX_SUBMODE_NAME = "submode";
  private static final SubMode NETEX_SUBMODE = SubMode.of(NETEX_SUBMODE_NAME);
  private static final String NETEX_INTERNAL_PLANNING_CODE = "internalPlanningCode";
  private static final VehicleAssignment VEHICLE_ASSIGNMENT = new VehicleAssignment(
    null,
    "RUT:VehicleType:1"
  );
  private static final Operator OPERATOR = Operator.of(FeedScopedId.of("x", "operatorId"))
    .withName("operator name")
    .build();
  private static final FeedScopedId SERVICE_ID = FeedScopedId.of("x", "serviceId");
  private static final FeedScopedId SHAPE_ID = FeedScopedId.of("x", "shapeId");
  private static final Trip SUBJECT = Trip.of(FeedScopedIdForTestFactory.id(ID))
    .withShortName(SHORT_NAME)
    .withRoute(ROUTE)
    .withDirection(DIRECTION)
    .withHeadsign(HEAD_SIGN)
    .withBikesAllowed(BIKE_ACCESS)
    .withCarsAllowed(CAR_ACCESS)
    .withMode(TRANSIT_MODE)
    .withGtfsBlockId(BLOCK_ID)
    .withNetexAlteration(TRIP_ALTERATION)
    .withNetexCanceledOrReplacedDates(CANCELED_OR_REPLACED_DATES)
    .withNetexSubmode(NETEX_SUBMODE_NAME)
    .withNetexInternalPlanningCode(NETEX_INTERNAL_PLANNING_CODE)
    .withVehicleAssignment(VEHICLE_ASSIGNMENT)
    .withOperator(OPERATOR)
    .withServiceId(SERVICE_ID)
    .withShapeId(SHAPE_ID)
    .withWheelchairBoarding(WHEELCHAIR_ACCESSIBILITY)
    .build();

  @Test
  void shouldCopyFieldsFromRoute() {
    var routeWithModes = ROUTE.copy()
      .withMode(TRANSIT_MODE)
      .withNetexSubmode(NETEX_SUBMODE_NAME)
      .withBikesAllowed(BIKE_ACCESS)
      .build();

    var SUBJECT = Trip.of(FeedScopedIdForTestFactory.id(ID)).withRoute(routeWithModes).build();

    assertEquals(TRANSIT_MODE, SUBJECT.getMode());
    assertEquals(NETEX_SUBMODE, SUBJECT.getNetexSubMode());
    assertEquals(BIKE_ACCESS, SUBJECT.getBikesAllowed());
  }

  @Test
  void copy() {
    assertEquals(ID, SUBJECT.getId().getId());

    // Make a copy
    var copy = SUBJECT.copy().build();

    assertEquals(ID, copy.getId().getId());
    assertEquals(WHEELCHAIR_ACCESSIBILITY, copy.getWheelchairBoarding());
    assertEquals(SHORT_NAME, copy.getShortName());
    assertEquals(ROUTE, copy.getRoute());
    assertEquals(DIRECTION, copy.getDirection());
    assertEquals(HEAD_SIGN, copy.getHeadsign());
    assertEquals(BIKE_ACCESS, copy.getBikesAllowed());
    assertEquals(CAR_ACCESS, copy.getCarsAllowed());
    assertEquals(TRANSIT_MODE, copy.getMode());
    assertEquals(BLOCK_ID, copy.getGtfsBlockId());
    assertEquals(TRIP_ALTERATION, copy.getNetexAlteration());
    assertEquals(NETEX_SUBMODE, copy.getNetexSubMode());
    assertEquals(NETEX_INTERNAL_PLANNING_CODE, copy.getNetexInternalPlanningCode());
    assertEquals(VEHICLE_ASSIGNMENT, copy.getVehicleAssignment());
    assertEquals(OPERATOR, copy.getOperator());
    assertEquals(SERVICE_ID, copy.getServiceId());
    assertEquals(SHAPE_ID, copy.getShapeId());
  }

  @Test
  void sameAs() {
    assertTrue(SUBJECT.sameAs(SUBJECT.copy().build()));
    assertFalse(SUBJECT.sameAs(SUBJECT.copy().withId(FeedScopedIdForTestFactory.id("X")).build()));
    assertFalse(SUBJECT.sameAs(SUBJECT.copy().withShortName("X").build()));
    assertFalse(
      SUBJECT.sameAs(SUBJECT.copy().withWheelchairBoarding(Accessibility.NOT_POSSIBLE).build())
    );
    assertFalse(
      SUBJECT.sameAs(
        SUBJECT.copy().withRoute(TransitRepositoryForTest.route("otherRouteId").build()).build()
      )
    );
    assertFalse(SUBJECT.sameAs(SUBJECT.copy().withDirection(Direction.OUTBOUND).build()));
    assertFalse(SUBJECT.sameAs(SUBJECT.copy().withHeadsign(new NonLocalizedString("X")).build()));
    assertFalse(SUBJECT.sameAs(SUBJECT.copy().withBikesAllowed(BikeAccess.NOT_ALLOWED).build()));
    assertFalse(SUBJECT.sameAs(SUBJECT.copy().withCarsAllowed(CarAccess.NOT_ALLOWED).build()));
    assertFalse(SUBJECT.sameAs(SUBJECT.copy().withMode(TransitMode.RAIL).build()));
    assertFalse(SUBJECT.sameAs(SUBJECT.copy().withGtfsBlockId("X").build()));
    assertFalse(
      SUBJECT.sameAs(SUBJECT.copy().withNetexAlteration(TripAlteration.REPLACED).build())
    );
    assertFalse(
      SUBJECT.sameAs(SUBJECT.copy().withNetexCanceledOrReplacedDates(ServiceDateSet.of()).build())
    );
    assertFalse(SUBJECT.sameAs(SUBJECT.copy().withNetexSubmode("X").build()));
    assertFalse(SUBJECT.sameAs(SUBJECT.copy().withNetexInternalPlanningCode("X").build()));
    assertFalse(
      SUBJECT.sameAs(SUBJECT.copy().withVehicleAssignment(new VehicleAssignment(null, "X")).build())
    );
    assertFalse(
      SUBJECT.sameAs(
        SUBJECT.copy()
          .withOperator(
            Operator.of(FeedScopedId.of("x", "otherOperatorId"))
              .withName("other operator name")
              .build()
          )
          .build()
      )
    );
    assertFalse(
      SUBJECT.sameAs(SUBJECT.copy().withServiceId(FeedScopedId.of("x", "otherServiceId")).build())
    );
    assertFalse(
      SUBJECT.sameAs(SUBJECT.copy().withShapeId(FeedScopedId.of("x", "otherShapeId")).build())
    );
  }

  @Test
  void isCanceledOrReplacedOnCanceledServiceDate() {
    var trip = Trip.of(FeedScopedIdForTestFactory.id(ID))
      .withRoute(ROUTE)
      .withNetexCanceledOrReplacedDates(CANCELED_OR_REPLACED_DATES)
      .build();

    assertTrue(trip.isNetexCanceledOrReplaced(SERVICE_DATE));
    assertFalse(trip.isNetexCanceledOrReplaced(SERVICE_DATE.plusDays(1)));
  }

  @Test
  void isCanceledOrReplacedOnEveryServiceDateWhenTheTripIs() {
    for (var alteration : List.of(TripAlteration.CANCELLATION, TripAlteration.REPLACED)) {
      var trip = Trip.of(FeedScopedIdForTestFactory.id(ID))
        .withRoute(ROUTE)
        .withNetexAlteration(alteration)
        .build();

      assertTrue(trip.isNetexCanceledOrReplaced(SERVICE_DATE));
    }
  }

  @Test
  void isNotCanceledOrReplacedByDefault() {
    var trip = Trip.of(FeedScopedIdForTestFactory.id(ID)).withRoute(ROUTE).build();

    assertFalse(trip.isNetexCanceledOrReplaced(SERVICE_DATE));
  }

  @Test
  void copyKeepsTheCanceledOrReplacedDates() {
    var trip = Trip.of(FeedScopedIdForTestFactory.id(ID))
      .withRoute(ROUTE)
      .withNetexCanceledOrReplacedDates(CANCELED_OR_REPLACED_DATES)
      .build();

    var copy = trip.copy().build();

    assertTrue(copy.isNetexCanceledOrReplaced(SERVICE_DATE));
    assertFalse(copy.isNetexCanceledOrReplaced(SERVICE_DATE.plusDays(1)));
  }
}
