package org.opentripplanner.ext.fares.service.gtfs.v1.custom;

import static org.opentripplanner.transit.model.basic.Money.ZERO_USD;
import static org.opentripplanner.transit.model.basic.Money.usDollars;

import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Currency;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.opentripplanner.core.model.i18n.I18NString;
import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.ext.fares.model.FareRuleSet;
import org.opentripplanner.ext.fares.service.gtfs.v1.DefaultFareService;
import org.opentripplanner.model.fare.FareMedium;
import org.opentripplanner.model.fare.FareOffer;
import org.opentripplanner.model.fare.FareProduct;
import org.opentripplanner.model.fare.ItineraryFare;
import org.opentripplanner.model.fare.RiderCategory;
import org.opentripplanner.model.plan.Leg;
import org.opentripplanner.routing.core.FareType;
import org.opentripplanner.transit.model.basic.Money;
import org.opentripplanner.transit.model.network.Route;

public class OrcaFareService extends DefaultFareService {

  /***
   * FareOfferExtended is used to store a FareOffer along with a separate start time that is used
   * for the validity period. This is intended to allow us to extend the expiry time without
   * affecting the FareOffer's start time, because that would cause the unique ID to change. The ID
   * needs to stay consistent to indicate that this isn't a new fare product that the user has to
   * buy.
   */
  private static class ExtendedFareOffer {

    public ZonedDateTime extendedStartTime;
    public FareOffer fareOffer;

    public ExtendedFareOffer(FareOffer fareOffer, ZonedDateTime extendedStartTime) {
      this.extendedStartTime = extendedStartTime;
      this.fareOffer = fareOffer;
    }

    public FareOffer fareOffer() {
      return fareOffer;
    }

    /**
     * Check if a FareOffer is valid at a given time based on the transfer window. For ORCA
     * transfers, fare products are valid for the MAX_TRANSFER_DISCOUNT_DURATION.
     */
    public boolean isValidAt(ZonedDateTime checkTime) {
      return this.extendedStartTime.plus(MAX_TRANSFER_DISCOUNT_DURATION).isAfter(checkTime);
    }
  }

  private static final Duration MAX_TRANSFER_DISCOUNT_DURATION = Duration.ofHours(2);
  private static final ZoneId COMMUNITY_TRANSIT_TIME_ZONE = ZoneId.of("America/Los_Angeles");
  private static final LocalDate COMMUNITY_TRANSIT_FREE_FARE_START = LocalDate.of(2026, 10, 1);
  private static final LocalDate COMMUNITY_TRANSIT_FREE_FARE_END = LocalDate.of(2026, 10, 9);

  public static final String COMM_TRANS_AGENCY_ID = "29";
  public static final String COMM_TRANS_FLEX_AGENCY_ID = "4969";
  public static final String KC_METRO_AGENCY_ID = "1";
  public static final String SOUND_TRANSIT_AGENCY_ID = "40";
  public static final String T_LINK_AGENCY_ID = "F1";
  public static final String EVERETT_TRANSIT_AGENCY_ID = "97";
  public static final String PIERCE_COUNTY_TRANSIT_AGENCY_ID = "3";
  public static final String SKAGIT_TRANSIT_AGENCY_ID = "e0e4541a-2714-487b-b30c-f5c6cb4a310f";
  public static final String SEATTLE_STREET_CAR_AGENCY_ID = "23";
  public static final String WASHINGTON_STATE_FERRIES_AGENCY_ID = "95";
  public static final String KITSAP_TRANSIT_AGENCY_ID = "20";
  public static final String WHATCOM_AGENCY_ID = "14";

  public static final String MONORAIL_AGENCY_ID = "96";
  public static final int ROUTE_TYPE_FERRY = 4;
  public static final String FEED_ID = "orca";
  private static final FareMedium ELECTRONIC_MEDIUM = new FareMedium(
    new FeedScopedId(FEED_ID, "electronic"),
    "electronic"
  );
  private static final FareMedium CASH_MEDIUM = new FareMedium(
    new FeedScopedId(FEED_ID, "cash"),
    "cash"
  );

  protected enum TransferType {
    ORCA_INTERAGENCY_TRANSFER,
    KCM_PAPER_TRANSFER,
    KT_PAPER_TRANSFER,
    SAME_AGENCY_TRANSFER,
    NO_TRANSFER,
  }

  protected enum RideType {
    COMM_TRANS_LOCAL_SWIFT,
    EVERETT_TRANSIT,
    KC_WATER_TAXI_VASHON_ISLAND,
    KC_WATER_TAXI_WEST_SEATTLE,
    KC_METRO,
    KITSAP_TRANSIT,
    KITSAP_TRANSIT_FAST_FERRY,
    PIERCE_COUNTY_TRANSIT,
    SKAGIT_TRANSIT,
    SEATTLE_STREET_CAR,
    SOUND_TRANSIT,
    SOUND_TRANSIT_BUS,
    SOUND_TRANSIT_SOUNDER,
    SOUND_TRANSIT_T_LINK,
    SOUND_TRANSIT_LINK,
    WASHINGTON_STATE_FERRIES,
    WHATCOM_LOCAL,
    WHATCOM_CROSS_COUNTY,
    SKAGIT_LOCAL,
    SKAGIT_CROSS_COUNTY,
    UNKNOWN,
    MONORAIL,
    LINK_SHUTTLE;

    public TransferType getTransferType(FareType fareType, ZonedDateTime startTime) {
      if (usesOrca(fareType) && this.permitsFreeTransfers(startTime)) {
        return TransferType.ORCA_INTERAGENCY_TRANSFER;
      } else if (this == KC_METRO || this == KITSAP_TRANSIT) {
        return TransferType.SAME_AGENCY_TRANSFER;
      }
      return TransferType.NO_TRANSFER;
    }

    /**
     * All transit agencies permit free transfers, apart from these.
     */
    public boolean permitsFreeTransfers(ZonedDateTime startTime) {
      return switch (this) {
        case
          WASHINGTON_STATE_FERRIES,
          SKAGIT_TRANSIT,
          WHATCOM_LOCAL,
          WHATCOM_CROSS_COUNTY,
          KITSAP_TRANSIT_FAST_FERRY,
          MONORAIL,
          SKAGIT_CROSS_COUNTY -> false;
        default -> true;
      };
    }

    public boolean agencyAcceptsOrca() {
      return switch (this) {
        case WHATCOM_LOCAL, WHATCOM_CROSS_COUNTY, SKAGIT_CROSS_COUNTY, SKAGIT_LOCAL -> false;
        default -> true;
      };
    }
  }

  static class TransferData {

    private Money transferDiscount;
    private ZonedDateTime transferStartTime;

    public Money getTransferDiscount() {
      if (this.transferDiscount == null) {
        return ZERO_USD;
      }
      return this.transferDiscount;
    }

    public Money getDiscountedLegPrice(Leg leg, Money legPrice) {
      if (transferStartTime != null) {
        var inFreeTransferWindow = inFreeTransferWindow(transferStartTime, leg.startTime());
        if (inFreeTransferWindow) {
          if (legPrice.greaterThan(transferDiscount)) {
            this.transferStartTime = leg.startTime();
            var discountedLegFare = legPrice.minus(this.transferDiscount);
            this.transferDiscount = legPrice;
            return discountedLegFare;
          }
          return Money.ZERO_USD;
        }
      }
      // Start a new transfer
      this.transferDiscount = legPrice;
      this.transferStartTime = leg.startTime();
      return legPrice;
    }
  }

  /**
   * Categorizes a leg based on various parameters. The classifications determine the various rules
   * and fares applied to the leg.
   *
   * @param leg Leg to be classified.
   * @return RideType classification
   */
  static RideType getRideType(Leg leg) {
    var agencyId = leg.agency().getId().getId();
    var route = leg.route();
    return switch (agencyId) {
      case COMM_TRANS_AGENCY_ID, COMM_TRANS_FLEX_AGENCY_ID -> {
        try {
          int routeId = Integer.parseInt(route.getShortName());
          if (routeId >= 500 && routeId < 600) {
            // CommTrans operates some ST routes.
            yield RideType.SOUND_TRANSIT_BUS;
          }
          if (route.getShortName().contains("Shuttle")) {
            yield RideType.LINK_SHUTTLE;
          }
          yield RideType.COMM_TRANS_LOCAL_SWIFT;
        } catch (NumberFormatException e) {
          yield RideType.COMM_TRANS_LOCAL_SWIFT;
        }
      }
      case KC_METRO_AGENCY_ID -> {
        try {
          int routeId = Integer.parseInt(route.getShortName());
          if (routeId >= 500 && routeId < 600) {
            yield RideType.SOUND_TRANSIT_BUS;
          }
        } catch (NumberFormatException ignored) {
          // Lettered routes exist, are not an error.
        }

        if ("973".equals(route.getShortName())) {
          yield RideType.KC_WATER_TAXI_WEST_SEATTLE;
        } else if ("975".equals(route.getShortName())) {
          yield RideType.KC_WATER_TAXI_VASHON_ISLAND;
        }
        if (route.getShortName().contains("Shuttle")) {
          yield RideType.LINK_SHUTTLE;
        }
        yield RideType.KC_METRO;
      }
      case PIERCE_COUNTY_TRANSIT_AGENCY_ID -> {
        try {
          int routeId = Integer.parseInt(route.getShortName());
          if (routeId >= 520 && routeId < 600) {
            // PierceTransit operates some ST routes. But 500 and 501 are PT routes.
            yield RideType.SOUND_TRANSIT_BUS;
          }
          yield RideType.PIERCE_COUNTY_TRANSIT;
        } catch (NumberFormatException e) {
          yield RideType.PIERCE_COUNTY_TRANSIT;
        }
      }
      case SOUND_TRANSIT_AGENCY_ID -> route.getShortName().contains("Shuttle")
        ? RideType.LINK_SHUTTLE
        : RideType.SOUND_TRANSIT;
      case EVERETT_TRANSIT_AGENCY_ID -> RideType.EVERETT_TRANSIT;
      case SKAGIT_TRANSIT_AGENCY_ID -> Set.of("80X", "90X").contains(route.getShortName())
        ? RideType.SKAGIT_CROSS_COUNTY
        : RideType.SKAGIT_LOCAL;
      case SEATTLE_STREET_CAR_AGENCY_ID -> RideType.SEATTLE_STREET_CAR;
      case WASHINGTON_STATE_FERRIES_AGENCY_ID -> RideType.WASHINGTON_STATE_FERRIES;
      case T_LINK_AGENCY_ID -> RideType.SOUND_TRANSIT_T_LINK;
      case KITSAP_TRANSIT_AGENCY_ID -> {
        if (route.getGtfsType() == ROUTE_TYPE_FERRY) {
          yield RideType.KITSAP_TRANSIT_FAST_FERRY;
        }
        yield RideType.KITSAP_TRANSIT;
      }
      case WHATCOM_AGENCY_ID -> "80X".equals(route.getShortName())
        ? RideType.WHATCOM_CROSS_COUNTY
        : RideType.WHATCOM_LOCAL;
      case MONORAIL_AGENCY_ID -> RideType.MONORAIL;
      default -> RideType.UNKNOWN;
    };
  }

  public OrcaFareService(Collection<FareRuleSet> regularFareRules) {
    addFareRules(FareType.regular, regularFareRules);
    addFareRules(FareType.senior, regularFareRules);
    addFareRules(FareType.youth, regularFareRules);
    addFareRules(FareType.electronicRegular, regularFareRules);
    addFareRules(FareType.electronicYouth, regularFareRules);
    addFareRules(FareType.electronicSpecial, regularFareRules);
    addFareRules(FareType.electronicSenior, regularFareRules);
  }

  /**
   * Define which discount fare should be applied based on the fare type. If the ride type is
   * unknown the discount fare can not be applied, use the default fare.
   */
  private Optional<Money> getLegFare(
    FareType fareType,
    RideType rideType,
    @Nullable Money defaultFare,
    Leg leg
  ) {
    if (rideType == null) {
      return Optional.ofNullable(defaultFare);
    }
    if (rideType == RideType.COMM_TRANS_LOCAL_SWIFT) {
      var date = leg.startTime().withZoneSameInstant(COMMUNITY_TRANSIT_TIME_ZONE).toLocalDate();
      if (
        !date.isBefore(COMMUNITY_TRANSIT_FREE_FARE_START) &&
        date.isBefore(COMMUNITY_TRANSIT_FREE_FARE_END)
      ) {
        return Optional.of(ZERO_USD);
      }
    }
    // Filter out agencies that don't accept ORCA from the electronic fare type
    if (usesOrca(fareType) && !rideType.agencyAcceptsOrca()) {
      return Optional.empty();
    }
    return switch (fareType) {
      case youth, electronicYouth -> getYouthFare(fareType, rideType);
      case electronicSpecial -> getLiftFare(rideType, defaultFare, leg);
      case electronicSenior, senior -> getSeniorFare(fareType, rideType, defaultFare, leg);
      case regular, electronicRegular -> getRegularFare(fareType, rideType, defaultFare, leg);
      default -> Optional.ofNullable(defaultFare);
    };
  }

  private static Optional<Money> optionalUSD(float amount) {
    return Optional.of(usDollars(amount));
  }

  /**
   * Apply regular discount fares. If the ride type cannot be matched the default fare is used.
   */
  private Optional<Money> getRegularFare(
    FareType fareType,
    RideType rideType,
    @Nullable Money defaultFare,
    Leg leg
  ) {
    Route route = leg.route();
    if (route == null) {
      return Optional.ofNullable(defaultFare);
    }
    return switch (rideType) {
      case KC_WATER_TAXI_VASHON_ISLAND -> usesOrca(fareType)
        ? optionalUSD(6.00f)
        : optionalUSD(7.00f);
      case KC_WATER_TAXI_WEST_SEATTLE -> usesOrca(fareType)
        ? optionalUSD(5.25f)
        : optionalUSD(6.25f);
      case WASHINGTON_STATE_FERRIES -> Optional.ofNullable(defaultFare).map(df ->
        getWashingtonStateFerriesFare(route.getLongName(), fareType, df)
      );
      case KC_METRO, SEATTLE_STREET_CAR, SOUND_TRANSIT_BUS, SOUND_TRANSIT_LINK -> optionalUSD(
        3.00f
      );
      case COMM_TRANS_LOCAL_SWIFT -> optionalUSD(2.50f);
      case EVERETT_TRANSIT, PIERCE_COUNTY_TRANSIT -> optionalUSD(2.00f);
      case
        WHATCOM_LOCAL,
        WHATCOM_CROSS_COUNTY,
        SKAGIT_LOCAL,
        SKAGIT_CROSS_COUNTY -> fareType.equals(FareType.electronicRegular)
        ? Optional.empty()
        : Optional.ofNullable(defaultFare);
      case MONORAIL -> optionalUSD(4.00f);
      default -> Optional.ofNullable(defaultFare);
    };
  }

  /**
   * Apply Orca lift discount fares based on the ride type.
   */
  private Optional<Money> getLiftFare(RideType rideType, @Nullable Money defaultFare, Leg leg) {
    var route = leg.route();
    if (route == null) {
      return Optional.ofNullable(defaultFare);
    }
    return switch (rideType) {
      case
        COMM_TRANS_LOCAL_SWIFT,
        KC_METRO,
        KC_WATER_TAXI_VASHON_ISLAND,
        KC_WATER_TAXI_WEST_SEATTLE,
        SOUND_TRANSIT,
        SOUND_TRANSIT_BUS,
        SOUND_TRANSIT_LINK,
        SOUND_TRANSIT_SOUNDER,
        SOUND_TRANSIT_T_LINK,
        KITSAP_TRANSIT,
        EVERETT_TRANSIT,
        PIERCE_COUNTY_TRANSIT,
        SEATTLE_STREET_CAR -> optionalUSD(1.00f);
      case MONORAIL -> optionalUSD(2.00f);
      case WASHINGTON_STATE_FERRIES -> Optional.ofNullable(defaultFare).map(df ->
        getWashingtonStateFerriesFare(route.getLongName(), FareType.electronicSpecial, df)
      );
      case KITSAP_TRANSIT_FAST_FERRY -> Optional.ofNullable(defaultFare).map(Money::half);
      case
        SKAGIT_LOCAL,
        SKAGIT_CROSS_COUNTY,
        WHATCOM_CROSS_COUNTY,
        WHATCOM_LOCAL -> Optional.empty();
      default -> Optional.ofNullable(defaultFare);
    };
  }

  /**
   * Apply senior discount fares based on the fare and ride types.
   */
  private Optional<Money> getSeniorFare(
    FareType fareType,
    RideType rideType,
    @Nullable Money defaultFare,
    Leg leg
  ) {
    var route = leg.route();
    if (route == null) {
      return Optional.ofNullable(defaultFare);
    }
    // Many agencies only provide senior discount if using ORCA
    return switch (rideType) {
      case COMM_TRANS_LOCAL_SWIFT, KC_METRO -> optionalUSD(1.00f);
      case SKAGIT_TRANSIT, WHATCOM_LOCAL, SKAGIT_LOCAL, EVERETT_TRANSIT -> optionalUSD(0.5f);
      case
        SOUND_TRANSIT,
        SOUND_TRANSIT_BUS,
        SOUND_TRANSIT_LINK,
        SOUND_TRANSIT_SOUNDER,
        SOUND_TRANSIT_T_LINK,
        PIERCE_COUNTY_TRANSIT,
        SEATTLE_STREET_CAR,
        KITSAP_TRANSIT -> optionalUSD(1f);
      case MONORAIL -> optionalUSD(2.00f);
      case KC_WATER_TAXI_VASHON_ISLAND -> optionalUSD(3f);
      case KC_WATER_TAXI_WEST_SEATTLE -> optionalUSD(2.5f);
      case KITSAP_TRANSIT_FAST_FERRY -> Optional.ofNullable(defaultFare).map(Money::half);
      // Discount specific to Skagit transit and not Orca.
      case WASHINGTON_STATE_FERRIES -> Optional.ofNullable(defaultFare).map(df ->
        getWashingtonStateFerriesFare(route.getLongName(), fareType, df)
      );
      case WHATCOM_CROSS_COUNTY, SKAGIT_CROSS_COUNTY -> Optional.ofNullable(defaultFare).map(
        Money::half
      );
      default -> Optional.ofNullable(defaultFare);
    };
  }

  /**
   * Apply youth discount fares based on the ride type. Youth ride free in Washington.
   */
  private Optional<Money> getYouthFare(FareType fareType, RideType rideType) {
    return switch (rideType) {
      case
        UNKNOWN,
        SKAGIT_TRANSIT,
        SKAGIT_LOCAL,
        SKAGIT_CROSS_COUNTY,
        LINK_SHUTTLE -> Optional.empty();
      case MONORAIL -> fareType == FareType.electronicYouth
        ? Optional.of(ZERO_USD)
        : optionalUSD(2.00f);
      default -> Optional.of(ZERO_USD);
    };
  }

  /**
   * Get the washington state ferries fare matching the route long name and fare type. If no match
   * is found, return the default fare.
   */
  private Money getWashingtonStateFerriesFare(
    I18NString routeLongName,
    FareType fareType,
    Money defaultFare
  ) {
    if (routeLongName == null || routeLongName.toString().isEmpty()) {
      return defaultFare;
    }

    return switch (fareType) {
      case youth, electronicYouth -> Money.ZERO_USD;
      case regular, electronicRegular, electronicSpecial -> defaultFare;
      case senior, electronicSenior -> defaultFare.half().roundDownToNearestFiveMinorUnits();
    };
  }

  /**
   * Get the ride price for a single leg. If testing, this class is being called directly so the
   * required agency cash values are not available therefore the default test price is used instead.
   */
  protected Optional<Money> getRidePrice(
    Leg leg,
    FareType fareType,
    Collection<FareRuleSet> fareRules
  ) {
    return calculateCost(fareType, List.of(leg), fareRules);
  }

  /**
   * Calculate the cost of a journey. Where free transfers are not permitted the cash price is used.
   * If free transfers are applicable, the most expensive discount fare across all legs is added to
   * the final cumulative price.
   * <p>
   * The computed fare for Orca card users takes into account real-time trip updates where
   * available, so that, for instance, when a leg on a long itinerary is delayed to begin after the
   * initial two hour window has expired, the calculated fare for that trip will be two one-way
   * fares instead of one.
   */
  @Override
  public ItineraryFare calculateFaresForType(
    Currency currency,
    FareType fareType,
    List<Leg> legs,
    Collection<FareRuleSet> fareRules
  ) {
    var fare = ItineraryFare.empty();
    var purchasedFareProducts = new ArrayList<ExtendedFareOffer>();
    for (Leg leg : legs) {
      RideType rideType = getRideType(leg);
      Optional<Money> singleLegPrice = getRidePrice(leg, FareType.regular, fareRules);
      Optional<Money> optionalLegFare = getLegFare(
        fareType,
        rideType,
        singleLegPrice.orElse(null),
        leg
      );
      if (optionalLegFare.isEmpty()) {
        // If there is no fare for this leg then skip the rest of the logic.
        continue;
      }
      Money legFare = optionalLegFare.get();

      if (legFare.equals(Money.ZERO_USD)) {
        var riderCategory = getRiderCategory(fareType);
        var zeroFareProduct = FareProduct.of(
          new FeedScopedId(FEED_ID, "freeFare"),
          "Free Fare",
          Money.ZERO_USD
        )
          .withCategory(riderCategory)
          .withMedium(usesOrca(fareType) ? ELECTRONIC_MEDIUM : CASH_MEDIUM)
          .build();

        var zeroFareOffer = FareOffer.of(leg.startTime(), zeroFareProduct);
        fare.addFareProduct(leg, zeroFareOffer);
        continue;
      }

      var validFareProducts = purchasedFareProducts
        .stream()
        .filter(fp -> fp.isValidAt(leg.startTime()))
        .toList();

      var transferType = rideType.getTransferType(fareType, leg.startTime());
      if (transferType == TransferType.ORCA_INTERAGENCY_TRANSFER) {
        // Important to get transfer discount before calculating next leg price
        var totalAlreadyPurchased = validFareProducts
          .stream()
          .reduce(
            ZERO_USD,
            (subtotal, el) -> subtotal.plus(el.fareOffer.fareProduct().price()),
            Money::plus
          );
        var additionalFareRequired = legFare.minus(totalAlreadyPurchased);

        // Create a new fare product for the additional fare required
        // We will include the dependencies with the FareOffer later
        // Which tells the frontend that this discounted price requires previously purchased tickets
        var riderCategory = getRiderCategory(fareType);
        var newFareProduct = FareProduct.of(
          new FeedScopedId(FEED_ID, UUID.randomUUID().toString()),
          "ORCA Fare",
          additionalFareRequired.isPositive() ? additionalFareRequired : Money.ZERO_USD
        )
          .withCategory(riderCategory)
          .withMedium(ELECTRONIC_MEDIUM)
          .build();

        // Dependencies will be populated later if there is a discount getting applied.
        Collection<FareProduct> dependencies = new ArrayList<>();
        if (!validFareProducts.isEmpty()) {
          // This transfer amount fare product represents the total cost of the leg
          // We copy the ID from a valid fare product that's already been purchased to indicate that the
          // Fare is not being paid again. The reason to include this is so that the transfer discount amount
          // can be shown.
          var newTransferAmountFareProduct = FareProduct.of(
            validFareProducts.getFirst().fareOffer.fareProduct().id(),
            "ORCA Fare",
            legFare
          )
            .withCategory(riderCategory)
            .withMedium(ELECTRONIC_MEDIUM)
            .build();
          fare.addFareProduct(
            leg,
            FareOffer.of(
              validFareProducts.getFirst().fareOffer.startTime(),
              newTransferAmountFareProduct
            )
          );

          dependencies.add(newTransferAmountFareProduct);
        }
        // Add the newly generated fare product that represents the portion already paid (transfer discount)
        var newFareOffer = FareOffer.of(leg.startTime(), newFareProduct, dependencies);
        fare.addFareProduct(leg, newFareOffer);
        purchasedFareProducts.add(new ExtendedFareOffer(newFareOffer, leg.startTime()));
        if (additionalFareRequired.isPositive()) {
          // Extend the validity period of the dependencies
          validFareProducts.forEach(vfp -> vfp.extendedStartTime = leg.startTime());
        }
      } else if (transferType == TransferType.SAME_AGENCY_TRANSFER) {
        // Generate medium ID for the agency's cash transfer
        var mediumId = "cash";
        var agencyTransferMedium = new FareMedium(new FeedScopedId(FEED_ID, mediumId), mediumId);
        var agencySpecificFareProduct = FareProduct.of(
          new FeedScopedId(FEED_ID, mediumId),
          String.format("%s Cash Transfer", leg.agency().getName()),
          legFare
        );

        // Look for existing fare products with this medium ID
        var validAgencyFareProducts = validFareProducts
          .stream()
          .map(ExtendedFareOffer::fareOffer)
          .filter(fp -> fp.fareProduct().medium().equals(agencyTransferMedium))
          .filter(fp -> fp.fareProduct().name().equals(agencySpecificFareProduct.name()))
          .toList();

        // Check if we have any valid agency transfer products
        var hasValidTransfer = !validAgencyFareProducts.isEmpty();

        if (!hasValidTransfer) {
          // Create a new fare product for this agency transfer
          var riderCategory = getRiderCategory(fareType);
          var newFareProduct = agencySpecificFareProduct
            .withCategory(riderCategory)
            .withMedium(agencyTransferMedium)
            .build();

          var newFareOffer = FareOffer.of(leg.startTime(), newFareProduct);
          fare.addFareProduct(leg, newFareOffer);
          purchasedFareProducts.add(new ExtendedFareOffer(newFareOffer, leg.startTime()));
        } else {
          fare.addFareProduct(leg, validAgencyFareProducts.getFirst());
        }
      } else {
        // Create a generic fare product for this leg
        var riderCategory = getRiderCategory(fareType);
        var genericFareProduct = FareProduct.of(
          new FeedScopedId(FEED_ID, String.format("%sFare", leg.agency().getName())),
          String.format("%s Fare", leg.agency().getName()),
          legFare
        )
          .withCategory(riderCategory)
          .withMedium(usesOrca(fareType) ? ELECTRONIC_MEDIUM : CASH_MEDIUM)
          .build();

        var genericFareOffer = FareOffer.of(leg.startTime(), genericFareProduct);
        fare.addFareProduct(leg, genericFareOffer);
      }
    }
    return fare;
  }

  /**
   * In the base class only the rules for a specific feed are selected and then passed to the fare
   * engine, however here we want to explicitly compute fares across feed boundaries.
   */
  @Nullable
  @Override
  protected Collection<FareRuleSet> fareRulesForFeed(FareType fareType, String feedId) {
    return fareRulesPerType.get(fareType);
  }

  /**
   * Disables functionality grouping legs by their feed. This ensures we can calculate transfers
   * between agencies/feeds.
   */
  @Override
  protected Map<String, List<Leg>> fareLegsByFeed(List<Leg> fareLegs) {
    return Map.of(FEED_ID, fareLegs);
  }

  /**
   * Check if trip falls within the transfer time window.
   */
  private static boolean inFreeTransferWindow(
    ZonedDateTime freeTransferStartTime,
    ZonedDateTime currentLegStartTime
  ) {
    // If there is no free transfer, then return false.
    if (freeTransferStartTime == null) {
      return false;
    }
    Duration duration = Duration.between(freeTransferStartTime, currentLegStartTime);
    return duration.compareTo(MAX_TRANSFER_DISCOUNT_DURATION) < 0;
  }

  /**
   * Define Orca fare types.
   */
  private static boolean usesOrca(FareType fareType) {
    return (
      fareType.equals(FareType.electronicSpecial) ||
      fareType.equals(FareType.electronicSenior) ||
      fareType.equals(FareType.electronicRegular) ||
      fareType.equals(FareType.electronicYouth)
    );
  }

  private static RiderCategory getRiderCategory(FareType fareType) {
    var splitFareType = fareType.toString().split("electronic");
    String name;
    if (splitFareType.length > 1) {
      name = splitFareType[1].toLowerCase();
    } else {
      name = fareType.toString();
    }
    return RiderCategory.of(new FeedScopedId(FEED_ID, name)).withName(name).build();
  }
}
