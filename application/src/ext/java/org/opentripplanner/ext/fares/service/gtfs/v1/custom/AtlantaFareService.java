package org.opentripplanner.ext.fares.service.gtfs.v1.custom;

import static org.opentripplanner.transit.model.basic.Money.ZERO_USD;
import static org.opentripplanner.transit.model.basic.Money.usDollars;

import com.google.common.collect.ArrayListMultimap;
import com.google.common.collect.Multimap;
import java.time.Duration;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Currency;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import javax.annotation.Nullable;
import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.ext.fares.model.FareRuleSet;
import org.opentripplanner.ext.fares.service.gtfs.v1.DefaultFareService;
import org.opentripplanner.model.fare.FareProduct;
import org.opentripplanner.model.fare.ItineraryFare;
import org.opentripplanner.model.plan.Leg;
import org.opentripplanner.routing.core.FareType;
import org.opentripplanner.transit.model.basic.Money;
import org.opentripplanner.transit.model.network.Route;

public class AtlantaFareService extends DefaultFareService {

  private static final ZoneId NEW_YORK_ZONE_ID = ZoneId.of("America/New_York");
  private static final Duration TRANSFER_WINDOW = Duration.ofHours(3);
  public static final String COBB_AGENCY_ID = "2";
  public static final String XPRESS_AGENCY_ID = "6";
  public static final String MARTA_AGENCY_ID = "5";
  public static final String GCT_AGENCY_ID = "4";
  public static final Set<String> COBB_FREE_RIDE_SHORT_NAMES = Set.of("blue", "green");
  private static final String FEED_ID = "atlanta";

  private enum TransferType {
    /// Ends this transfer entirely.
    END_TRANSFER,
    /// Effectively no transfer, but don't invalidate this transfer
    NO_TRANSFER,
    /// Transfer is free
    FREE_TRANSFER,
    /// Transfer has a set upcharge
    TRANSFER_WITH_UPCHARGE,
    /// Transfer pays difference between default fares
    TRANSFER_PAY_DIFFERENCE,
  }

  private enum RideType {
    FREE_RIDE,
    MARTA,
    COBB_LOCAL,
    COBB_EXPRESS("100", "101", "102"),
    GCT_LOCAL,
    GCT_EXPRESS_Z1("102", "103a", "110", "swpr"),
    GCT_EXPRESS_Z2("101", "103"),
    XPRESS_MORNING,
    XPRESS_AFTERNOON,
    STREETCAR("atlsc");

    private final Set<String> routeNames;

    RideType(String... members) {
      this.routeNames = Arrays.stream(members).map(String::toLowerCase).collect(Collectors.toSet());
    }

    public boolean routeNamesContains(@Nullable String s) {
      if (s == null) {
        return false;
      }
      return routeNames.contains(s.toLowerCase());
    }
  }

  private static class ATLTransfer {

    List<Leg> legs = new ArrayList<>();
    Multimap<FareType, Money> fares = ArrayListMultimap.create();
    final FareType fareType;
    final Currency currency;
    Money lastFareWithTransfer;
    int maxRides;
    Duration transferWindow;

    public ATLTransfer(Currency currency, FareType fareType) {
      this.fareType = fareType;
      this.currency = currency;
    }

    /**
     * Adds a leg to this transfer.
     *
     * @param leg         Ride to be added
     * @param defaultFare Default fare to use for transfer calculations (usually from GTFS)
     * @return Whether the added ride is valid or not. If invalid, then this transfer has ended and
     *         a new one is needed for the ride.
     */
    public boolean addLeg(Leg leg, Money defaultFare) {
      // A transfer will always contain at least one ride.
      RideType toRideType = classify(leg);
      if (legs.isEmpty()) {
        legs.add(leg);
        fares.put(fareType, defaultFare);
        lastFareWithTransfer = defaultFare;
        maxRides = getMaxTransfers(toRideType);
        transferWindow = TRANSFER_WINDOW;
        return true;
      }

      RideType fromRideType = classify(legs.getLast());
      TransferMeta transferClassification = classifyTransfer(
        toRideType,
        fromRideType,
        this.fareType
      );

      if (transferClassification.type() == TransferType.NO_TRANSFER) {
        fares.put(fareType, defaultFare);
        // Full fare is charged, but transfer is still valid.
        // Ride is not added to rides list since it doesn't count towards transfer limit.
        // NOTE: Rides and fares list will not always be in sync because of this.
        return true;
      }

      if (isTransferInvalid(transferClassification, leg)) {
        return false;
      }

      // All conditions below this point "use" the transfer, so we add the ride.
      legs.add(leg);
      Money transferCost = computeTransferCost(transferClassification, defaultFare);
      if (transferCost != null) {
        fares.put(fareType, transferCost);
        lastFareWithTransfer = defaultFare;
      }
      return true;
    }

    private boolean isTransferInvalid(TransferMeta transferClassification, Leg leg) {
      if (transferClassification.type() == TransferType.END_TRANSFER) {
        return true;
      }
      var transferStartTime = legs.getFirst().startTime();
      var transferUseTime = transferClassification.payOnExit() ? leg.endTime() : leg.startTime();
      return (
        transferUseTime.isAfter(transferStartTime.plus(transferWindow)) || legs.size() > maxRides
      );
    }

    @Nullable
    private Money computeTransferCost(TransferMeta transferClassification, Money defaultFare) {
      return switch (transferClassification.type()) {
        case FREE_TRANSFER -> Money.ofFractionalAmount(currency, 0);
        case TRANSFER_PAY_DIFFERENCE -> defaultFare.greaterThan(lastFareWithTransfer)
          ? defaultFare.minus(lastFareWithTransfer)
          : Money.ZERO_USD;
        case TRANSFER_WITH_UPCHARGE -> transferClassification.upcharge();
        default -> null;
      };
    }

    public Money getTotal() {
      return fares.get(fareType).stream().reduce(ZERO_USD, Money::plus);
    }
  }

  /**
   * Get the leg price for a single leg. If testing, this class is being called directly so the
   * required agency cash values are not available therefore the default test price is used instead.
   */
  protected Money getLegPrice(Leg leg, FareType fareType, Collection<FareRuleSet> fareRules) {
    return calculateCost(fareType, List.of(leg), fareRules).orElse(Money.ZERO_USD);
  }

  /**
   * Metadata describing how a transfer leg should be priced.
   *
   * @param type      Type of transfer
   * @param upcharge  Upcharge for the transfer
   * @param payOnExit Whether the fare is charged at end of leg
   */
  private record TransferMeta(TransferType type, Money upcharge, boolean payOnExit) {
    private TransferMeta(TransferType type) {
      this(type, Money.ZERO_USD, false);
    }
  }

  private static RideType classify(Leg ride) {
    Route route = ride.route();
    String shortName = route.getShortName();
    if (shortName != null) {
      shortName = shortName.toLowerCase();
    }

    return switch (route.getAgency().getId().getId()) {
      case COBB_AGENCY_ID -> classifyCobbRide(shortName);
      case XPRESS_AGENCY_ID -> classifyXpressRide(ride);
      case GCT_AGENCY_ID -> classifyGctRide(shortName);
      // Also catches MARTA_AGENCY_ID
      default -> RideType.STREETCAR.routeNamesContains(shortName)
        ? RideType.STREETCAR
        : RideType.MARTA;
    };
  }

  private static RideType classifyCobbRide(@Nullable String shortName) {
    if (RideType.COBB_EXPRESS.routeNamesContains(shortName)) {
      return RideType.COBB_EXPRESS;
    }
    if (shortName != null && COBB_FREE_RIDE_SHORT_NAMES.contains(shortName)) {
      return RideType.FREE_RIDE;
    }
    return RideType.COBB_LOCAL;
  }

  private static RideType classifyXpressRide(Leg ride) {
    long hours = ride.startTime().withZoneSameInstant(NEW_YORK_ZONE_ID).getHour();
    return hours >= 12 ? RideType.XPRESS_AFTERNOON : RideType.XPRESS_MORNING;
  }

  private static RideType classifyGctRide(@Nullable String shortName) {
    if (RideType.GCT_EXPRESS_Z1.routeNamesContains(shortName)) {
      return RideType.GCT_EXPRESS_Z1;
    }
    if (RideType.GCT_EXPRESS_Z2.routeNamesContains(shortName)) {
      return RideType.GCT_EXPRESS_Z2;
    }
    return RideType.GCT_LOCAL;
  }

  private static int getMaxTransfers(RideType rideType) {
    return switch (rideType) {
      // GCT only allows 3 transfers.
      case GCT_EXPRESS_Z1, GCT_LOCAL, GCT_EXPRESS_Z2 -> 3;
      default -> 4;
    };
  }

  private static TransferMeta classifyTransfer(
    RideType toRideType,
    RideType fromRideType,
    FareType fareType
  ) {
    boolean electronic = isElectronicPayment(fareType);
    return switch (toRideType) {
      case STREETCAR, FREE_RIDE -> new TransferMeta(TransferType.NO_TRANSFER);
      case COBB_LOCAL -> classifyCobbLocalTransfer(fromRideType, electronic);
      case COBB_EXPRESS -> classifyCobbExpressTransfer(fromRideType, electronic);
      case MARTA -> classifyMartaTransfer(fromRideType, electronic);
      case XPRESS_MORNING, XPRESS_AFTERNOON -> classifyXpressTransfer(
        toRideType,
        fromRideType,
        electronic
      );
      case GCT_LOCAL -> classifyGctLocalTransfer(fromRideType, electronic);
      case GCT_EXPRESS_Z1, GCT_EXPRESS_Z2 -> classifyGctExpressTransfer(fromRideType, electronic);
    };
  }

  private static TransferMeta classifyCobbLocalTransfer(RideType fromRideType, boolean electronic) {
    if (!electronic) {
      return switch (fromRideType) {
        case COBB_LOCAL, COBB_EXPRESS -> new TransferMeta(TransferType.FREE_TRANSFER);
        default -> new TransferMeta(TransferType.END_TRANSFER);
      };
    }
    return switch (fromRideType) {
      case COBB_LOCAL, COBB_EXPRESS, MARTA -> new TransferMeta(TransferType.FREE_TRANSFER);
      default -> new TransferMeta(TransferType.END_TRANSFER);
    };
  }

  private static TransferMeta classifyCobbExpressTransfer(
    RideType fromRideType,
    boolean electronic
  ) {
    if (!electronic) {
      return switch (fromRideType) {
        case COBB_EXPRESS -> new TransferMeta(TransferType.FREE_TRANSFER);
        case COBB_LOCAL -> new TransferMeta(TransferType.TRANSFER_PAY_DIFFERENCE);
        default -> new TransferMeta(TransferType.END_TRANSFER);
      };
    }
    return switch (fromRideType) {
      case COBB_EXPRESS, MARTA -> new TransferMeta(TransferType.FREE_TRANSFER);
      case COBB_LOCAL -> new TransferMeta(TransferType.TRANSFER_PAY_DIFFERENCE);
      default -> new TransferMeta(TransferType.NO_TRANSFER);
    };
  }

  private static TransferMeta classifyMartaTransfer(RideType fromRideType, boolean electronic) {
    if (!electronic) {
      return new TransferMeta(TransferType.END_TRANSFER);
    }
    return switch (fromRideType) {
      case
        MARTA,
        XPRESS_AFTERNOON,
        XPRESS_MORNING,
        COBB_LOCAL,
        COBB_EXPRESS,
        GCT_EXPRESS_Z1,
        GCT_EXPRESS_Z2,
        GCT_LOCAL -> new TransferMeta(TransferType.FREE_TRANSFER);
      default -> new TransferMeta(TransferType.END_TRANSFER);
    };
  }

  private static TransferMeta classifyXpressTransfer(
    RideType toRideType,
    RideType fromRideType,
    boolean electronic
  ) {
    if (!electronic) {
      return new TransferMeta(TransferType.END_TRANSFER);
    }
    boolean payOnExit = toRideType == RideType.XPRESS_AFTERNOON;
    return switch (fromRideType) {
      case
        MARTA,
        COBB_EXPRESS,
        GCT_EXPRESS_Z1,
        GCT_EXPRESS_Z2,
        XPRESS_AFTERNOON,
        XPRESS_MORNING -> new TransferMeta(TransferType.FREE_TRANSFER, Money.ZERO_USD, payOnExit);
      case COBB_LOCAL -> new TransferMeta(
        TransferType.TRANSFER_WITH_UPCHARGE,
        usDollars(1.50f),
        payOnExit
      );
      case GCT_LOCAL -> new TransferMeta(
        TransferType.TRANSFER_WITH_UPCHARGE,
        usDollars(1),
        payOnExit
      );
      default -> new TransferMeta(TransferType.END_TRANSFER);
    };
  }

  private static TransferMeta classifyGctLocalTransfer(RideType fromRideType, boolean electronic) {
    if (!electronic) {
      return new TransferMeta(TransferType.END_TRANSFER);
    }
    return switch (fromRideType) {
      case MARTA, GCT_LOCAL, GCT_EXPRESS_Z1, GCT_EXPRESS_Z2 -> new TransferMeta(
        TransferType.FREE_TRANSFER
      );
      default -> new TransferMeta(TransferType.END_TRANSFER);
    };
  }

  private static TransferMeta classifyGctExpressTransfer(
    RideType fromRideType,
    boolean electronic
  ) {
    if (!electronic) {
      return new TransferMeta(TransferType.END_TRANSFER);
    }
    return switch (fromRideType) {
      case MARTA -> new TransferMeta(TransferType.FREE_TRANSFER);
      case GCT_LOCAL, GCT_EXPRESS_Z1, GCT_EXPRESS_Z2 -> new TransferMeta(
        TransferType.TRANSFER_PAY_DIFFERENCE
      );
      default -> new TransferMeta(TransferType.END_TRANSFER);
    };
  }

  private static boolean isElectronicPayment(FareType fareType) {
    return switch (fareType) {
      case electronicRegular, electronicSenior, electronicSpecial, electronicYouth -> true;
      default -> false;
    };
  }

  public AtlantaFareService(Collection<FareRuleSet> regularFareRules) {
    addFareRules(FareType.regular, regularFareRules);
    addFareRules(FareType.senior, regularFareRules);
    addFareRules(FareType.youth, regularFareRules);
    addFareRules(FareType.electronicRegular, regularFareRules);
    addFareRules(FareType.electronicYouth, regularFareRules);
    addFareRules(FareType.electronicSpecial, regularFareRules);
    addFareRules(FareType.electronicSenior, regularFareRules);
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

  @Override
  public ItineraryFare calculateFaresForType(
    Currency currency,
    FareType fareType,
    List<Leg> legs,
    Collection<FareRuleSet> fareRules
  ) {
    List<ATLTransfer> transfers = new ArrayList<>();
    for (var ride : legs) {
      Money defaultFare = getLegPrice(ride, fareType, fareRules);
      if (transfers.isEmpty()) {
        transfers.add(new ATLTransfer(currency, fareType));
      }
      ATLTransfer latestTransfer = transfers.getLast();
      if (!latestTransfer.addLeg(ride, defaultFare)) {
        // Transfer is invalid, create a new one.
        ATLTransfer newXfer = new ATLTransfer(currency, fareType);
        newXfer.addLeg(ride, defaultFare);
        transfers.add(newXfer);
      }
    }

    Money cost = transfers.stream().map(ATLTransfer::getTotal).reduce(Money.ZERO_USD, Money::plus);
    return toItineraryFare(fareType, cost);
  }

  private static ItineraryFare toItineraryFare(FareType fareType, Money cost) {
    var fareProduct = FareProduct.of(
      new FeedScopedId(FEED_ID, fareType.name()),
      fareType.name(),
      cost
    ).build();
    var fare = ItineraryFare.empty();
    fare.addItineraryProducts(List.of(fareProduct));
    return fare;
  }
}
