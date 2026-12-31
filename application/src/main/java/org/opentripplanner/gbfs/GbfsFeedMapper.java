package org.opentripplanner.gbfs;

import java.util.List;
import org.opentripplanner.service.vehiclerental.model.GeofencingZone;
import org.opentripplanner.service.vehiclerental.model.VehicleRentalPlace;

public interface GbfsFeedMapper {
  List<VehicleRentalPlace> getUpdates();

  List<GeofencingZone> getGeofencingZones();

  /** The problems found when the zones of {@link #getGeofencingZones()} were mapped. */
  List<GeofencingZoneProblem> getGeofencingZoneProblems();
}
