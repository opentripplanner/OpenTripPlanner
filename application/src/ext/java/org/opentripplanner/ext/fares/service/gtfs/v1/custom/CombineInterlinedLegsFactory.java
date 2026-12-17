package org.opentripplanner.ext.fares.service.gtfs.v1.custom;

import org.opentripplanner.ext.fares.service.gtfs.v1.GtfsFareServiceFactory;
import org.opentripplanner.ext.fares.service.gtfs.v1.custom.CombinedInterlinedLegsFareService.CombinationMode;
import org.opentripplanner.routing.core.FareType;
import org.opentripplanner.routing.fares.FareService;

public class CombineInterlinedLegsFactory extends GtfsFareServiceFactory {

  private CombinationMode mode;

  public CombineInterlinedLegsFactory() {
    this(CombinationMode.ALWAYS);
  }

  public CombineInterlinedLegsFactory(CombinationMode mode) {
    this.mode = mode;
  }

  @Override
  public FareService makeFareService() {
    var service = new CombinedInterlinedLegsFareService(mode);
    service.addFareRules(FareType.regular, regularFareRules.values());
    return service;
  }
}
