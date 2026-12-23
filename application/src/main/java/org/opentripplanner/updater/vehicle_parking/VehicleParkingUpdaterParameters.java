package org.opentripplanner.updater.vehicle_parking;

import java.time.Duration;
import org.opentripplanner.updater.spi.PollingGraphUpdaterParameters;

/**
 * Class that implements {@link PollingGraphUpdaterParameters} and can be extended to include other
 * parameters required by a custom vehicle parking updater.
 */
public interface VehicleParkingUpdaterParameters extends PollingGraphUpdaterParameters {
  VehicleParkingSourceType sourceType();
  UpdateType updateType();
  Duration timeout();

  enum UpdateType {
    FULL,
    AVAILABILITY_ONLY,
  }
}
