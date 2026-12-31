package org.opentripplanner.updater.vehicle_rental.datasources.gbfs;

import java.util.List;
import org.opentripplanner.framework.io.OtpHttpClientFactory;
import org.opentripplanner.gbfs.GbfsFeedLoaderAndMapper;
import org.opentripplanner.gbfs.GeofencingZoneProblem;
import org.opentripplanner.service.vehiclerental.model.GeofencingZone;
import org.opentripplanner.service.vehiclerental.model.VehicleRentalPlace;
import org.opentripplanner.updater.spi.UpdaterConstructionException;
import org.opentripplanner.updater.vehicle_rental.datasources.VehicleRentalDataSource;
import org.opentripplanner.updater.vehicle_rental.datasources.params.GbfsVehicleRentalDataSourceParameters;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Leaving OTPFeature.FloatingBike turned off both prevents floating bike updaters added to
 * router-config.json from being used, but more importantly, floating bikes added by a
 * VehicleRentalServiceDirectoryFetcher endpoint (which may be outside our control) will not be
 * used.
 */
public class GbfsVehicleRentalDataSource implements VehicleRentalDataSource {

  private static final Logger LOG = LoggerFactory.getLogger(GbfsVehicleRentalDataSource.class);

  private final GbfsVehicleRentalDataSourceParameters params;
  private final OtpHttpClientFactory otpHttpClientFactory;
  private GbfsFeedLoaderAndMapper loaderAndMapper = null;
  private List<GeofencingZoneProblem> loggedProblems = List.of();

  public GbfsVehicleRentalDataSource(
    GbfsVehicleRentalDataSourceParameters parameters,
    OtpHttpClientFactory otpHttpClientFactory
  ) {
    this.params = parameters;
    this.otpHttpClientFactory = otpHttpClientFactory;
  }

  @Override
  public void setup() {
    try {
      loaderAndMapper = GbfsFeedLoaderAndMapper.create(params, otpHttpClientFactory);
    } catch (Exception e) {
      throw new UpdaterConstructionException(e);
    }
  }

  @Override
  public boolean update() {
    if (loaderAndMapper == null) {
      return false;
    }
    return loaderAndMapper.update();
  }

  @Override
  public List<VehicleRentalPlace> getUpdates() {
    var updates = loaderAndMapper.getUpdated();
    logGeofencingZoneProblems(loaderAndMapper.getGeofencingZoneProblems());
    return updates;
  }

  @Override
  public List<GeofencingZone> getGeofencingZones() {
    return loaderAndMapper.getGeofencingZones();
  }

  /**
   * The zones are mapped again on every update but seldom change, so the problems are logged only
   * when they differ from the previous update.
   */
  private void logGeofencingZoneProblems(List<GeofencingZoneProblem> problems) {
    if (problems.equals(loggedProblems)) {
      return;
    }
    for (var problem : problems) {
      LOG.warn(
        "Geofencing {} {}. Feed: {}",
        problem.zoneRemoved() ? "zone ignored," : "zone may give wrong results,",
        problem.describe(),
        params.url()
      );
    }
    loggedProblems = problems;
  }
}
