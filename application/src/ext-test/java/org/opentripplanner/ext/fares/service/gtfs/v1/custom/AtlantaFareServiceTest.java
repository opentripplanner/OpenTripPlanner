package org.opentripplanner.ext.fares.service.gtfs.v1.custom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.opentripplanner.ext.fares.service.gtfs.v1.custom.AtlantaFareService.COBB_AGENCY_ID;
import static org.opentripplanner.ext.fares.service.gtfs.v1.custom.AtlantaFareService.GCT_AGENCY_ID;
import static org.opentripplanner.ext.fares.service.gtfs.v1.custom.AtlantaFareService.MARTA_AGENCY_ID;
import static org.opentripplanner.ext.fares.service.gtfs.v1.custom.AtlantaFareService.XPRESS_AGENCY_ID;
import static org.opentripplanner.model.plan.TestItineraryBuilder.newItinerary;
import static org.opentripplanner.transit.model.basic.Money.USD;
import static org.opentripplanner.transit.model.basic.Money.usDollars;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.opentripplanner.standalone.config.framework.json.JsonSupport.jsonNodeForTest;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.opentripplanner._support.time.ZoneIds;
import org.opentripplanner.core.model.i18n.NonLocalizedString;
import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.ext.fares.model.FareModelForTest;
import org.opentripplanner.ext.fares.model.FareRuleSet;
import org.opentripplanner.model.plan.Itinerary;
import org.opentripplanner.model.plan.Leg;
import org.opentripplanner.model.plan.Place;
import org.opentripplanner.model.plan.PlanTestConstants;
import org.opentripplanner.routing.core.FareType;
import org.opentripplanner.street.geometry.WgsCoordinate;
import org.opentripplanner.transit.model.basic.Money;
import org.opentripplanner.transit.model.basic.TransitMode;
import org.opentripplanner.transit.model.network.Route;
import org.opentripplanner.transit.model.organization.Agency;
import org.opentripplanner.transit.model.site.RegularStop;
import org.opentripplanner.transit.service.SiteRepository;
import com.esotericsoftware.kryo.io.Input;
import com.esotericsoftware.kryo.io.Output;
import java.io.Serializable;
import org.opentripplanner.ext.fares.FaresConfiguration;
import org.opentripplanner.ext.fares.model.FareAttribute;
import org.opentripplanner.ext.fares.model.FareRule;
import org.opentripplanner.ext.fares.model.FareRulesData;
import org.opentripplanner.routing.fares.FareService;
import org.opentripplanner.routing.fares.FareServiceFactory;
import org.opentripplanner.routing.graph.kryosupport.KryoBuilder;

public class AtlantaFareServiceTest implements PlanTestConstants {

  private static final Money DEFAULT_TEST_RIDE_PRICE = usDollars(3.49f);
  private static final String FEED_ID = "A";
  private static AtlantaFareService atlFareService;

  @BeforeAll
  public static void setUpClass() {
    Map<FeedScopedId, FareRuleSet> regularFareRules = Map.of(
      new FeedScopedId(FEED_ID, "regular"),
      FareModelForTest.INSIDE_CITY_CENTER_SET
    );
    atlFareService = new TestAtlantaFareService(regularFareRules.values());
  }

  @Test
  void fromMartaTransfers() {
    List<Leg> rides = List.of(getLeg(MARTA_AGENCY_ID, 0), getLeg(XPRESS_AGENCY_ID, 1));
    calculateFare(rides, DEFAULT_TEST_RIDE_PRICE);

    rides = List.of(getLeg(MARTA_AGENCY_ID, 0), getLeg(GCT_AGENCY_ID, 1));
    calculateFare(rides, DEFAULT_TEST_RIDE_PRICE);

    // to GCT Express
    rides = List.of(getLeg(MARTA_AGENCY_ID, 0), getLeg(GCT_AGENCY_ID, "101", 1));
    calculateFare(rides, DEFAULT_TEST_RIDE_PRICE);

    rides = List.of(getLeg(MARTA_AGENCY_ID, 0), getLeg(COBB_AGENCY_ID, 1));
    calculateFare(rides, DEFAULT_TEST_RIDE_PRICE);

    // To Cobb Express
    rides = List.of(getLeg(MARTA_AGENCY_ID, 0), getLeg(COBB_AGENCY_ID, "101", 1));
    calculateFare(rides, DEFAULT_TEST_RIDE_PRICE);
  }

  @Test
  void nullShortName() {
    var legs = List.of(getLeg(GCT_AGENCY_ID, null, 1));
    calculateFare(legs, usDollars(3.49f));
  }

  @Test
  void fromCobbTransfers() {
    List<Leg> rides = List.of(getLeg(COBB_AGENCY_ID, 0), getLeg(MARTA_AGENCY_ID, 1));
    calculateFare(rides, DEFAULT_TEST_RIDE_PRICE);

    // Local to express
    rides = List.of(getLeg(COBB_AGENCY_ID, 0), getLeg(COBB_AGENCY_ID, "101", 1));
    calculateFare(rides, DEFAULT_TEST_RIDE_PRICE.plus(usDollars(1)));

    rides = List.of(getLeg(COBB_AGENCY_ID, 0), getLeg(XPRESS_AGENCY_ID, 1));
    calculateFare(rides, DEFAULT_TEST_RIDE_PRICE.plus(usDollars(1.5f)));

    // Express to local
    rides = List.of(getLeg(COBB_AGENCY_ID, "101", 0), getLeg(COBB_AGENCY_ID, 1));
    calculateFare(rides, DEFAULT_TEST_RIDE_PRICE.plus(usDollars(1)));

    rides = List.of(getLeg(COBB_AGENCY_ID, "101", 0), getLeg(GCT_AGENCY_ID, "102", 1));
    calculateFare(rides, DEFAULT_TEST_RIDE_PRICE.plus(DEFAULT_TEST_RIDE_PRICE).plus(usDollars(3)));

    // Local to circulator to express
    rides = List.of(
      getLeg(COBB_AGENCY_ID, 0),
      getLeg(COBB_AGENCY_ID, "BLUE", 1),
      getLeg(COBB_AGENCY_ID, "101", 1)
    );
    calculateFare(rides, DEFAULT_TEST_RIDE_PRICE.plus(usDollars(1)));
  }

  @Test
  void fromGctTransfers() {
    List<Leg> rides = List.of(getLeg(GCT_AGENCY_ID, 0), getLeg(MARTA_AGENCY_ID, 1));
    calculateFare(rides, DEFAULT_TEST_RIDE_PRICE);
  }

  @Test
  void tooManyLegs() {
    List<Leg> rides = List.of(
      getLeg(MARTA_AGENCY_ID, 0),
      getLeg(MARTA_AGENCY_ID, 1),
      getLeg(MARTA_AGENCY_ID, 2),
      getLeg(MARTA_AGENCY_ID, 3),
      getLeg(MARTA_AGENCY_ID, 4),
      getLeg(MARTA_AGENCY_ID, 5)
    );
    calculateFare(rides, DEFAULT_TEST_RIDE_PRICE.plus(DEFAULT_TEST_RIDE_PRICE));

    rides = List.of(
      getLeg(MARTA_AGENCY_ID, 0),
      getLeg(MARTA_AGENCY_ID, 1),
      getLeg(GCT_AGENCY_ID, 2),
      getLeg(GCT_AGENCY_ID, 3),
      getLeg(MARTA_AGENCY_ID, 4),
      getLeg(COBB_AGENCY_ID, 5)
    );
    calculateFare(rides, DEFAULT_TEST_RIDE_PRICE.plus(DEFAULT_TEST_RIDE_PRICE));

    rides = List.of(
      getLeg(GCT_AGENCY_ID, 0),
      getLeg(MARTA_AGENCY_ID, 1),
      getLeg(MARTA_AGENCY_ID, 2),
      getLeg(MARTA_AGENCY_ID, 3)
    );
    calculateFare(rides, DEFAULT_TEST_RIDE_PRICE);

    rides = List.of(
      getLeg(GCT_AGENCY_ID, 0),
      getLeg(MARTA_AGENCY_ID, 1),
      getLeg(MARTA_AGENCY_ID, 2),
      getLeg(MARTA_AGENCY_ID, 3),
      // new transfer - only got 3 from GCT
      getLeg(MARTA_AGENCY_ID, 4)
    );
    calculateFare(rides, DEFAULT_TEST_RIDE_PRICE.plus(DEFAULT_TEST_RIDE_PRICE));

    rides = List.of(
      getLeg(MARTA_AGENCY_ID, 0),
      getLeg(MARTA_AGENCY_ID, 1),
      getLeg(MARTA_AGENCY_ID, 2),
      getLeg(GCT_AGENCY_ID, 3),
      getLeg(GCT_AGENCY_ID, 4)
    );
    calculateFare(rides, DEFAULT_TEST_RIDE_PRICE);
  }

  @Test
  void expiredTransfer() {
    List<Leg> rides = List.of(
      getLeg(MARTA_AGENCY_ID, 0),
      getLeg(MARTA_AGENCY_ID, 1),
      getLeg(MARTA_AGENCY_ID, 181),
      getLeg(MARTA_AGENCY_ID, 179)
    );
    calculateFare(rides, DEFAULT_TEST_RIDE_PRICE.plus(DEFAULT_TEST_RIDE_PRICE));

    rides = List.of(
      getLeg(MARTA_AGENCY_ID, 0),
      getLeg(GCT_AGENCY_ID, 1),
      getLeg(GCT_AGENCY_ID, 181),
      getLeg(MARTA_AGENCY_ID, 181 + 178),
      getLeg(MARTA_AGENCY_ID, 181 + 179)
    );
    calculateFare(rides, DEFAULT_TEST_RIDE_PRICE.plus(DEFAULT_TEST_RIDE_PRICE));
  }

  @Test
  void useStreetcar() {
    var STREETCAR_PRICE = DEFAULT_TEST_RIDE_PRICE.minus(usDollars(1));
    List<Leg> rides = List.of(
      getLeg(MARTA_AGENCY_ID, 0),
      getLeg(MARTA_AGENCY_ID, "atlsc", 1),
      getLeg(MARTA_AGENCY_ID, 2),
      getLeg(MARTA_AGENCY_ID, 3),
      getLeg(MARTA_AGENCY_ID, 4)
    );
    calculateFare(rides, DEFAULT_TEST_RIDE_PRICE.plus(STREETCAR_PRICE));

    rides = List.of(
      getLeg(COBB_AGENCY_ID, 0),
      getLeg(MARTA_AGENCY_ID, "atlsc", 1),
      getLeg(COBB_AGENCY_ID, "101", 2)
    );
    calculateFare(rides, DEFAULT_TEST_RIDE_PRICE.plus(usDollars(1)).plus(STREETCAR_PRICE));
  }

  @Test
  void fullItinerary() {
    var itin = createItinerary(MARTA_AGENCY_ID, "1", 0);
    var fares = atlFareService.calculateFares(itin);
    assertNotNull(fares);
    assertTrue(fares.getLegProducts().isEmpty());
    var itineraryProducts = fares.getItineraryProducts();
    assertFalse(itineraryProducts.isEmpty());
    var fp = itineraryProducts
      .stream()
      .filter(p -> p.name().equals("regular"))
      .findAny()
      .get();
    assertEquals(Money.usDollars(3.49f), fp.price());
  }

  /**
   * These tests are designed to specifically validate ATL fares. Since these fares are hard-coded,
   * it is acceptable to make direct calls to the ATL fare service with predefined routes. Where the
   * default fare is applied a test substitute
   * {@link AtlantaFareServiceTest#DEFAULT_TEST_RIDE_PRICE} is used. This will be the same for all
   * cash fare types except when overriden above.
   */
  private static void calculateFare(List<Leg> rides, Money expectedFare) {
    var fare = atlFareService.calculateFaresForType(USD, FareType.electronicRegular, rides, null);
    assertEquals(
      expectedFare,
      fare
        .getItineraryProducts()
        .stream()
        .filter(fp -> fp.name().equals(FareType.electronicRegular.name()))
        .findFirst()
        .get()
        .price()
    );

    var fareProducts = fare
      .getItineraryProducts()
      .stream()
      .filter(fp -> fp.id().getId().equals(FareType.electronicRegular.name()))
      .toList();

    assertEquals(1, fareProducts.size());
    var fp = fareProducts.get(0);
    assertEquals(expectedFare, fp.price());
  }

  private static Leg getLeg(String agencyId, long startTimeMins) {
    return createLeg(agencyId, "-1", startTimeMins);
  }

  private static Leg getLeg(String agencyId, String shortName, long startTimeMins) {
    return createLeg(agencyId, shortName, startTimeMins);
  }

  private static Leg createLeg(String agencyId, String shortName, long startTimeMins) {
    final var itin = createItinerary(agencyId, shortName, startTimeMins);
    return itin.legs().get(0);
  }

  private static Itinerary createItinerary(String agencyId, String shortName, long startTimeMins) {
    var siteRepositoryBuilder = SiteRepository.of();
    Agency agency = Agency.of(new FeedScopedId(FEED_ID, agencyId))
      .withName(agencyId)
      .withTimezone(ZoneIds.NEW_YORK.getId())
      .build();

    // Set up stops
    RegularStop firstStop = siteRepositoryBuilder
      .regularStop(new FeedScopedId(FEED_ID, "1"))
      .withCoordinate(new WgsCoordinate(1, 1))
      .withName(new NonLocalizedString("first stop"))
      .build();
    RegularStop lastStop = siteRepositoryBuilder
      .regularStop(new FeedScopedId(FEED_ID, "2"))
      .withCoordinate(new WgsCoordinate(1, 2))
      .withName(new NonLocalizedString("last stop"))
      .build();

    FeedScopedId routeFeedScopeId = new FeedScopedId(FEED_ID, "123");
    Route route = Route.of(routeFeedScopeId)
      .withAgency(agency)
      .withShortName(shortName)
      .withLongName(new NonLocalizedString("123"))
      .withMode(TransitMode.BUS)
      .build();

    int start = (int) (T11_00 + startTimeMins * 60);
    int end = (int) (T11_00 + (startTimeMins + 12) * 60);
    return newItinerary(Place.forStop(firstStop), start)
      .bus(route, 1, start, end, Place.forStop(lastStop))
      .build();
  }

  private static void assertFareForType(FareType fareType, List<Leg> rides, Money expectedFare) {
    var fare = atlFareService.calculateFaresForType(USD, fareType, rides, null);

    var fareProducts = fare
      .getItineraryProducts()
      .stream()
      .filter(fp -> fp.name().equals(fareType.name()))
      .toList();

    assertEquals(1, fareProducts.size());
    assertEquals(expectedFare, fareProducts.get(0).price());
  }

  @Test
  void electronicPaymentTypes() {
    List<Leg> rides = List.of(getLeg(MARTA_AGENCY_ID, 0), getLeg(MARTA_AGENCY_ID, 30));

    for (FareType fareType : List.of(
      FareType.electronicRegular,
      FareType.electronicSenior,
      FareType.electronicYouth,
      FareType.electronicSpecial
    )) {
      assertFareForType(fareType, rides, DEFAULT_TEST_RIDE_PRICE);
    }
  }

  @Test
  void cashPaymentTypes() {
    List<Leg> rides = List.of(getLeg(MARTA_AGENCY_ID, 0), getLeg(MARTA_AGENCY_ID, 30));

    Money expectedFare = DEFAULT_TEST_RIDE_PRICE.plus(DEFAULT_TEST_RIDE_PRICE);

    for (FareType fareType : List.of(FareType.regular, FareType.senior, FareType.youth)) {
      assertFareForType(fareType, rides, expectedFare);
    }
  }

  @Test
  void cashPaymentAgencyTransfers() {
    List<Leg> cobbRides = List.of(getLeg(COBB_AGENCY_ID, 0), getLeg(COBB_AGENCY_ID, 30));

    assertFareForType(FareType.regular, cobbRides, DEFAULT_TEST_RIDE_PRICE);

    List<Leg> martaToCobb = List.of(getLeg(MARTA_AGENCY_ID, 0), getLeg(COBB_AGENCY_ID, 30));

    assertFareForType(
      FareType.regular,
      martaToCobb,
      DEFAULT_TEST_RIDE_PRICE.plus(DEFAULT_TEST_RIDE_PRICE)
    );
  }

  @Test
  void gctElectronicTransferRules() {
    List<Leg> rides = List.of(getLeg(GCT_AGENCY_ID, 0), getLeg(XPRESS_AGENCY_ID, 30));
    calculateFare(rides, usDollars(4.49f));

    rides = List.of(getLeg(GCT_AGENCY_ID, 0), getLeg(GCT_AGENCY_ID, "102", 30));
    calculateFare(rides, usDollars(5.49f));

    rides = List.of(getLeg(GCT_AGENCY_ID, "102", 0), getLeg(GCT_AGENCY_ID, "101", 30));
    calculateFare(rides, usDollars(5.49f));

    rides = List.of(getLeg(GCT_AGENCY_ID, "101", 0), getLeg(GCT_AGENCY_ID, "102", 30));
    calculateFare(rides, usDollars(5.49f));
  }

  @Test
  void xpressElectronicTransferRules() {
    List<Leg> rides = List.of(getLeg(COBB_AGENCY_ID, "101", 0), getLeg(XPRESS_AGENCY_ID, 30));
    calculateFare(rides, usDollars(4.49f));

    rides = List.of(
      getLeg(XPRESS_AGENCY_ID, 0),
      getLeg(COBB_AGENCY_ID, "101", 30),
      getLeg(MARTA_AGENCY_ID, 60)
    );
    calculateFare(rides, usDollars(7.98f));
  }

  @Test
  void cobbCashTransferRules() {
    List<Leg> rides = List.of(getLeg(COBB_AGENCY_ID, 0), getLeg(COBB_AGENCY_ID, "101", 30));
    assertFareForType(FareType.regular, rides, usDollars(4.49f));

    rides = List.of(getLeg(COBB_AGENCY_ID, "101", 0), getLeg(COBB_AGENCY_ID, 30));
    assertFareForType(FareType.regular, rides, usDollars(4.49f));

    rides = List.of(getLeg(COBB_AGENCY_ID, "101", 0), getLeg(COBB_AGENCY_ID, "101", 30));
    assertFareForType(FareType.regular, rides, usDollars(4.49f));
  }

  @Test
  void ineligibleAgencyTransfers() {
    List<Leg> rides = List.of(getLeg(GCT_AGENCY_ID, 0), getLeg(GCT_AGENCY_ID, 30));
    assertFareForType(FareType.regular, rides, usDollars(6.98f));

    rides = List.of(getLeg(XPRESS_AGENCY_ID, 0), getLeg(MARTA_AGENCY_ID, 30));
    assertFareForType(FareType.regular, rides, usDollars(6.98f));

    rides = List.of(getLeg(MARTA_AGENCY_ID, 0), getLeg(COBB_AGENCY_ID, "101", 30));
    assertFareForType(FareType.regular, rides, usDollars(7.98f));

    rides = List.of(getLeg(GCT_AGENCY_ID, 0), getLeg(COBB_AGENCY_ID, 30));
    calculateFare(rides, usDollars(6.98f));
  }

  private static class TestAtlantaFareService extends AtlantaFareService {

    public TestAtlantaFareService(Collection<FareRuleSet> regularFareRules) {
      super(regularFareRules);
    }

    @Override
    protected Money getLegPrice(Leg leg, FareType fareType, Collection<FareRuleSet> fareRules) {
      var routeShortName = leg.route().getShortName();
      if (routeShortName == null) {
        return DEFAULT_TEST_RIDE_PRICE;
      }
      routeShortName = leg.route().getShortName().toLowerCase();

      // Testing, return default test ride price.
      return switch (routeShortName) {
        case "101" -> DEFAULT_TEST_RIDE_PRICE.plus(usDollars(1));
        case "102" -> DEFAULT_TEST_RIDE_PRICE.plus(usDollars(2));
        case "atlsc" -> DEFAULT_TEST_RIDE_PRICE.minus(usDollars(1));
        case "blue", "green" -> Money.ZERO_USD;
        // free circulator
        default -> DEFAULT_TEST_RIDE_PRICE;
      };
    }
  }

  @Test
  void transferWindowBoundary() {
    List<Leg> rides = List.of(getLeg(MARTA_AGENCY_ID, 0), getLeg(MARTA_AGENCY_ID, 179));
    calculateFare(rides, usDollars(3.49f));

    rides = List.of(getLeg(MARTA_AGENCY_ID, 0), getLeg(MARTA_AGENCY_ID, 180));
    calculateFare(rides, usDollars(3.49f));

    rides = List.of(getLeg(MARTA_AGENCY_ID, 0), getLeg(MARTA_AGENCY_ID, 181));
    calculateFare(rides, usDollars(6.98f));
  }

  @Test
  void xpressNoonBoundary() {
    // First ride at 9:00 AM New York time.
    // XPRESS boards at 11:59 AM.
    List<Leg> rides = List.of(getLeg(MARTA_AGENCY_ID, 180), getLeg(XPRESS_AGENCY_ID, 359));
    calculateFare(rides, usDollars(3.49f));

    // XPRESS boards at exactly 12:00 PM.
    rides = List.of(getLeg(MARTA_AGENCY_ID, 180), getLeg(XPRESS_AGENCY_ID, 360));
    calculateFare(rides, usDollars(6.98f));
  }

  @Test
  void xpressAfternoonExitBoundary() {
    // First ride at 10:00 AM New York time.
    // Transfer expires at 1:00 PM.

    // XPRESS exits at 12:59 PM.
    List<Leg> rides = List.of(getLeg(MARTA_AGENCY_ID, 240), getLeg(XPRESS_AGENCY_ID, 407));
    calculateFare(rides, usDollars(3.49f));

    // XPRESS exits at exactly 1:00 PM.
    rides = List.of(getLeg(MARTA_AGENCY_ID, 240), getLeg(XPRESS_AGENCY_ID, 408));
    calculateFare(rides, usDollars(3.49f));

    // XPRESS exits at 1:01 PM.
    rides = List.of(getLeg(MARTA_AGENCY_ID, 240), getLeg(XPRESS_AGENCY_ID, 409));
    calculateFare(rides, usDollars(6.98f));
  }

  @Test
  void additionalCashTransferRestrictions() {
    List<Leg> rides = List.of(getLeg(MARTA_AGENCY_ID, 0), getLeg(XPRESS_AGENCY_ID, 30));

    assertFareForType(FareType.regular, rides, usDollars(6.98f));

    rides = List.of(getLeg(GCT_AGENCY_ID, 0), getLeg(GCT_AGENCY_ID, "102", 30));

    assertFareForType(FareType.regular, rides, usDollars(8.98f));
  }

  @Test
  void cobbToGctLocalTransfer() {
    List<Leg> rides = List.of(getLeg(COBB_AGENCY_ID, 0), getLeg(GCT_AGENCY_ID, 30));

    calculateFare(rides, usDollars(6.98f));
  }

  @Test
  void specialRideStartingTransfers() {
    List<Leg> rides = List.of(getLeg(COBB_AGENCY_ID, "BLUE", 0), getLeg(MARTA_AGENCY_ID, 30));

    calculateFare(rides, usDollars(3.49f));

    rides = List.of(getLeg(MARTA_AGENCY_ID, "atlsc", 0), getLeg(XPRESS_AGENCY_ID, 30));

    calculateFare(rides, usDollars(5.98f));
  }

  @Test
  void emptyLegList() {
    calculateFare(List.of(), Money.ZERO_USD);
  }

  @Test
  void gctLocalToZoneTwoExpress() {
    List<Leg> rides = List.of(getLeg(GCT_AGENCY_ID, 0), getLeg(GCT_AGENCY_ID, "101", 30));

    calculateFare(rides, usDollars(4.49f));
  }

  @Test
  void specialRidesDoNotConsumeTransferLimit() {
    List<Leg> rides = List.of(
      getLeg(MARTA_AGENCY_ID, 0),
      getLeg(COBB_AGENCY_ID, "BLUE", 15),
      getLeg(MARTA_AGENCY_ID, 30),
      getLeg(COBB_AGENCY_ID, "GREEN", 45),
      getLeg(MARTA_AGENCY_ID, "atlsc", 60),
      getLeg(MARTA_AGENCY_ID, 90),
      getLeg(MARTA_AGENCY_ID, 120),
      getLeg(MARTA_AGENCY_ID, 135),
      getLeg(MARTA_AGENCY_ID, 150)
    );

    calculateFare(rides.subList(0, rides.size() - 1), usDollars(5.98f));

    calculateFare(rides, usDollars(9.47f));
  }

    @Test
  void configuredFactoryLoadsGtfsFareRules() {
    var factory = configuredAtlantaFactory();

    assertInstanceOf(AtlantaFareServiceFactory.class, factory);

    var service = factory.makeFareService();

    assertInstanceOf(AtlantaFareService.class, service);
    assertLoadedGtfsFare(service);
  }

  @Test
  void actualFareLookupWithoutMatchingRules() {
    var attribute = FareAttribute.of(
      new FeedScopedId("other-feed", "test-fare")
    )
      .withPrice(usDollars(2.75f))
      .build();

    var rules = List.of(new FareRuleSet(attribute));
    var service = new AtlantaFareService(rules);

    var fare = service.calculateFaresForType(
      USD,
      FareType.regular,
      List.of(getLeg(MARTA_AGENCY_ID, 0)),
      rules
    );

    var products = fare
      .getItineraryProducts()
      .stream()
      .filter(p -> p.name().equals(FareType.regular.name()))
      .toList();

    assertEquals(1, products.size());
    assertEquals(Money.ZERO_USD, products.getFirst().price());
  }

  @Test
  void factorySerializationRoundTrip() {
    var original = configuredAtlantaFactory();

    var restored = serializationRoundTrip(
      original,
      FareServiceFactory.class
    );

    assertInstanceOf(AtlantaFareServiceFactory.class, restored);

    var service = restored.makeFareService();

    assertInstanceOf(AtlantaFareService.class, service);
    assertLoadedGtfsFare(service);
  }

  @Test
  void serviceSerializationRoundTrip() {
    var original = configuredAtlantaFactory().makeFareService();

    assertInstanceOf(Serializable.class, original);

    var restored = serializationRoundTrip(
      original,
      FareService.class
    );

    assertInstanceOf(AtlantaFareService.class, restored);
    assertLoadedGtfsFare(restored);
  }

    private static FareServiceFactory configuredAtlantaFactory() {
    var factory = FaresConfiguration.fromConfig(
      jsonNodeForTest("\"atlanta\"")
    );

    var attribute = FareAttribute.of(
      new FeedScopedId(FEED_ID, "test-fare")
    )
      .withPrice(usDollars(2.75f))
      .build();

    var rule = new FareRule();

    rule.setFare(attribute);
    rule.setRoute(getLeg(MARTA_AGENCY_ID, 0).route());

    var data = new FareRulesData();

    data.fareAttributes().add(attribute);
    data.fareRules().add(rule);

    factory.processGtfs(data);

    return factory;
  }

  private static void assertLoadedGtfsFare(FareService service) {
    var itinerary = createItinerary(MARTA_AGENCY_ID, "1", 0);
    var fares = service.calculateFares(itinerary);

    assertNotNull(fares);

    for (FareType fareType : FareType.values()) {
      var products = fares
        .getItineraryProducts()
        .stream()
        .filter(p -> p.name().equals(fareType.name()))
        .toList();

      assertEquals(1, products.size(), fareType.name());
      assertEquals(
        usDollars(2.75f),
        products.getFirst().price(),
        fareType.name()
      );
    }
  }

  private static <T> T serializationRoundTrip(
    T original,
    Class<T> type
  ) {
    byte[] bytes;

    try (var output = new Output(4096, -1)) {
      KryoBuilder.create().writeClassAndObject(output, original);
      bytes = output.toBytes();
    }

    try (var input = new Input(bytes)) {
      return type.cast(
        KryoBuilder.create().readClassAndObject(input)
      );
    }
  }
}
