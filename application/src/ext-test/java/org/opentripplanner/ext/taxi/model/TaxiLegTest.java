package org.opentripplanner.ext.taxi.model;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.opentripplanner._support.geometry.Polygons;
import org.opentripplanner.model.plan.Emission;
import org.opentripplanner.model.plan.Place;
import org.opentripplanner.model.plan.PlanTestConstants;
import org.opentripplanner.model.plan.TestItineraryBuilder;
import org.opentripplanner.model.plan.leg.StreetLeg;
import org.opentripplanner.transit.model._data.TransitRepositoryForTest;
import org.opentripplanner.transit.model.basic.TransitMode;
import org.opentripplanner.transit.model.network.Route;
import org.opentripplanner.transit.model.timetable.booking.BookingInfo;

class TaxiLegTest implements PlanTestConstants {

  private static final Route ROUTE = TransitRepositoryForTest.route("taxi-route")
    .withMode(TransitMode.TAXI)
    .build();

  private static final Place PLACE_A = Place.forStop(
    TEST_MODEL.stop("A").withCoordinate(5.0, 8.0).build()
  );
  private static final Place PLACE_B = Place.forStop(
    TEST_MODEL.stop("B").withCoordinate(6.0, 8.5).build()
  );

  private static final BookingInfo PICKUP_BOOKING_INFO = BookingInfo.of().build();
  private static final BookingInfo DROP_OFF_BOOKING_INFO = BookingInfo.of().build();

  @Test
  void modeIsTaxi() {
    var leg = taxiLeg();
    assertEquals(TransitMode.TAXI, leg.mode());
  }

  @Test
  void agencyComesFromTaxiRoute() {
    var leg = taxiLeg();
    assertEquals(ROUTE.getAgency(), leg.agency());
  }

  @Test
  void routeComesFromTaxiRoute() {
    var leg = taxiLeg();
    assertEquals(ROUTE, leg.route());
  }

  @Test
  void isTransitLeg() {
    var leg = taxiLeg();
    assertFalse(leg.isTransitLeg());
  }

  @Test
  void isStreetLeg() {
    var leg = taxiLeg();
    assertTrue(leg.isStreetLeg());
  }

  @Test
  void listTransitAlertsIsEmpty() {
    var leg = taxiLeg();
    assertThat(leg.listTransitAlerts()).isEmpty();
  }

  @Test
  void serviceDateIsNull() {
    var leg = taxiLeg();
    assertNull(leg.serviceDate());
  }

  @Test
  void boardAndAlightStopPositionsAreFixed() {
    var leg = taxiLeg();
    assertEquals(0, leg.boardStopPosInPattern());
    assertEquals(1, leg.alightStopPosInPattern());
  }

  @Test
  void bookingInfoComesFromTaxiRoute() {
    var leg = taxiLeg();
    assertEquals(PICKUP_BOOKING_INFO, leg.pickupBookingInfo());
    assertEquals(DROP_OFF_BOOKING_INFO, leg.dropOffBookingInfo());
  }

  @Test
  void withEmissionPerPersonRetainsType() {
    var leg = taxiLeg();
    var updated = leg.withEmissionPerPerson(Emission.ofCo2Gram(5));
    assertInstanceOf(TaxiLeg.class, updated);
    var castLeg = (TaxiLeg) updated;
    assertEquals(leg.taxiRoute(), castLeg.taxiRoute());
    assertEquals(Emission.ofCo2Gram(5), castLeg.emissionPerPerson());
  }

  @Test
  void withTimeShiftRetainsType() {
    var leg = taxiLeg();
    var updated = leg.withTimeShift(Duration.ofMinutes(5));
    assertInstanceOf(TaxiLeg.class, updated);
    var castLeg = (TaxiLeg) updated;
    assertEquals(leg.taxiRoute(), castLeg.taxiRoute());
  }

  @Test
  void fareOffersIsEmpty() {
    var leg = taxiLeg();
    assertThat(leg.fareOffers()).isEmpty();
  }

  @Test
  void accessibilityScoreIsNull() {
    var leg = taxiLeg();
    assertNull(leg.accessibilityScore());
  }

  @Test
  void rentalFieldsAreNotUsed() {
    var leg = taxiLeg();
    assertFalse(leg.rentedVehicle());
    assertNull(leg.vehicleRentalNetwork());
  }

  @Test
  void hasSameModeTrueForMatchingTaxiLeg() {
    var leg = taxiLeg();
    var other = taxiLeg();
    assertTrue(leg.hasSameMode(other));
  }

  @Test
  void hasSameModeFalseForPlainStreetLeg() {
    var leg = taxiLeg();
    assertFalse(leg.hasSameMode(driveLeg()));
  }

  private static StreetLeg driveLeg() {
    var itinerary = TestItineraryBuilder.newItinerary(PLACE_A)
      .drive(T11_00, T11_10, PLACE_B)
      .build();
    return (StreetLeg) itinerary.legs().getFirst();
  }

  private static TaxiLeg taxiLeg() {
    var taxiRoute = new TaxiRoute(ROUTE, Polygons.OSLO, PICKUP_BOOKING_INFO, DROP_OFF_BOOKING_INFO);
    return new TaxiLeg(driveLeg(), taxiRoute);
  }
}
