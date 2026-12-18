package org.opentripplanner.ext.fares.service.gtfs.v1.custom;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.ext.fares.model.FareRuleSet;
import org.opentripplanner.ext.fares.model.FareRulesData;
import org.opentripplanner.ext.fares.service.gtfs.v1.GtfsFareServiceFactory;
import org.opentripplanner.routing.fares.FareService;

/**
 * This fare service allows transfers between operators and, if the route transferred to is run by
 * an operator with a higher fare, the customer will be charged the higher fare. Also, the higher
 * fare is used up until the end of the free transfer window. The length of the free transfer window
 * is configurable, but defaults to 2.5 hours.
 * <p>
 * Additionally, there is an option to treat interlined transfers as actual transfers (with
 * respect to fares). This means that interlining between two routes with different fares will
 * result in the higher fare being charged. This is a work-around for transit agencies that choose
 * to code their fares in a route-based fashion instead of a zone-based fashion.
 * <p>
 * This calculator is maintained by IBI Group.
 */
public class HighestFareInFreeTransferWindowFareServiceFactory extends GtfsFareServiceFactory {

  protected Map<FeedScopedId, FareRuleSet> regularFareRules = new HashMap<>();

  /** Preserve the legacy Portland free transfer window. */
  public static final Duration DEFAULT_FREE_TRANSFER_WINDOW = Duration.ofMinutes(150);

  private Duration freeTransferWindow;
  private boolean analyzeInterlinedTransfers;

  public HighestFareInFreeTransferWindowFareServiceFactory() {
    this(DEFAULT_FREE_TRANSFER_WINDOW, false);
  }

  public HighestFareInFreeTransferWindowFareServiceFactory(
    Duration freeTransferWindow,
    boolean analyzeInterlinedTransfers
  ) {
    this.freeTransferWindow = freeTransferWindow;
    this.analyzeInterlinedTransfers = analyzeInterlinedTransfers;
  }

  public FareService makeFareService() {
    return new HighestFareInFreeTransferWindowFareService(
      regularFareRules.values(),
      freeTransferWindow,
      analyzeInterlinedTransfers
    );
  }

  /**
   * This step ensures that the fares in the source GTFS data are accounted for correctly.
   */
  @Override
  public void processGtfs(FareRulesData fareRulesData) {
    fillFareRules(fareRulesData.fareAttributes(), fareRulesData.fareRules(), regularFareRules);
  }
}
