package org.opentripplanner.routing.fares;

import org.opentripplanner.ext.fares.model.FareRulesData;

public interface FareServiceFactory {
  FareService makeFareService();

  void processGtfs(FareRulesData fareRuleService);
}
