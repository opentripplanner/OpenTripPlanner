package org.opentripplanner.ext.fares.service.gtfs.v1.custom;

import static java.time.ZoneOffset.UTC;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.opentripplanner.model.plan.TestItineraryBuilder.SERVICE_DAY;
import static org.opentripplanner.model.plan.TestItineraryBuilder.newItinerary;
import static org.opentripplanner.model.plan.TestItineraryBuilder.newTime;
import static org.opentripplanner.transit.model._data.TransitRepositoryForTest.FEED_ID;
import static org.opentripplanner.transit.model.basic.Money.euros;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.opentripplanner.core.model.basic.Cost;
import org.opentripplanner.core.model.i18n.NonLocalizedString;
import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.ext.fares.model.FareAttribute;
import org.opentripplanner.ext.fares.model.FareRuleSet;
import org.opentripplanner.model.StopTime;
import org.opentripplanner.model.plan.Itinerary;
import org.opentripplanner.model.plan.Place;
import org.opentripplanner.model.plan.PlanTestConstants;
import org.opentripplanner.model.plan.leg.ScheduledTransitLeg;
import org.opentripplanner.model.plan.leg.ScheduledTransitLegBuilder;
import org.opentripplanner.routing.core.FareType;
import org.opentripplanner.routing.fares.FareService;
import org.opentripplanner.transit.model._data.TransitRepositoryForTest;
import org.opentripplanner.transit.model.basic.Money;
import org.opentripplanner.transit.model.basic.TransitMode;
import org.opentripplanner.transit.model.framework.Deduplicator;
import org.opentripplanner.transit.model.network.Route;
import org.opentripplanner.transit.model.network.StopPattern;
import org.opentripplanner.transit.model.network.TripPattern;
import org.opentripplanner.transit.model.organization.Agency;
import org.opentripplanner.transit.model.site.FareZone;
import org.opentripplanner.transit.model.timetable.Trip;
import org.opentripplanner.transit.model.timetable.TripTimesFactory;

public class HSLFareServiceTest implements PlanTestConstants {

  @ParameterizedTest(name = "[{index}] {0}")
  @MethodSource("createTestCases")
  public void canCalculateHSLFares(
    // used to create parameterized test name
    String testCaseName,
    FareService fareService,
    Itinerary i,
    List<String> expectedFareIds
  ) {
    assertArrayEquals(
      expectedFareIds.toArray(),
      fareService
        .calculateFares(i)
        .getLegProducts()
        .values()
        .stream()
        .map(u -> u.fareProduct().id())
        .toArray()
    );
  }

  private static List<Arguments> createTestCases() {
    List<Arguments> args = new ArrayList<>();

    Agency agency1 = Agency.of(new FeedScopedId(FEED_ID, "AG1"))
      .withName("Agency 1")
      .withTimezone("Europe/Helsinki")
      .build();
    Agency agency2 = Agency.of(new FeedScopedId(FEED_ID, "AG2"))
      .withName("Agency 2")
      .withTimezone("Europe/Helsinki")
      .build();

    Agency agency3 = Agency.of(new FeedScopedId("FEED2", "AG3"))
      .withName("Agency 3")
      .withTimezone("Europe/Helsinki")
      .build();

    FareZone A = FareZone.of(new FeedScopedId(FEED_ID, "A")).build();
    FareZone B = FareZone.of(new FeedScopedId(FEED_ID, "B")).build();
    FareZone C = FareZone.of(new FeedScopedId(FEED_ID, "C")).build();
    FareZone D = FareZone.of(new FeedScopedId(FEED_ID, "D")).build();

    var testModel = TransitRepositoryForTest.of();
    Place A1 = testModel.place("A1", sb -> sb.withCoordinate(10.0, 12.0).addFareZone(A));
    Place A2 = testModel.place("A2", sb -> sb.withCoordinate(10.0, 12.0).addFareZone(A));

    Place B1 = testModel.place("B1", sb -> sb.withCoordinate(10.0, 12.0).addFareZone(B));
    Place B2 = testModel.place("B2", sb -> sb.withCoordinate(10.0, 12.0).addFareZone(B));

    Place C1 = testModel.place("C1", sb -> sb.withCoordinate(10.0, 12.0).addFareZone(C));
    Place C2 = testModel.place("C2", sb -> sb.withCoordinate(10.0, 12.0).addFareZone(C));

    Place D1 = testModel.place("D1", sb -> sb.withCoordinate(10.0, 12.0).addFareZone(D));
    Place D2 = testModel.place("D2", sb -> sb.withCoordinate(10.0, 12.0).addFareZone(D));

    var AB_PRICE = euros(2.80f);
    var BC_PRICE = euros(2.80f);
    var CD_PRICE = euros(2.80f);
    var ABC_PRICE = euros(4.10f);
    var BCD_PRICE = euros(4.10f);
    var ABCD_PRICE = euros(5.70f);
    var D_PRICE = euros(2.80f);

    HSLFareService hslFareService = new HSLFareService();
    int fiveMinutes = 60 * 5;

    // Fare attributes

    FareAttribute fareAttributeAB = FareAttribute.of(new FeedScopedId(FEED_ID, "AB"))
      .withPrice(AB_PRICE)
      .withTransferDuration(fiveMinutes)
      .build();

    FareAttribute fareAttributeBC = FareAttribute.of(new FeedScopedId(FEED_ID, "BC"))
      .withPrice(BC_PRICE)
      .withTransferDuration(fiveMinutes)
      .build();

    FareAttribute fareAttributeCD = FareAttribute.of(new FeedScopedId(FEED_ID, "CD"))
      .withPrice(CD_PRICE)
      .withTransferDuration(fiveMinutes)
      .build();

    FareAttribute fareAttributeD =
      FareAttribute.of(new FeedScopedId(FEED_ID, "D"))
        .withPrice(D_PRICE)
        .withTransferDuration(fiveMinutes)
        //.setAgency(agency1.getId().getId())
        .build();

    FareAttribute fareAttributeABC = FareAttribute.of(new FeedScopedId(FEED_ID, "ABC"))
      .withPrice(ABC_PRICE)
      .withTransferDuration(fiveMinutes)
      .build();

    FareAttribute fareAttributeBCD = FareAttribute.of(new FeedScopedId(FEED_ID, "BCD"))
      .withPrice(BCD_PRICE)
      .withTransferDuration(fiveMinutes)
      .build();

    FareAttribute fareAttributeABCD = FareAttribute.of(new FeedScopedId(FEED_ID, "ABCD"))
      .withPrice(ABCD_PRICE)
      .withTransferDuration(fiveMinutes)
      .build();

    FareAttribute fareAttributeD2 = FareAttribute.of(new FeedScopedId(FEED_ID, "D2"))
      .withPrice(Money.euros(0))
      .withAgency(agency2.getId())
      .build();

    FareAttribute fareAttributeAgency3 = FareAttribute.of(new FeedScopedId("FEED2", "attribute"))
      .withPrice(Money.euros(0))
      .withAgency(agency3.getId())
      .build();

    // Fare rule sets
    FareRuleSet ruleSetAB = new FareRuleSet(fareAttributeAB);
    ruleSetAB.addContains("A");
    ruleSetAB.addContains("B");

    FareRuleSet ruleSetBC = new FareRuleSet(fareAttributeBC);
    ruleSetBC.addContains("B");
    ruleSetBC.addContains("C");

    FareRuleSet ruleSetCD = new FareRuleSet(fareAttributeCD);
    ruleSetCD.addContains("C");
    ruleSetCD.addContains("D");

    FareRuleSet ruleSetABC = new FareRuleSet(fareAttributeABC);
    ruleSetABC.addContains("A");
    ruleSetABC.addContains("B");
    ruleSetABC.addContains("C");

    FareRuleSet ruleSetBCD = new FareRuleSet(fareAttributeBCD);
    ruleSetBCD.addContains("B");
    ruleSetBCD.addContains("C");
    ruleSetBCD.addContains("D");

    FareRuleSet ruleSetABCD = new FareRuleSet(fareAttributeABCD);
    ruleSetABCD.addContains("A");
    ruleSetABCD.addContains("B");
    ruleSetABCD.addContains("C");
    ruleSetABCD.addContains("D");

    FareRuleSet ruleSetD = new FareRuleSet(fareAttributeD);
    ruleSetD.addContains("D");

    FareRuleSet ruleSetD2 = new FareRuleSet(fareAttributeD2);
    ruleSetD2.addContains("D");
    // Use a separate String object with the same text "AG2", as happens with real GTFS data
    // (agency.txt and fare_attributes.txt are read separately). This exposes the != comparison bug.
    ruleSetD2.setAgency(new FeedScopedId(FEED_ID, new String("AG2")));

    FareRuleSet ruleSetAgency3 = new FareRuleSet(fareAttributeAgency3);
    ruleSetAgency3.addContains("B");

    hslFareService.addFareRules(
      FareType.regular,
      List.of(
        ruleSetAB,
        ruleSetBC,
        ruleSetCD,
        ruleSetABC,
        ruleSetBCD,
        ruleSetABCD,
        ruleSetD,
        ruleSetD2,
        ruleSetAgency3
      )
    );

    Route routeAgency1 = Route.of(new FeedScopedId(FEED_ID, "R1"))
      .withAgency(agency1)
      .withLongName(new NonLocalizedString("Route agency 1"))
      .withMode(TransitMode.BUS)
      .build();

    Route routeAgency2 = Route.of(new FeedScopedId(FEED_ID, "R2"))
      .withAgency(agency2)
      .withLongName(new NonLocalizedString("Route agency 2"))
      .withMode(TransitMode.BUS)
      .build();

    Route routeAgency3 = Route.of(new FeedScopedId("FEED2", "R3"))
      .withAgency(agency3)
      .withLongName(new NonLocalizedString("Route agency 3"))
      .withMode(TransitMode.BUS)
      .build();

    // Itineraries within zone A
    Itinerary A1_A2 = newItinerary(A1, T11_06).bus(1, T11_06, T11_12, A2).build();

    args.add(
      Arguments.of(
        "Bus ride within zone A",
        hslFareService,
        A1_A2,
        List.of(fareAttributeAB.getId())
      )
    );

    // Itineraries within zone B
    Itinerary B1_B2 = newItinerary(B1, T11_06).bus(1, T11_06, T11_12, B2).build();

    args.add(
      Arguments.of(
        "Bus ride within zone B",
        hslFareService,
        B1_B2,
        List.of(fareAttributeAB.getId())
      )
    );

    // Itineraries within zone C
    Itinerary C1_C2 = newItinerary(C1, T11_06).bus(1, T11_06, T11_12, C2).build();

    args.add(
      Arguments.of(
        "Bus ride within zone C",
        hslFareService,
        C1_C2,
        List.of(fareAttributeBC.getId())
      )
    );

    // Itineraries within zone D
    Itinerary D1_D2 = newItinerary(D1, T11_06).bus(1, T11_06, T11_12, D2).build();

    args.add(
      Arguments.of("Bus ride within zone D", hslFareService, D1_D2, List.of(fareAttributeD.getId()))
    );

    // Itineraries between zones A and B
    Itinerary A1_B1 = newItinerary(A1, T11_06).bus(1, T11_06, T11_12, B1).build();

    args.add(
      Arguments.of(
        "Bus ride between zones A and B",
        hslFareService,
        A1_B1,
        List.of(fareAttributeAB.getId())
      )
    );

    // Itineraries between zones B and C
    Itinerary B1_C1 = newItinerary(B1, T11_06).bus(1, T11_06, T11_12, C1).build();

    args.add(
      Arguments.of(
        "Bus ride between zones B and C",
        hslFareService,
        B1_C1,
        List.of(fareAttributeBC.getId())
      )
    );

    // Itineraries between zones C and D
    Itinerary C1_D1 = newItinerary(C1, T11_06).bus(1, T11_06, T11_12, D1).build();

    args.add(
      Arguments.of(
        "Bus ride between zones C and D",
        hslFareService,
        C1_D1,
        List.of(fareAttributeCD.getId())
      )
    );

    // Itineraries between zones A and D
    Itinerary A1_D1 = newItinerary(A1, T11_06).bus(1, T11_20, T11_30, D1).build();

    args.add(
      Arguments.of(
        "Bus ride between zones A and D",
        hslFareService,
        A1_D1,
        List.of(fareAttributeABCD.getId())
      )
    );

    // Itineraries between zones A and C
    Itinerary A1_C1 = newItinerary(A1, T11_06).bus(1, T11_20, T11_30, C1).build();

    args.add(
      Arguments.of(
        "Bus ride between zones A and C",
        hslFareService,
        A1_C1,
        List.of(fareAttributeABC.getId())
      )
    );

    // Itineraries between zones B and D
    Itinerary B1_D1 = newItinerary(B1, T11_06).bus(1, T11_20, T11_30, D1).build();

    args.add(
      Arguments.of(
        "Bus ride between zones B and D",
        hslFareService,
        B1_D1,
        List.of(fareAttributeBCD.getId())
      )
    );

    Itinerary twoTicketsItinerary = newItinerary(A1, T11_20)
      .bus(1, T11_20, T11_30, B1)
      .bus(1, T11_33, T11_50, C1)
      .build();

    args.add(
      Arguments.of(
        "Ride that needs two tickets",
        hslFareService,
        twoTicketsItinerary,
        List.of(fareAttributeAB.getId(), fareAttributeBC.getId())
      )
    );

    // Itineraries with agency specific fare
    Itinerary d1 = newItinerary(D1, T11_06).bus(routeAgency1, 1, T11_20, T11_30, D2).build();
    args.add(
      Arguments.of("Ride with agency 1", hslFareService, d1, List.of(fareAttributeD.getId()))
    );

    Itinerary d2 = newItinerary(D1, T11_06).bus(routeAgency2, 1, T11_20, T11_30, D2).build();
    args.add(
      Arguments.of("Ride with agency 2", hslFareService, d2, List.of(fareAttributeD2.getId()))
    );

    // Itineraries within zone A
    Itinerary A1_A2_F = newItinerary(A1, T11_06)
      .bus(1, T11_06, T11_12, A2)
      .bus(1, T11_06, T11_12, F)
      .build();

    args.add(
      Arguments.of(
        "Bus ride within zone A, then another one outside of HSL's area",
        hslFareService,
        A1_A2_F,
        List.of(fareAttributeAB.getId(), fareAttributeAB.getId())
      )
    );

    // Multifeed case
    Itinerary A1_A2_2 = newItinerary(A1, T11_06)
      .bus(routeAgency3, 1, T11_06, T11_14, A2)
      .bus(routeAgency1, 2, T11_30, T11_50, A1)
      .build();

    args.add(
      Arguments.of(
        "Bus ride within zone A with two legs using different agencies from different feeds ",
        hslFareService,
        A1_A2_2,
        List.of(fareAttributeAB.getId())
      )
    );

    Itinerary i = newItinerary(D1, T11_06)
      .bus(routeAgency1, 1, T11_06, T11_10, D2)
      .walk(10, D1)
      .bus(routeAgency2, 2, T11_20, T11_30, D2)
      .build();

    args.add(
      Arguments.of(
        "Multi-agency itinerary",
        hslFareService,
        i,
        List.of(fareAttributeD.getId(), fareAttributeD2.getId())
      )
    );

    Itinerary i2 = newItinerary(B1)
      .bus(routeAgency1, 1, T11_06, T11_12, B1)
      .bus(routeAgency3, 1, T11_14, T11_15, B2)
      .build();

    args.add(
      Arguments.of(
        "",
        hslFareService,
        i2,
        List.of(fareAttributeAB.getId(), fareAttributeAgency3.getId())
      )
    );
    return args;
  }

  @Test
  void unknownFare() {
    FareAttribute fareAttributeAB = FareAttribute.of(new FeedScopedId(FEED_ID, "AB"))
      .withPrice(euros(2.80f))
      .withTransferDuration(60 * 5)
      .build();

    FareRuleSet ruleSetAB = new FareRuleSet(fareAttributeAB);

    var service = new HSLFareService();
    service.addFareRules(FareType.regular, List.of(ruleSetAB));

    // outside HSL's fare zones, should return null
    Itinerary outsideHsl = newItinerary(PlanTestConstants.D, T11_06)
      .bus(1, T11_20, T11_30, PlanTestConstants.E)
      .build();
    var result = service.calculateFares(outsideHsl);
    assertTrue(result.isEmpty());
  }

  @Test
  void returnsEmptyWhenLegFeedHasNoFareRules() {
    FareAttribute fareAttributeAB = FareAttribute.of(new FeedScopedId(FEED_ID, "AB"))
      .withPrice(euros(2.80f))
      .build();
    FareRuleSet ruleSetAB = new FareRuleSet(fareAttributeAB);
    ruleSetAB.addContains("A");
    ruleSetAB.addContains("B");

    var service = new HSLFareService();
    service.addFareRules(FareType.regular, List.of(ruleSetAB));

    Route otherFeedRoute = createBusRoute("UNCOVERED_FEED", "AG_OTHER", "R_OTHER");

    var testModel = TransitRepositoryForTest.of();
    FareZone zoneA = FareZone.of(new FeedScopedId(FEED_ID, "A")).build();
    Place a1 = testModel.place("A1_OTHER", sb -> sb.withCoordinate(10.0, 12.0).addFareZone(zoneA));
    Place a2 = testModel.place("A2_OTHER", sb -> sb.withCoordinate(10.0, 12.0).addFareZone(zoneA));

    Itinerary itinerary = newItinerary(a1, T11_06)
      .bus(otherFeedRoute, 1, T11_06, T11_12, a2)
      .build();

    assertTrue(service.calculateFares(itinerary).isEmpty());
    assertTrue(
      service.getBestFareAndId(FareType.regular, itinerary.legs(), List.of(ruleSetAB)).isEmpty()
    );
  }

  @Test
  void combinesInterlinedLegsIntoSingleFare() {
    FareZone zoneA = FareZone.of(new FeedScopedId(FEED_ID, "A")).build();
    FareZone zoneB = FareZone.of(new FeedScopedId(FEED_ID, "B")).build();
    FareZone zoneC = FareZone.of(new FeedScopedId(FEED_ID, "C")).build();
    var testModel = TransitRepositoryForTest.of();
    Place a1 = testModel.place("A1_IL", sb -> sb.withCoordinate(10.0, 12.0).addFareZone(zoneA));
    Place b1 = testModel.place("B1_IL", sb -> sb.withCoordinate(10.0, 12.0).addFareZone(zoneB));
    Place c1 = testModel.place("C1_IL", sb -> sb.withCoordinate(10.0, 12.0).addFareZone(zoneC));

    FareAttribute fareAB = FareAttribute.of(new FeedScopedId(FEED_ID, "AB"))
      .withPrice(euros(2.80f))
      .withTransferDuration(60 * 5)
      .build();
    FareAttribute fareBC = FareAttribute.of(new FeedScopedId(FEED_ID, "BC"))
      .withPrice(euros(2.80f))
      .withTransferDuration(60 * 5)
      .build();
    FareAttribute fareABC = FareAttribute.of(new FeedScopedId(FEED_ID, "ABC"))
      .withPrice(euros(4.10f))
      .withTransferDuration(60 * 5)
      .build();

    FareRuleSet ruleAB = new FareRuleSet(fareAB);
    ruleAB.addContains("A");
    ruleAB.addContains("B");
    FareRuleSet ruleBC = new FareRuleSet(fareBC);
    ruleBC.addContains("B");
    ruleBC.addContains("C");
    FareRuleSet ruleABC = new FareRuleSet(fareABC);
    ruleABC.addContains("A");
    ruleABC.addContains("B");
    ruleABC.addContains("C");

    var service = new HSLFareService();
    service.addFareRules(FareType.regular, List.of(ruleAB, ruleBC, ruleABC));

    Route route = createBusRoute(FEED_ID, "AG_IL", "R_IL");
    // Stay-seated interlined legs merge into one ABC fare even past the 5 min window.
    Itinerary interlined = newItinerary(a1, T11_06)
      .bus(route, 1, T11_06, T11_16, b1)
      .staySeatedBus(route, 2, T11_16, T11_25, c1)
      .build();

    assertEquals(
      List.of(fareABC.getId(), fareABC.getId()),
      extractFareProductIds(service, interlined)
    );
  }

  @Test
  void exceptionRouteIgnoresTemporarilyVisitedExternalZone() {
    FareZone zoneA = FareZone.of(new FeedScopedId(FEED_ID, "A")).build();
    FareZone zoneC = FareZone.of(new FeedScopedId(FEED_ID, "C")).build();
    var testModel = TransitRepositoryForTest.of();
    Place a1 = testModel.place("A1_EX", sb -> sb.withCoordinate(10.0, 12.0).addFareZone(zoneA));
    Place a2 = testModel.place("A2_EX", sb -> sb.withCoordinate(10.0, 12.0).addFareZone(zoneA));
    Place c1 = testModel.place("C1_EX", sb -> sb.withCoordinate(10.0, 12.0).addFareZone(zoneC));
    Place c2 = testModel.place("C2_EX", sb -> sb.withCoordinate(10.0, 12.0).addFareZone(zoneC));

    Route exceptionRoute = createBusRoute(FEED_ID, "AG1", "R_EXC");
    Route regularRoute = createBusRoute(FEED_ID, "AG1", "R_REG");

    FareAttribute fareAB = FareAttribute.of(new FeedScopedId(FEED_ID, "AB"))
      .withPrice(euros(2.80f))
      .withTransferDuration(60 * 5)
      .build();
    FareAttribute fareABC = FareAttribute.of(new FeedScopedId(FEED_ID, "ABC"))
      .withPrice(euros(4.10f))
      .withTransferDuration(60 * 5)
      .build();

    FareRuleSet ruleAB = new FareRuleSet(fareAB);
    ruleAB.addContains("A");
    ruleAB.addContains("B");
    ruleAB.addRoute(exceptionRoute.getId());

    FareRuleSet ruleABC = new FareRuleSet(fareABC);
    ruleABC.addContains("A");
    ruleABC.addContains("B");
    ruleABC.addContains("C");

    var service = new HSLFareService();
    service.addFareRules(FareType.regular, List.of(ruleAB, ruleABC));

    // Exception route starts and ends in zone A while briefly visiting external zone C.
    Itinerary exceptionTrip = itineraryWithIntermediateStop(exceptionRoute, a1, c1, a2);
    assertEquals(List.of(fareAB.getId()), extractFareProductIds(service, exceptionTrip));

    // Same stops on a non-exception route include external zone C and require ABC.
    Itinerary regularTrip = itineraryWithIntermediateStop(regularRoute, a1, c1, a2);
    assertEquals(List.of(fareABC.getId()), extractFareProductIds(service, regularTrip));

    // Exception route ending outside ruleAB's zones does not qualify for the exception.
    Itinerary endingOutside = itineraryWithIntermediateStop(exceptionRoute, a1, c1, c2);
    assertEquals(List.of(fareABC.getId()), extractFareProductIds(service, endingOutside));

    // Exception route starting outside ruleAB's zones does not qualify for the exception.
    Itinerary startingOutside = itineraryWithIntermediateStop(exceptionRoute, c1, a1, a2);
    assertEquals(List.of(fareABC.getId()), extractFareProductIds(service, startingOutside));
  }

  @Test
  void specialRouteOriginDestinationUsesFallbackAndCheapestMatchingRule() {
    FareZone zoneA = FareZone.of(new FeedScopedId(FEED_ID, "A")).build();
    FareZone zoneB = FareZone.of(new FeedScopedId(FEED_ID, "B")).build();
    var testModel = TransitRepositoryForTest.of();
    Place a1 = testModel.place("A1_SR", sb -> sb.withCoordinate(10.0, 12.0).addFareZone(zoneA));
    Place b1 = testModel.place("B1_SR", sb -> sb.withCoordinate(10.0, 12.0).addFareZone(zoneB));

    Route specialRoute = createBusRoute(FEED_ID, "AG1", "R_SPECIAL");
    String specialRouteId = specialRoute.getId().toString();

    FareAttribute otherAgencyAttr = FareAttribute.of(new FeedScopedId(FEED_ID, "SPECIAL_OTHER_AG"))
      .withPrice(euros(1.00f))
      .build();
    FareRuleSet otherAgencyRule = new FareRuleSet(otherAgencyAttr);
    otherAgencyRule.setAgency(
      new FeedScopedId(FEED_ID, new StringBuilder("AG").append("2").toString())
    );
    otherAgencyRule.addRouteOriginDestination(specialRouteId, "A", "B");

    FareAttribute unmatchedRodAttr = FareAttribute.of(new FeedScopedId(FEED_ID, "SPECIAL_OTHER_OD"))
      .withPrice(euros(1.50f))
      .build();
    FareRuleSet unmatchedRodRule = new FareRuleSet(unmatchedRodAttr);
    unmatchedRodRule.addRouteOriginDestination(specialRouteId, "A", "C");

    FareAttribute expensiveAttr = FareAttribute.of(new FeedScopedId(FEED_ID, "SPECIAL_EXPENSIVE"))
      .withPrice(euros(4.00f))
      .build();
    FareRuleSet expensiveRule = new FareRuleSet(expensiveAttr);
    expensiveRule.addRouteOriginDestination(specialRouteId, "A", "B");

    FareAttribute cheapestAttr = FareAttribute.of(new FeedScopedId(FEED_ID, "SPECIAL_CHEAPEST"))
      .withPrice(euros(2.50f))
      .withTransferDuration(60 * 5)
      .build();
    FareRuleSet cheapestRule = new FareRuleSet(cheapestAttr);
    cheapestRule.setAgency(
      new FeedScopedId(FEED_ID, new StringBuilder("AG").append("1").toString())
    );
    cheapestRule.addRouteOriginDestination(specialRouteId, "A", "B");

    FareAttribute higherAfterCheapestAttr = FareAttribute.of(
      new FeedScopedId(FEED_ID, "SPECIAL_HIGHER")
    )
      .withPrice(euros(3.50f))
      .build();
    FareRuleSet higherAfterCheapestRule = new FareRuleSet(higherAfterCheapestAttr);
    higherAfterCheapestRule.addRouteOriginDestination(specialRouteId, "A", "B");

    var service = new HSLFareService();
    service.addFareRules(
      FareType.regular,
      List.of(
        otherAgencyRule,
        unmatchedRodRule,
        expensiveRule,
        cheapestRule,
        higherAfterCheapestRule
      )
    );

    Itinerary trip = newItinerary(a1, T11_06).bus(specialRoute, 1, T11_06, T11_12, b1).build();
    assertEquals(List.of(cheapestAttr.getId()), extractFareProductIds(service, trip));
  }

  @Test
  void specialRouteWithZeroTransferDurationIsNotApplied() {
    FareZone zoneA = FareZone.of(new FeedScopedId(FEED_ID, "A")).build();
    FareZone zoneB = FareZone.of(new FeedScopedId(FEED_ID, "B")).build();
    var testModel = TransitRepositoryForTest.of();
    Place a1 = testModel.place("A1_ZD", sb -> sb.withCoordinate(10.0, 12.0).addFareZone(zoneA));
    Place b1 = testModel.place("B1_ZD", sb -> sb.withCoordinate(10.0, 12.0).addFareZone(zoneB));

    Route specialRoute = createBusRoute(FEED_ID, "AG1", "R_ZERO_DUR");

    FareAttribute zeroDurationSpecial = FareAttribute.of(new FeedScopedId(FEED_ID, "SPECIAL_ZERO"))
      .withPrice(euros(1.50f))
      .withTransferDuration(0)
      .build();
    FareRuleSet zeroDurationRule = new FareRuleSet(zeroDurationSpecial);
    zeroDurationRule.addRouteOriginDestination(specialRoute.getId().toString(), "A", "B");

    FareAttribute regularAB = FareAttribute.of(new FeedScopedId(FEED_ID, "AB"))
      .withPrice(euros(2.80f))
      .build();
    FareRuleSet regularABRule = new FareRuleSet(regularAB);
    regularABRule.addContains("A");
    regularABRule.addContains("B");

    var service = new HSLFareService();
    service.addFareRules(FareType.regular, List.of(zeroDurationRule, regularABRule));

    Itinerary trip = newItinerary(a1, T11_06).bus(specialRoute, 1, T11_06, T11_12, b1).build();
    assertEquals(List.of(regularAB.getId()), extractFareProductIds(service, trip));
  }

  @Test
  void multiLegPreservesEarlierSpecialRouteFallbackAcrossSubsequentLeg() {
    FareZone zoneA = FareZone.of(new FeedScopedId(FEED_ID, "A")).build();
    FareZone zoneB = FareZone.of(new FeedScopedId(FEED_ID, "B")).build();
    var testModel = TransitRepositoryForTest.of();
    Place a1 = testModel.place("A1_ML", sb -> sb.withCoordinate(10.0, 12.0).addFareZone(zoneA));
    Place b1 = testModel.place("B1_ML", sb -> sb.withCoordinate(10.0, 12.0).addFareZone(zoneB));

    Route specialRoute = createBusRoute(FEED_ID, "AG1", "R_ML_SPECIAL");
    Route regularRoute = createBusRoute(FEED_ID, "AG1", "R_ML_REG");

    FareAttribute specialAttr = FareAttribute.of(new FeedScopedId(FEED_ID, "SPECIAL_ML"))
      .withPrice(euros(2.20f))
      .build();
    FareRuleSet specialRule = new FareRuleSet(specialAttr);
    specialRule.addRouteOriginDestination(specialRoute.getId().toString(), "A", "B");

    var service = new HSLFareService();
    service.addFareRules(FareType.regular, List.of(specialRule));

    // Leg 1 matches the special route and leg 2 has no fare zones, so leg 1's fare is kept.
    Itinerary twoLegTrip = newItinerary(a1, T11_06)
      .bus(specialRoute, 1, T11_06, T11_10, b1)
      .walk(1, PlanTestConstants.D)
      .bus(regularRoute, 2, T11_12, T11_16, PlanTestConstants.E)
      .build();

    assertEquals(
      List.of(specialAttr.getId(), specialAttr.getId()),
      extractFareProductIds(service, twoLegTrip)
    );
  }

  @Test
  void intraLegSpecialRouteAndExceptionRouteInteraction() {
    FareZone zoneA = FareZone.of(new FeedScopedId(FEED_ID, "A")).build();
    FareZone zoneC = FareZone.of(new FeedScopedId(FEED_ID, "C")).build();
    var testModel = TransitRepositoryForTest.of();
    Place a1 = testModel.place("A1_MIX", sb -> sb.withCoordinate(10.0, 12.0).addFareZone(zoneA));
    Place a2 = testModel.place("A2_MIX", sb -> sb.withCoordinate(10.0, 12.0).addFareZone(zoneA));
    Place c1 = testModel.place("C1_MIX", sb -> sb.withCoordinate(10.0, 12.0).addFareZone(zoneC));

    Route mixedRoute = createBusRoute(FEED_ID, "AG1", "R_MIX");
    Itinerary trip = itineraryWithIntermediateStop(mixedRoute, a1, c1, a2);

    FareAttribute specialAttr = FareAttribute.of(new FeedScopedId(FEED_ID, "SPECIAL_300"))
      .withPrice(euros(3.00f))
      .build();
    FareRuleSet specialRule = new FareRuleSet(specialAttr);
    specialRule.addRouteOriginDestination(mixedRoute.getId().toString(), "A", "A");

    FareAttribute cheaperExceptionAttr = FareAttribute.of(new FeedScopedId(FEED_ID, "EXC_200"))
      .withPrice(euros(2.00f))
      .build();
    FareRuleSet cheaperExceptionRule = new FareRuleSet(cheaperExceptionAttr);
    cheaperExceptionRule.addRoute(mixedRoute.getId());
    cheaperExceptionRule.addContains("A");
    cheaperExceptionRule.addContains("B");

    FareAttribute pricierExceptionAttr = FareAttribute.of(new FeedScopedId(FEED_ID, "EXC_350"))
      .withPrice(euros(3.50f))
      .build();
    FareRuleSet pricierExceptionRule = new FareRuleSet(pricierExceptionAttr);
    pricierExceptionRule.addRoute(mixedRoute.getId());
    pricierExceptionRule.addContains("A");
    pricierExceptionRule.addContains("B");

    FareAttribute abcAttr = FareAttribute.of(new FeedScopedId(FEED_ID, "ABC_410"))
      .withPrice(euros(4.10f))
      .build();
    FareRuleSet abcRule = new FareRuleSet(abcAttr);
    abcRule.addContains("A");
    abcRule.addContains("B");
    abcRule.addContains("C");

    // Cheaper exception rule takes precedence over the special route rule.
    var specialFirst = new HSLFareService();
    specialFirst.addFareRules(
      FareType.regular,
      List.of(specialRule, cheaperExceptionRule, abcRule)
    );
    assertEquals(List.of(cheaperExceptionAttr.getId()), extractFareProductIds(specialFirst, trip));

    // Same result when the exception rule comes first.
    var exceptionFirst = new HSLFareService();
    exceptionFirst.addFareRules(
      FareType.regular,
      List.of(cheaperExceptionRule, specialRule, abcRule)
    );
    assertEquals(
      List.of(cheaperExceptionAttr.getId()),
      extractFareProductIds(exceptionFirst, trip)
    );

    // Cheaper special route rule takes precedence over a more expensive exception rule.
    var specialCheaper = new HSLFareService();
    specialCheaper.addFareRules(
      FareType.regular,
      List.of(specialRule, pricierExceptionRule, abcRule)
    );
    assertEquals(List.of(specialAttr.getId()), extractFareProductIds(specialCheaper, trip));
  }

  @Test
  void multiLegSpecialRoutePreservesLegacyTransferDurationOrdering() {
    FareZone zoneA = FareZone.of(new FeedScopedId(FEED_ID, "A")).build();
    FareZone zoneB = FareZone.of(new FeedScopedId(FEED_ID, "B")).build();
    var testModel = TransitRepositoryForTest.of();
    Place a1 = testModel.place("A1_TD", sb -> sb.withCoordinate(10.0, 12.0).addFareZone(zoneA));
    Place b1 = testModel.place("B1_TD", sb -> sb.withCoordinate(10.0, 12.0).addFareZone(zoneB));

    Route regularRoute = createBusRoute(FEED_ID, "AG1", "R_TD_REG");
    Route specialRoute = createBusRoute(FEED_ID, "AG1", "R_TD_SPECIAL");

    FareAttribute specialAttr = FareAttribute.of(new FeedScopedId(FEED_ID, "SPECIAL_TD"))
      .withPrice(euros(2.20f))
      .withTransferDuration(60 * 5)
      .build();
    FareRuleSet specialRule = new FareRuleSet(specialAttr);
    specialRule.addRouteOriginDestination(specialRoute.getId().toString(), "A", "B");

    var service = new HSLFareService();
    service.addFareRules(FareType.regular, List.of(specialRule));

    // Leg 2 starts 14 minutes after leg 1; keep existing special-rule transfer duration check.
    Itinerary twoLegTrip = newItinerary(PlanTestConstants.D, T11_06)
      .bus(regularRoute, 1, T11_06, T11_10, PlanTestConstants.E)
      .walk(10, a1)
      .bus(specialRoute, 2, T11_20, T11_25, b1)
      .build();

    assertEquals(
      List.of(specialAttr.getId(), specialAttr.getId()),
      extractFareProductIds(service, twoLegTrip)
    );
  }

  private static Route createBusRoute(String feedId, String agencyId, String routeId) {
    Agency agency = Agency.of(new FeedScopedId(feedId, agencyId))
      .withName("Agency " + agencyId)
      .withTimezone("Europe/Helsinki")
      .build();
    return Route.of(new FeedScopedId(feedId, routeId))
      .withAgency(agency)
      .withLongName(new NonLocalizedString("Route " + routeId))
      .withMode(TransitMode.BUS)
      .build();
  }

  private static List<FeedScopedId> extractFareProductIds(
    FareService fareService,
    Itinerary itinerary
  ) {
    return fareService
      .calculateFares(itinerary)
      .getLegProducts()
      .values()
      .stream()
      .map(u -> u.fareProduct().id())
      .toList();
  }

  private static Itinerary itineraryWithIntermediateStop(
    Route route,
    Place from,
    Place intermediate,
    Place to
  ) {
    Trip trip = TransitRepositoryForTest.trip("trip_" + route.getId().getId())
      .withRoute(route)
      .build();

    StopTime stop0 = new StopTime();
    stop0.setStop(from.stop);
    stop0.setArrivalTime(T11_06);
    stop0.setDepartureTime(T11_06);
    stop0.setTrip(trip);

    StopTime stop1 = new StopTime();
    stop1.setStop(intermediate.stop);
    stop1.setArrivalTime(T11_09);
    stop1.setDepartureTime(T11_09);
    stop1.setTrip(trip);

    StopTime stop2 = new StopTime();
    stop2.setStop(to.stop);
    stop2.setArrivalTime(T11_12);
    stop2.setDepartureTime(T11_12);
    stop2.setTrip(trip);

    List<StopTime> stopTimes = List.of(stop0, stop1, stop2);
    StopPattern stopPattern = new StopPattern(stopTimes);
    var tripTimes = TripTimesFactory.tripTimes(trip, stopTimes, new Deduplicator());
    TripPattern tripPattern = TripPattern.of(route.getId())
      .withRoute(route)
      .withStopPattern(stopPattern)
      .withScheduledTimeTableBuilder(builder -> builder.addTripTimes(tripTimes))
      .build();

    ScheduledTransitLeg leg = new ScheduledTransitLegBuilder<>()
      .withTripTimes(tripTimes)
      .withTripPattern(tripPattern)
      .withBoardStopIndexInPattern(0)
      .withAlightStopIndexInPattern(2)
      .withStartTime(newTime(T11_06))
      .withEndTime(newTime(T11_12))
      .withServiceDate(SERVICE_DAY)
      .withZoneId(UTC)
      .withGeneralizedCost(100)
      .build();

    return Itinerary.ofScheduledTransit(List.of(leg))
      .withGeneralizedCost(Cost.costOfSeconds(100))
      .build();
  }
}
