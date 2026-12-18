package org.opentripplanner.ext.fares.service.gtfs.v1.custom;

import java.time.Duration;
import java.time.ZonedDateTime;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import javax.annotation.Nullable;
import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.ext.fares.model.FareAttribute;
import org.opentripplanner.ext.fares.model.FareRuleSet;
import org.opentripplanner.ext.fares.model.RouteOriginDestination;
import org.opentripplanner.ext.fares.service.gtfs.v1.DefaultFareService;
import org.opentripplanner.ext.fares.service.gtfs.v1.FareAndId;
import org.opentripplanner.model.plan.Leg;
import org.opentripplanner.model.plan.leg.ScheduledTransitLeg;
import org.opentripplanner.routing.core.FareType;
import org.opentripplanner.transit.model.basic.Money;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * This fare service module handles single feed HSL ticket pricing logic.
 */
public class HSLFareService extends DefaultFareService {

  private static final Logger LOG = LoggerFactory.getLogger(HSLFareService.class);
  // this is not Float.MAX_VALUE to avoid overflow which would then make debugging harder
  public static final Money MAX_PRICE = Money.euros(999999f);

  @Override
  protected boolean shouldCombineInterlinedLegs(
    ScheduledTransitLeg previousLeg,
    ScheduledTransitLeg currentLeg
  ) {
    return true;
  }

  @Override
  protected Optional<FareAndId> getBestFareAndId(
    FareType fareType,
    List<Leg> legs,
    Collection<FareRuleSet> fareRules
  ) {
    if (!allLegFeedsHaveFareRules(legs, fareRules)) {
      return Optional.empty();
    }

    ZonedDateTime startTime = legs.getFirst().startTime();
    ZonedDateTime lastRideStartTime = legs.getLast().startTime();
    FeedScopedId singleAgencyId = resolveSingleAgencyId(legs);

    Set<String> zones = new HashSet<>();
    FareAndId specialRouteFare = null;

    for (Leg leg : legs) {
      SpecialRuleMatch legMatch = findBestSpecialRuleForLeg(leg, startTime, fareRules);
      if (legMatch.specialRouteFare() != null) {
        specialRouteFare = legMatch.specialRouteFare();
      }
      zones.addAll(extractEffectiveLegZones(leg, legMatch.ruleZones()));
    }

    long tripTime = Duration.between(startTime, lastRideStartTime).getSeconds();
    Optional<FareAndId> bestFare = zones.isEmpty()
      ? Optional.ofNullable(specialRouteFare)
      : findBestZoneFare(zones, tripTime, singleAgencyId, fareRules);

    LOG.debug("HSL {} best for {}", bestFare, legs);
    return bestFare;
  }

  private static boolean allLegFeedsHaveFareRules(
    List<Leg> legs,
    Collection<FareRuleSet> fareRules
  ) {
    // Do not consider fares for legs that do not have fare rules in the same feed
    Set<String> fareRuleFeedIds = fareRules
      .stream()
      .map(fr -> fr.getFareAttribute().getId().getFeedId())
      .collect(Collectors.toSet());
    return legs
      .stream()
      .map(leg -> leg.agency().getId().getFeedId())
      .allMatch(fareRuleFeedIds::contains);
  }

  @Nullable
  private static FeedScopedId resolveSingleAgencyId(List<Leg> legs) {
    FeedScopedId firstAgency = legs.getFirst().agency().getId();
    boolean singleAgency = legs.stream().allMatch(leg -> firstAgency.equals(leg.agency().getId()));
    return singleAgency ? firstAgency : null;
  }

  /**
   * HSL specific logic: all exception routes start and end from the defined zone set,
   * but visit temporarily (maybe 1 stop only) an 'external' zone.
   */
  private static SpecialRuleMatch findBestSpecialRuleForLeg(
    Leg leg,
    ZonedDateTime startTime,
    Collection<FareRuleSet> fareRules
  ) {
    Money bestSpecialFare = MAX_PRICE;
    Set<String> ruleZones = null;
    FareAndId specialRouteFare = null;

    for (FareRuleSet ruleSet : fareRules) {
      boolean isSpecialRoute = matchesSpecialRoute(leg, ruleSet);
      if (!isCheaperApplicableRule(leg, ruleSet, startTime, isSpecialRoute, bestSpecialFare)) {
        continue;
      }
      FareAttribute attribute = ruleSet.getFareAttribute();
      bestSpecialFare = attribute.getPrice();
      ruleZones = ruleSet.getContains();
      if (isSpecialRoute) {
        specialRouteFare = new FareAndId(bestSpecialFare, attribute.getId());
      }
    }
    return new SpecialRuleMatch(ruleZones, specialRouteFare);
  }

  private static boolean isCheaperApplicableRule(
    Leg leg,
    FareRuleSet ruleSet,
    ZonedDateTime startTime,
    boolean isSpecialRoute,
    Money bestSpecialFare
  ) {
    if (!ruleSet.appliesToAgency(leg.agency().getId())) {
      return false;
    }
    if (!isSpecialRoute && !matchesRouteAndEndpointZones(leg, ruleSet)) {
      return false;
    }
    FareAttribute attribute = ruleSet.getFareAttribute();
    return (
      isWithinSpecialTransferDuration(attribute, startTime, leg.startTime()) &&
      attribute.getPrice().lessThan(bestSpecialFare)
    );
  }

  private static boolean matchesSpecialRoute(Leg leg, FareRuleSet ruleSet) {
    if (ruleSet.getRouteOriginDestinations().isEmpty()) {
      return false;
    }
    RouteOriginDestination routeOriginDestination = new RouteOriginDestination(
      leg.route().getId().toString(),
      leg.from().stop.getFirstZoneAsString(),
      leg.to().stop.getFirstZoneAsString()
    );
    return ruleSet.getRouteOriginDestinations().contains(routeOriginDestination);
  }

  private static boolean matchesRouteAndEndpointZones(Leg leg, FareRuleSet ruleSet) {
    return (
      ruleSet.getRoutes().contains(leg.route().getId()) &&
      ruleSet.getContains().contains(leg.from().stop.getFirstZoneAsString()) &&
      ruleSet.getContains().contains(leg.to().stop.getFirstZoneAsString())
    );
  }

  private static boolean isWithinSpecialTransferDuration(
    FareAttribute attribute,
    ZonedDateTime startTime,
    ZonedDateTime legStartTime
  ) {
    // Keep original (legStartTime, startTime) order to preserve existing behaviour.
    return (
      !attribute.isTransferDurationSet() ||
      Duration.between(legStartTime, startTime).getSeconds() < attribute.getTransferDuration()
    );
  }

  private static Set<String> extractEffectiveLegZones(Leg leg, @Nullable Set<String> ruleZones) {
    Set<String> legZones = leg
      .fareZones()
      .stream()
      .map(z -> z.getId().getId())
      .collect(Collectors.toCollection(HashSet::new));
    if (ruleZones != null) {
      // don't add temporarily visited zones
      legZones.retainAll(ruleZones);
    }
    return legZones;
  }

  private static Optional<FareAndId> findBestZoneFare(
    Set<String> zones,
    long tripTime,
    @Nullable FeedScopedId singleAgencyId,
    Collection<FareRuleSet> fareRules
  ) {
    FareAttribute bestAttribute = null;
    Money bestFare = MAX_PRICE;

    for (FareRuleSet ruleSet : fareRules) {
      if (!isEligibleZoneRule(ruleSet, zones, tripTime, singleAgencyId)) {
        continue;
      }
      FareAttribute attribute = ruleSet.getFareAttribute();
      Money newFare = attribute.getPrice();
      if (isBetterFare(newFare, bestFare, ruleSet, zones)) {
        bestAttribute = attribute;
        bestFare = newFare;
      }
    }
    if (bestAttribute == null) {
      return Optional.empty();
    }
    return Optional.of(new FareAndId(bestFare, bestAttribute.getId()));
  }

  private static boolean isEligibleZoneRule(
    FareRuleSet ruleSet,
    Set<String> zones,
    long tripTime,
    @Nullable FeedScopedId singleAgencyId
  ) {
    // make sure the rule is applicable by agency requirements
    if (isTripAgencyMismatch(ruleSet, singleAgencyId)) {
      return false;
    }
    // HSL defines rules for the largest zone set allowed for a ticket type, so use containsAll
    if (!ruleSet.getContains().containsAll(zones)) {
      return false;
    }
    return isWithinTripTransferDuration(ruleSet.getFareAttribute(), tripTime);
  }

  private static boolean isTripAgencyMismatch(
    FareRuleSet ruleSet,
    @Nullable FeedScopedId singleAgencyId
  ) {
    return (
      ruleSet.hasAgencyDefined() &&
      (singleAgencyId == null || !ruleSet.appliesToAgency(singleAgencyId))
    );
  }

  private static boolean isWithinTripTransferDuration(FareAttribute attribute, long tripTime) {
    if (!attribute.isTransferDurationSet()) {
      return true;
    }
    int transferDuration = attribute.getTransferDuration();
    // transfers are evaluated at boarding time
    if (tripTime > transferDuration) {
      LOG.debug(
        "transfer time exceeded; {} > {} in fare {}",
        tripTime,
        transferDuration,
        attribute.getId()
      );
      return false;
    }
    LOG.debug(
      "transfer time OK; {} < {} in fare {}",
      tripTime,
      transferDuration,
      attribute.getId()
    );
    return true;
  }

  private static boolean isBetterFare(
    Money newFare,
    Money bestFare,
    FareRuleSet ruleSet,
    Set<String> zones
  ) {
    return (
      newFare.lessThan(bestFare) ||
      (newFare.equals(bestFare) && ruleSet.getContains().equals(zones))
    );
  }

  private record SpecialRuleMatch(
    @Nullable Set<String> ruleZones,
    @Nullable FareAndId specialRouteFare
  ) {}
}
