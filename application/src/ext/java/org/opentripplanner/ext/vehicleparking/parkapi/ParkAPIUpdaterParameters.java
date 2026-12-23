package org.opentripplanner.ext.vehicleparking.parkapi;

import static org.opentripplanner.updater.vehicle_parking.VehicleParkingUpdaterParameters.UpdateType.FULL;

import java.time.Duration;
import java.time.ZoneId;
import java.util.List;
import org.opentripplanner.framework.io.HttpHeaders;
import org.opentripplanner.updater.vehicle_parking.VehicleParkingSourceType;
import org.opentripplanner.updater.vehicle_parking.VehicleParkingUpdaterParameters;

/**
 * Class that extends {@link VehicleParkingUpdaterParameters} with parameters required by
 * {@link ParkAPIUpdater}.
 */
public record ParkAPIUpdaterParameters(
  String configRef,
  String url,
  String feedId,
  Duration frequency,
  HttpHeaders httpHeaders,
  List<String> tags,
  VehicleParkingSourceType sourceType,
  ZoneId timeZone,
  Duration timeout
) implements VehicleParkingUpdaterParameters {
  @Override
  public UpdateType updateType() {
    return FULL;
  }
}
