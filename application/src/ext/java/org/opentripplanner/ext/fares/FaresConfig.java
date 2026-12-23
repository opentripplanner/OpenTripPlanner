package org.opentripplanner.ext.fares;

import java.time.Duration;
import org.opentripplanner.ext.fares.service.gtfs.v1.custom.CombinedInterlinedLegsFareService.CombinationMode;

/** Fare calculator and the options read from the build configuration. */
public record FaresConfig(
  FareServiceType type,
  Duration freeTransferWindow,
  boolean analyzeInterlinedTransfers,
  CombinationMode combinationMode
) {
  /** Supported values of the fare calculator discriminator. */
  public enum FareServiceType {
    OFF,
    GTFS,
    HIGHEST_FARE_IN_FREE_TRANSFER_WINDOW,
    HSL,
    ATLANTA,
    ORCA,
    HOP,
    COMBINE_INTERLINED_LEGS,
  }
}
