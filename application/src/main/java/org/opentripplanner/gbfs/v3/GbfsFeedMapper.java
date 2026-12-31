package org.opentripplanner.gbfs.v3;

import static java.util.stream.Collectors.toMap;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.mobilitydata.gbfs.v3_0.geofencing_zones.GBFSGeofencingZones;
import org.mobilitydata.gbfs.v3_0.station_information.GBFSStationInformation;
import org.mobilitydata.gbfs.v3_0.station_status.GBFSStation;
import org.mobilitydata.gbfs.v3_0.station_status.GBFSStationStatus;
import org.mobilitydata.gbfs.v3_0.system_information.GBFSSystemInformation;
import org.mobilitydata.gbfs.v3_0.vehicle_status.GBFSVehicleStatus;
import org.mobilitydata.gbfs.v3_0.vehicle_types.GBFSVehicleType;
import org.mobilitydata.gbfs.v3_0.vehicle_types.GBFSVehicleTypes;
import org.opentripplanner.core.model.i18n.I18NString;
import org.opentripplanner.core.model.i18n.TranslatedString;
import org.opentripplanner.framework.application.OTPFeature;
import org.opentripplanner.gbfs.GbfsDataSourceParameters;
import org.opentripplanner.gbfs.GeofencingZoneProblem;
import org.opentripplanner.gbfs.MappedGeofencingZones;
import org.opentripplanner.service.vehiclerental.model.GeofencingZone;
import org.opentripplanner.service.vehiclerental.model.RentalVehicleType;
import org.opentripplanner.service.vehiclerental.model.VehicleRentalPlace;
import org.opentripplanner.service.vehiclerental.model.VehicleRentalSystem;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class GbfsFeedMapper implements org.opentripplanner.gbfs.GbfsFeedMapper {

  private static final Logger LOG = LoggerFactory.getLogger(GbfsFeedMapper.class);

  private final GbfsFeedLoader loader;
  private final GbfsDataSourceParameters params;
  private MappedGeofencingZones geofencingZones = MappedGeofencingZones.EMPTY;
  private boolean logGeofencingZonesDoesNotExistWarning = true;

  public GbfsFeedMapper(GbfsFeedLoader loader, GbfsDataSourceParameters params) {
    this.loader = loader;
    this.params = params;
  }

  @Override
  public List<VehicleRentalPlace> getUpdates() {
    // Get system information
    GBFSSystemInformation systemInformation = loader.getFeed(GBFSSystemInformation.class);
    GbfsSystemInformationMapper systemInformationMapper = new GbfsSystemInformationMapper();
    VehicleRentalSystem system = systemInformationMapper.mapSystemInformation(
      systemInformation.getData(),
      params.network()
    );

    // Get vehicle types
    final Map<String, RentalVehicleType> vehicleTypes = getVehicleTypes(system);

    List<VehicleRentalPlace> stations = new ArrayList<>();
    if (params.allowStationRental()) {
      // Both station information and status are required for all systems using stations
      var stationInformation = loader.getFeed(GBFSStationInformation.class);
      var stationStatus = loader.getFeed(GBFSStationStatus.class);
      if (stationInformation != null && stationStatus != null) {
        // Index all the station status entries on their station ID.
        // in case of duplicates entries (stations with identical unique id),
        // only the first occurrence is kept.
        Map<String, GBFSStation> statusLookup = stationStatus
          .getData()
          .getStations()
          .stream()
          .collect(
            Collectors.toMap(
              GBFSStation::getStationId,
              Function.identity(),
              (gbfsStation1, gbfsStation2) -> gbfsStation1
            )
          );
        GbfsStationStatusMapper stationStatusMapper = new GbfsStationStatusMapper(
          statusLookup,
          vehicleTypes
        );
        GbfsStationInformationMapper stationInformationMapper = new GbfsStationInformationMapper(
          system,
          vehicleTypes,
          params.allowKeepingRentedVehicleAtDestination(),
          params.overloadingAllowed()
        );

        // Iterate over all known stations, and if we have any status information add it to those station objects.
        stations.addAll(
          stationInformation
            .getData()
            .getStations()
            .stream()
            .map(stationInformationMapper::mapStationInformation)
            .filter(Objects::nonNull)
            .map(stationStatusMapper::mapStationStatus)
            .toList()
        );
      }
    }

    // Append the floating bike stations.
    if (OTPFeature.FloatingBike.isOn() && params.allowFreeFloatingRental()) {
      var freeBikeStatus = loader.getFeed(GBFSVehicleStatus.class);
      if (freeBikeStatus != null) {
        GbfsVehicleStatusMapper freeVehicleStatusMapper = new GbfsVehicleStatusMapper(
          system,
          vehicleTypes
        );
        stations.addAll(
          freeBikeStatus
            .getData()
            .getVehicles()
            .stream()
            .map(freeVehicleStatusMapper::mapVehicleStatus)
            .filter(Objects::nonNull)
            .toList()
        );
      }
    }

    if (params.geofencingZones()) {
      var zones = loader.getFeed(GBFSGeofencingZones.class);
      if (zones != null) {
        var mapper = new GbfsGeofencingZoneMapper(system.systemId());
        this.geofencingZones = mapper.mapGeofencingZone(zones);
      } else {
        if (logGeofencingZonesDoesNotExistWarning) {
          LOG.warn(
            "GeofencingZones is enabled in OTP, but no zones exist for network: {}",
            params.network()
          );
        }
        logGeofencingZonesDoesNotExistWarning = false;
      }
    }
    return stations;
  }

  @Override
  public List<GeofencingZone> getGeofencingZones() {
    return geofencingZones.zones();
  }

  @Override
  public List<GeofencingZoneProblem> getGeofencingZoneProblems() {
    return geofencingZones.problems();
  }

  public static Map<String, RentalVehicleType> mapVehicleTypes(
    GbfsVehicleTypeMapper vehicleTypeMapper,
    List<GBFSVehicleType> gbfsVehicleTypes
  ) {
    return gbfsVehicleTypes
      .stream()
      .map(vehicleTypeMapper::mapRentalVehicleType)
      .filter(Objects::nonNull)
      .distinct()
      .collect(Collectors.toMap(v -> v.id().getId(), Function.identity()));
  }

  private Map<String, RentalVehicleType> getVehicleTypes(VehicleRentalSystem system) {
    var rawVehicleTypes = loader.getFeed(GBFSVehicleTypes.class);
    if (rawVehicleTypes != null) {
      GbfsVehicleTypeMapper vehicleTypeMapper = new GbfsVehicleTypeMapper(system.systemId());
      List<GBFSVehicleType> gbfsVehicleTypes = rawVehicleTypes.getData().getVehicleTypes();
      return mapVehicleTypes(vehicleTypeMapper, gbfsVehicleTypes);
    }
    return Map.of();
  }

  static <X> @Nullable I18NString optionalLocalizedString(
    @Nullable List<X> name,
    Function<X, String> language,
    Function<X, String> text
  ) {
    if (name == null || name.isEmpty()) {
      return null;
    }

    return TranslatedString.getI18NString(name.stream().collect(toMap(language, text)), false);
  }

  static <X> I18NString localizedString(
    List<X> name,
    Function<X, String> language,
    Function<X, String> text
  ) {
    var converted = optionalLocalizedString(name, language, text);

    if (converted == null) {
      throw new IllegalArgumentException("Empty localized field");
    }

    return converted;
  }
}
