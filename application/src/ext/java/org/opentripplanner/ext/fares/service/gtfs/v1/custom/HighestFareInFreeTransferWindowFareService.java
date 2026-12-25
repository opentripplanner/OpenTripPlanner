package org.opentripplanner.ext.fares.service.gtfs.v1.custom;

import java.time.Duration;
import java.util.Collection;
import java.util.Currency;
import java.util.List;
import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.ext.fares.model.FareRuleSet;
import org.opentripplanner.ext.fares.service.gtfs.v1.DefaultFareService;
import org.opentripplanner.model.fare.FareProduct;
import org.opentripplanner.model.fare.ItineraryFare;
import org.opentripplanner.model.plan.Leg;
import org.opentripplanner.model.plan.leg.ScheduledTransitLeg;
import org.opentripplanner.routing.core.FareType;
import org.opentripplanner.transit.model.basic.Money;

/**
 * This calculator is maintained by IBI Group.
 */
public class HighestFareInFreeTransferWindowFareService extends DefaultFareService {

  private final boolean analyzeInterlinedTransfers;
  private final Duration freeTransferWindow;

  public HighestFareInFreeTransferWindowFareService(
    Collection<FareRuleSet> regularFareRules,
    Duration freeTransferWindow,
    boolean analyzeInterlinedTransfers
  ) {
    addFareRules(FareType.regular, regularFareRules);
    this.freeTransferWindow = freeTransferWindow;
    this.analyzeInterlinedTransfers = analyzeInterlinedTransfers;
  }

  public boolean analyzeInterlinedTransfers() {
    return analyzeInterlinedTransfers;
  }

  public Duration freeTransferWindow() {
    return freeTransferWindow;
  }

  /**
   * Charge the highest fare in each transfer window. The first boarding opens the window,
   * even if no fare rule matches that leg. Transfers up to and including the end of the
   * window do not extend it.
   */
  @Override
  protected ItineraryFare calculateFaresForType(
    Currency currency,
    FareType fareType,
    List<Leg> legs,
    Collection<FareRuleSet> fareRules
  ) {
    var zero = Money.ofFractionalAmount(currency, 0);
    var total = zero;
    var highestFareInWindow = zero;
    long windowEndEpochSecond = Long.MIN_VALUE;

    for (var leg : legs) {
      var boardingTime = leg.startTime();
      if (boardingTime.toEpochSecond() > windowEndEpochSecond) {
        total = total.plus(highestFareInWindow);
        highestFareInWindow = zero;
        windowEndEpochSecond = boardingTime.plus(freeTransferWindow).toEpochSecond();
      }

      var legFare = calculateCost(fareType, List.of(leg), fareRules).orElse(zero);
      highestFareInWindow = Money.max(highestFareInWindow, legFare);
    }

    return toItineraryFare(fareType, total.plus(highestFareInWindow));
  }

  private static ItineraryFare toItineraryFare(FareType fareType, Money total) {
    var fare = ItineraryFare.empty();
    if (total.isPositive()) {
      var id = new FeedScopedId("fares", fareType.name());
      var product = FareProduct.of(id, fareType.name(), total).build();
      fare.addItineraryProducts(List.of(product));
    }
    return fare;
  }

  @Override
  protected boolean shouldCombineInterlinedLegs(
    ScheduledTransitLeg current,
    ScheduledTransitLeg previous
  ) {
    return !analyzeInterlinedTransfers;
  }
}
