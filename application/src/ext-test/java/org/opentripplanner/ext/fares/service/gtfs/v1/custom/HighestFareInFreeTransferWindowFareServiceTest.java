package org.opentripplanner.ext.fares.service.gtfs.v1.custom;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.opentripplanner.core.model.id.FeedScopedIdForTestFactory.id;
import static org.opentripplanner.model.plan.TestItineraryBuilder.newItinerary;
import static org.opentripplanner.standalone.config.framework.json.JsonSupport.jsonNodeForTest;
import static org.opentripplanner.transit.model._data.TransitRepositoryForTest.FEED_ID;

import com.esotericsoftware.kryo.io.Input;
import com.esotericsoftware.kryo.io.Output;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.opentripplanner.core.model.i18n.NonLocalizedString;
import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.ext.fares.FaresConfiguration;
import org.opentripplanner.ext.fares.model.FareAttribute;
import org.opentripplanner.ext.fares.model.FareRule;
import org.opentripplanner.ext.fares.model.FareRuleSet;
import org.opentripplanner.ext.fares.model.FareRulesData;
import org.opentripplanner.model.fare.FareProduct;
import org.opentripplanner.model.plan.Itinerary;
import org.opentripplanner.model.plan.PlanTestConstants;
import org.opentripplanner.routing.fares.FareService;
import org.opentripplanner.routing.fares.FareServiceFactory;
import org.opentripplanner.routing.graph.kryosupport.KryoBuilder;
import org.opentripplanner.transit.model.basic.Money;
import org.opentripplanner.transit.model.basic.TransitMode;
import org.opentripplanner.transit.model.network.Route;
import org.opentripplanner.transit.model.organization.Agency;

class HighestFareInFreeTransferWindowFareServiceTest implements PlanTestConstants {

  static Agency agency = Agency.of(id("agency"))
    .withName("Houston")
    .withTimezone("America/Chicago")
    .build();

  private static final Duration DEFAULT_WINDOW = Duration.ofMinutes(150);
  private static final int DEFAULT_WINDOW_SECONDS = (int) DEFAULT_WINDOW.toSeconds();
  private static final int RIDE_SECONDS = 60;

  private static final Money ONE_DOLLAR = Money.usDollars(1);
  private static final Money TWO_DOLLARS = Money.usDollars(2);
  private static final Money THREE_DOLLARS = Money.usDollars(3);

  private static final Route ONE_DOLLAR_ROUTE = route("one", "Route with one dollar fare");
  private static final Route TWO_DOLLAR_ROUTE = route("two", "Route with two dollar fare");
  private static final Route THREE_DOLLAR_ROUTE = route("three", "Route with three dollar fare");
  private static final Route FREE_ROUTE = route("free", "Route with a zero fare");
  private static final Route ROUTE_WITHOUT_FARE = route("no-fare", "Route without a fare rule");

  private static final String CUSTOM_CONFIG = """
  {
    "type": "highestFareInFreeTransferWindow",
    "freeTransferWindow": "30m",
    "analyzeInterlinedTransfers": true
  }
  """;

  @ParameterizedTest(name = "[{index}] {0}")
  @MethodSource("createTestCases")
  public void canCalculateFare(
    // used to create parameterized test name
    String testCaseName,
    FareService fareService,
    Itinerary i,
    Money expectedFare
  ) {
    var fares = fareService.calculateFares(i);
    assertFalse(fares.getItineraryProducts().isEmpty());

    var prices = fares.getItineraryProducts().stream().map(FareProduct::price).toList();
    assertEquals(List.of(expectedFare), prices);
  }

  private static List<Arguments> createTestCases() {
    List<Arguments> args = new ArrayList<>();

    // create routes
    Route routeA = route("A", "Route with one dollar fare");
    Route routeB = route("B", "Route with one dollar fare");
    Route routeC = route("C", "Route with two dollar fare");

    // create fare attributes and rules
    List<FareRuleSet> defaultFareRules = new ArrayList<>();

    // $1 fares
    var oneDollar = Money.usDollars(1.0f);
    FareAttribute oneDollarFareAttribute = FareAttribute.of(
      new FeedScopedId(FEED_ID, "oneDollarAttribute")
    )
      .withPrice(oneDollar)
      .build();
    FareRuleSet oneDollarRouteBasedFares = new FareRuleSet(oneDollarFareAttribute);
    oneDollarRouteBasedFares.addRoute(routeA.getId());
    oneDollarRouteBasedFares.addRoute(routeB.getId());
    defaultFareRules.add(oneDollarRouteBasedFares);

    // $2 fares
    var twoDollars = Money.usDollars(2.0f);
    FareAttribute twoDollarFareAttribute = FareAttribute.of(
      new FeedScopedId(FEED_ID, "twoDollarAttribute")
    )
      .withPrice(twoDollars)
      .build();

    FareRuleSet twoDollarRouteBasedFares = new FareRuleSet(twoDollarFareAttribute);
    twoDollarRouteBasedFares.addRoute(routeC.getId());
    defaultFareRules.add(twoDollarRouteBasedFares);

    FareService defaultFareService = new HighestFareInFreeTransferWindowFareService(
      defaultFareRules,
      Duration.ofMinutes(150),
      false
    );

    // a single transit leg should calculate default fare
    Itinerary singleTransitLegPath = newItinerary(A, T11_06)
      .bus(routeA, 1, T11_06, T11_12, B)
      .build();

    args.add(
      Arguments.of("Single transit leg", defaultFareService, singleTransitLegPath, oneDollar)
    );

    // a two transit leg itinerary with same route costs within free-transfer window should calculate default fare
    Itinerary twoTransitLegPath = newItinerary(A, 30)
      .bus(routeA, 1, 30, 60, B)
      .bus(routeB, 2, 90, 120, C)
      .build();

    args.add(
      Arguments.of(
        "Two transit legs in free transfer window",
        defaultFareService,
        twoTransitLegPath,
        oneDollar
      )
    );

    // a two transit leg itinerary where the first route costs more than the second route, but both are within
    // the free transfer window should calculate the first route cost
    Itinerary twoTransitLegFirstRouteCostsTwoDollarsPath = newItinerary(A, 30)
      .bus(routeC, 1, 30, 60, B)
      .bus(routeB, 2, 90, 120, C)
      .build();

    args.add(
      Arguments.of(
        "Two transit legs in free transfer window, first leg more expensive",
        defaultFareService,
        twoTransitLegFirstRouteCostsTwoDollarsPath,
        twoDollars
      )
    );

    // a two transit leg itinerary where the second route costs more than the first route, but both are within
    // the free transfer window should calculate the second route cost
    Itinerary twoTransitLegSecondRouteCostsTwoDollarsPath = newItinerary(A, 30)
      .bus(routeB, 1, 30, 60, B)
      .bus(routeC, 2, 90, 120, C)
      .build();
    args.add(
      Arguments.of(
        "Two transit legs in free transfer window, second leg more expensive",
        defaultFareService,
        twoTransitLegSecondRouteCostsTwoDollarsPath,
        twoDollars
      )
    );

    // a two transit leg itinerary with same route costs but where the second leg begins after the free transfer
    // window should calculate double the default fare
    Itinerary twoTransitLegSecondRouteHappensAfterFreeTransferWindowPath = newItinerary(A, 30)
      .bus(routeA, 1, 30, 60, B)
      .bus(routeB, 2, 10000, 10120, C)
      .build();
    args.add(
      Arguments.of(
        "Two transit legs, second leg starts outside free transfer window",
        defaultFareService,
        twoTransitLegSecondRouteHappensAfterFreeTransferWindowPath,
        oneDollar.plus(oneDollar)
      )
    );

    // a three transit leg itinerary with same route costs but where the second leg begins after the free transfer
    // window, but the third leg is within the second free transfer window should calculate double the default fare
    Itinerary threeTransitLegSecondRouteHappensAfterFreeTransferWindowPath = newItinerary(A, 30)
      .bus(routeA, 1, 30, 60, B)
      .bus(routeB, 2, 10000, 10120, C)
      .bus(routeA, 3, 10150, 10180, D)
      .build();
    args.add(
      Arguments.of(
        "Three transit legs, second leg starts outside free transfer window, third leg within second free transfer window",
        defaultFareService,
        threeTransitLegSecondRouteHappensAfterFreeTransferWindowPath,
        oneDollar.plus(oneDollar)
      )
    );

    // a three transit leg itinerary with same route costs but where each leg begins after the free transfer window,
    // should calculate triple the default fare
    Itinerary threeTransitLegAllOutsideFreeTransferWindowPath = newItinerary(A, 30)
      .bus(routeA, 1, 30, 60, B)
      .bus(routeB, 2, 10000, 10120, C)
      .bus(routeA, 3, 20000, 20180, D)
      .build();
    args.add(
      Arguments.of(
        "Three transit legs, all starting outside free transfer window",
        defaultFareService,
        threeTransitLegAllOutsideFreeTransferWindowPath,
        oneDollar.plus(oneDollar).plus(oneDollar)
      )
    );

    // a two transit leg itinerary with an interlined transfer where the second route costs more than the first
    // route, but both are within the free transfer window should calculate the first route cost
    Itinerary twoTransitLegInterlinedSecondRouteCostsTwoDollarsPath = newItinerary(A, 30)
      .bus(routeB, 1, 30, 60, B)
      .staySeatedBus(routeC, 2, 90, 120, C)
      .build();
    args.add(
      Arguments.of(
        "Two interlined transit legs, second leg more expensive should calculate first leg fare with default config",
        defaultFareService,
        twoTransitLegInterlinedSecondRouteCostsTwoDollarsPath,
        oneDollar
      )
    );

    // a two transit leg itinerary with an interlined transfer where the second route costs more than the first
    // route, but both are within the free transfer window and the fare service is configured with the
    // analyzeInterlinedTransfers set to true should calculate the second route cost
    FareService fareServiceWithAnalyzedInterlinedTransfersConfig =
      new HighestFareInFreeTransferWindowFareService(
        defaultFareRules,
        Duration.ofMinutes(150),
        true
      );

    args.add(
      Arguments.of(
        "Two interlined transit legs, second leg more expensive should calculate second leg fare with alternate config",
        fareServiceWithAnalyzedInterlinedTransfersConfig,
        twoTransitLegInterlinedSecondRouteCostsTwoDollarsPath,
        twoDollars
      )
    );

    return args;
  }

  @Test
  void legStartingExactlyAtEndOfWindowIsFree() {
    var itinerary = newItinerary(A, 0)
      .bus(ONE_DOLLAR_ROUTE, 1, 0, RIDE_SECONDS, B)
      .bus(ONE_DOLLAR_ROUTE, 2, DEFAULT_WINDOW_SECONDS, DEFAULT_WINDOW_SECONDS + RIDE_SECONDS, C)
      .build();

    assertThat(prices(defaultService(), itinerary)).containsExactly(ONE_DOLLAR);
  }

  @Test
  void legStartingOneSecondAfterWindowIsCharged() {
    int start = DEFAULT_WINDOW_SECONDS + 1;
    var itinerary = newItinerary(A, 0)
      .bus(ONE_DOLLAR_ROUTE, 1, 0, RIDE_SECONDS, B)
      .bus(ONE_DOLLAR_ROUTE, 2, start, start + RIDE_SECONDS, C)
      .build();

    assertThat(prices(defaultService(), itinerary)).containsExactly(TWO_DOLLARS);
  }

  /** Only the boarding time decides if a leg is inside the window, not the alighting time. */
  @Test
  void legEndingAfterWindowIsFreeWhenBoardedInsideWindow() {
    var itinerary = newItinerary(A, 0)
      .bus(ONE_DOLLAR_ROUTE, 1, 0, RIDE_SECONDS, B)
      .bus(ONE_DOLLAR_ROUTE, 2, DEFAULT_WINDOW_SECONDS - 60, DEFAULT_WINDOW_SECONDS + 3600, C)
      .build();

    assertThat(prices(defaultService(), itinerary)).containsExactly(ONE_DOLLAR);
  }

  /** The window starts when the first leg is boarded, not when it ends. */
  @Test
  void windowIsMeasuredFromBoardingOfFirstLeg() {
    int firstLegEnd = 3600;
    int start = DEFAULT_WINDOW_SECONDS + 60;
    var itinerary = newItinerary(A, 0)
      .bus(ONE_DOLLAR_ROUTE, 1, 0, firstLegEnd, B)
      .bus(ONE_DOLLAR_ROUTE, 2, start, start + RIDE_SECONDS, C)
      .build();

    assertThat(prices(defaultService(), itinerary)).containsExactly(TWO_DOLLARS);
  }

  /**
   * The third leg starts within 150 minutes of the second leg, but after the window that was opened
   * by the first leg.
   */
  @Test
  void transferDoesNotExtendWindow() {
    var itinerary = newItinerary(A, 0)
      .bus(ONE_DOLLAR_ROUTE, 1, 0, RIDE_SECONDS, B)
      .bus(ONE_DOLLAR_ROUTE, 2, 6000, 6000 + RIDE_SECONDS, C)
      .bus(ONE_DOLLAR_ROUTE, 3, 12000, 12000 + RIDE_SECONDS, D)
      .build();

    assertThat(prices(defaultService(), itinerary)).containsExactly(TWO_DOLLARS);
  }

  /** There is currently no limit on the number of free transfers inside a window. */
  @Test
  void highestFareIsChargedOnceForManyTransfersInsideWindow() {
    var itinerary = newItinerary(A, 0)
      .bus(ONE_DOLLAR_ROUTE, 1, 0, 60, B)
      .bus(THREE_DOLLAR_ROUTE, 2, 600, 660, C)
      .bus(TWO_DOLLAR_ROUTE, 3, 1200, 1260, D)
      .bus(ONE_DOLLAR_ROUTE, 4, 1800, 1860, E)
      .bus(TWO_DOLLAR_ROUTE, 5, 2400, 2460, F)
      .build();

    assertThat(prices(defaultService(), itinerary)).containsExactly(THREE_DOLLARS);
  }

  @Test
  void highestFareOfEachWindowIsSummed() {
    var itinerary = newItinerary(A, 0)
      .bus(ONE_DOLLAR_ROUTE, 1, 0, 60, B)
      .bus(THREE_DOLLAR_ROUTE, 2, 600, 660, C)
      .bus(TWO_DOLLAR_ROUTE, 3, 10000, 10060, D)
      .bus(ONE_DOLLAR_ROUTE, 4, 10600, 10660, E)
      .build();

    assertThat(prices(defaultService(), itinerary)).containsExactly(Money.usDollars(5));
  }

  @Test
  void customWindowIsApplied() {
    var service = service(Duration.ofMinutes(30));
    int window = 30 * 60;

    var insideWindow = newItinerary(A, 0)
      .bus(ONE_DOLLAR_ROUTE, 1, 0, RIDE_SECONDS, B)
      .bus(ONE_DOLLAR_ROUTE, 2, window, window + RIDE_SECONDS, C)
      .build();
    assertThat(prices(service, insideWindow)).containsExactly(ONE_DOLLAR);

    var outsideWindow = newItinerary(A, 0)
      .bus(ONE_DOLLAR_ROUTE, 1, 0, RIDE_SECONDS, B)
      .bus(ONE_DOLLAR_ROUTE, 2, window + 1, window + 1 + RIDE_SECONDS, C)
      .build();
    assertThat(prices(service, outsideWindow)).containsExactly(TWO_DOLLARS);
  }

  @Test
  void cheapestMatchingFareIsUsedForSingleLeg() {
    var rules = List.of(
      fareRuleSet("expensive", THREE_DOLLARS, ONE_DOLLAR_ROUTE),
      fareRuleSet("cheap", ONE_DOLLAR, ONE_DOLLAR_ROUTE)
    );
    var service = new HighestFareInFreeTransferWindowFareService(rules, DEFAULT_WINDOW, false);

    assertThat(prices(service, singleLeg(ONE_DOLLAR_ROUTE))).containsExactly(ONE_DOLLAR);
  }

  @Test
  void legWithoutFareRuleIsIgnoredInTotal() {
    var itinerary = newItinerary(A, 0)
      .bus(TWO_DOLLAR_ROUTE, 1, 0, 60, B)
      .bus(ROUTE_WITHOUT_FARE, 2, 600, 660, C)
      .build();

    assertThat(prices(defaultService(), itinerary)).containsExactly(TWO_DOLLARS);
  }

  /**
   * Documents the current behavior: a leg without a fare still opens the free transfer window. The
   * two paid legs are less than 150 minutes apart, but the last one is more than 150 minutes after
   * the unpaid leg and is therefore charged again.
   */
  @Test
  void legWithoutFareRuleStartsWindow() {
    var itinerary = newItinerary(A, 0)
      .bus(ROUTE_WITHOUT_FARE, 1, 0, 60, B)
      .bus(ONE_DOLLAR_ROUTE, 2, 600, 660, C)
      .bus(ONE_DOLLAR_ROUTE, 3, 9300, 9360, D)
      .build();

    assertThat(prices(defaultService(), itinerary)).containsExactly(TWO_DOLLARS);
  }

  @Test
  void noFareProductWhenNoLegHasFareRule() {
    assertThat(prices(defaultService(), singleLeg(ROUTE_WITHOUT_FARE))).isEmpty();
  }

  @Test
  void noFareProductWhenTotalIsZero() {
    assertThat(prices(defaultService(), singleLeg(FREE_ROUTE))).isEmpty();
  }

  @Test
  void noFareProductWhenServiceHasNoFareRules() {
    var service = new HighestFareInFreeTransferWindowFareService(List.of(), DEFAULT_WINDOW, false);

    assertThat(prices(service, singleLeg(ONE_DOLLAR_ROUTE))).isEmpty();
  }

  @Test
  void noFareForItineraryWithoutTransit() {
    var itinerary = newItinerary(A, 0).walk(600, B).build();

    assertNull(defaultService().calculateFares(itinerary));
  }

  @Test
  void walkingBetweenTransitLegsDoesNotAffectFare() {
    var itinerary = newItinerary(A, 0)
      .walk(300, B)
      .bus(ONE_DOLLAR_ROUTE, 1, 600, 660, C)
      .walk(300, D)
      .bus(TWO_DOLLAR_ROUTE, 2, 1200, 1260, E)
      .build();

    assertThat(prices(defaultService(), itinerary)).containsExactly(TWO_DOLLARS);
  }

  @Test
  void factoryLoadsGtfsFaresWithDefaultConfig() {
    var factory = configuredFactory("\"highest-fare-in-free-transfer-window\"");

    assertInstanceOf(HighestFareInFreeTransferWindowFareServiceFactory.class, factory);
    assertLoadedService(factory.makeFareService(), DEFAULT_WINDOW, false);
  }

  @Test
  void factoryLoadsGtfsFaresWithCustomConfig() {
    var factory = configuredFactory(CUSTOM_CONFIG);

    assertLoadedService(factory.makeFareService(), Duration.ofMinutes(30), true);
  }

  @Test
  void factorySerializationRoundTrip() {
    var restored = serializationRoundTrip(
      configuredFactory(CUSTOM_CONFIG),
      FareServiceFactory.class
    );

    assertInstanceOf(HighestFareInFreeTransferWindowFareServiceFactory.class, restored);
    assertLoadedService(restored.makeFareService(), Duration.ofMinutes(30), true);
  }

  @Test
  void serviceSerializationRoundTrip() {
    var restored = serializationRoundTrip(
      configuredFactory(CUSTOM_CONFIG).makeFareService(),
      FareService.class
    );

    assertLoadedService(restored, Duration.ofMinutes(30), true);
  }

  private static HighestFareInFreeTransferWindowFareService defaultService() {
    return service(DEFAULT_WINDOW);
  }

  private static HighestFareInFreeTransferWindowFareService service(Duration window) {
    var rules = List.of(
      fareRuleSet("one", ONE_DOLLAR, ONE_DOLLAR_ROUTE),
      fareRuleSet("two", TWO_DOLLARS, TWO_DOLLAR_ROUTE),
      fareRuleSet("three", THREE_DOLLARS, THREE_DOLLAR_ROUTE),
      fareRuleSet("free", Money.ZERO_USD, FREE_ROUTE)
    );
    return new HighestFareInFreeTransferWindowFareService(rules, window, false);
  }

  private static FareAttribute fareAttribute(String id, Money price) {
    return FareAttribute.of(new FeedScopedId(FEED_ID, id)).withPrice(price).build();
  }

  private static FareRuleSet fareRuleSet(String id, Money price, Route route) {
    var ruleSet = new FareRuleSet(fareAttribute(id, price));
    ruleSet.addRoute(route.getId());
    return ruleSet;
  }

  private static Itinerary singleLeg(Route route) {
    return newItinerary(A, 0).bus(route, 1, 0, RIDE_SECONDS, B).build();
  }

  private static List<Money> prices(FareService service, Itinerary itinerary) {
    return service
      .calculateFares(itinerary)
      .getItineraryProducts()
      .stream()
      .map(FareProduct::price)
      .toList();
  }

  private static FareServiceFactory configuredFactory(String config) {
    var factory = FaresConfiguration.fromConfig(jsonNodeForTest(config));
    var data = new FareRulesData();
    addFare(data, "one", ONE_DOLLAR, ONE_DOLLAR_ROUTE);
    addFare(data, "two", TWO_DOLLARS, TWO_DOLLAR_ROUTE);
    factory.processGtfs(data);
    return factory;
  }

  private static void addFare(FareRulesData data, String id, Money price, Route route) {
    var attribute = fareAttribute(id, price);
    var rule = new FareRule();
    rule.setFare(attribute);
    rule.setRoute(route);
    data.fareAttributes().add(attribute);
    data.fareRules().add(rule);
  }

  private static void assertLoadedService(
    FareService fareService,
    Duration expectedWindow,
    boolean expectedAnalyzeInterlinedTransfers
  ) {
    var service = assertInstanceOf(HighestFareInFreeTransferWindowFareService.class, fareService);
    assertEquals(expectedWindow, service.freeTransferWindow());
    assertEquals(expectedAnalyzeInterlinedTransfers, service.analyzeInterlinedTransfers());
    assertThat(prices(service, singleLeg(ONE_DOLLAR_ROUTE))).containsExactly(ONE_DOLLAR);
    assertThat(prices(service, singleLeg(TWO_DOLLAR_ROUTE))).containsExactly(TWO_DOLLARS);
    assertThat(prices(service, singleLeg(ROUTE_WITHOUT_FARE))).isEmpty();
  }

  private static <T> T serializationRoundTrip(T original, Class<T> type) {
    byte[] bytes;
    try (var output = new Output(4096, -1)) {
      KryoBuilder.create().writeClassAndObject(output, original);
      bytes = output.toBytes();
    }
    try (var input = new Input(bytes)) {
      return type.cast(KryoBuilder.create().readClassAndObject(input));
    }
  }

  private static Route route(String id, String name) {
    NonLocalizedString lName = new NonLocalizedString(name);
    return Route.of(id(id))
      .withLongName(lName)
      .withAgency(agency)
      .withMode(TransitMode.BUS)
      .build();
  }
}
