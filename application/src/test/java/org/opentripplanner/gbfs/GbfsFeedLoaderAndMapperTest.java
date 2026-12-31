package org.opentripplanner.gbfs;

import static com.google.common.truth.Truth.assertThat;

import org.junit.jupiter.api.Test;
import org.opentripplanner.framework.io.HttpHeaders;
import org.opentripplanner.framework.io.OtpHttpClientFactory;
import org.opentripplanner.updater.vehicle_rental.datasources.params.GbfsVehicleRentalDataSourceParameters;
import org.opentripplanner.updater.vehicle_rental.datasources.params.RentalPickupType;
import org.slf4j.LoggerFactory;

class GbfsFeedLoaderAndMapperTest {

  private static final String TIER_OSLO = "file:src/test/resources/gbfs/tieroslo/gbfs.json";

  /**
   * A caller that has already fetched the auto-configuration file to inspect it - for instance to
   * check whether the system publishes geofencing zones at all - must be able to hand it over
   * rather than have it fetched a second time, since some servers throttle repeated fetches.
   */
  @Test
  void createsALoaderFromAnAlreadyFetchedAutoConfiguration() {
    try (var httpClientFactory = new OtpHttpClientFactory()) {
      var autoConfiguration = GbfsAutoConfiguration.fetch(
        TIER_OSLO,
        HttpHeaders.empty(),
        httpClientFactory.create(LoggerFactory.getLogger(GbfsFeedLoaderAndMapperTest.class))
      );

      var subject = GbfsFeedLoaderAndMapper.create(
        parameters(TIER_OSLO),
        autoConfiguration,
        httpClientFactory
      );
      subject.update();
      // getUpdated() must be called to trigger geofencing zone mapping internally
      subject.getUpdated();

      assertThat(subject.getGeofencingZones()).isNotEmpty();
    }
  }

  /** Zones that cannot be used must not prevent the rest of the feed from being loaded. */
  @Test
  void loadsTheUsableZonesOfAFeedWithProblems() {
    try (var httpClientFactory = new OtpHttpClientFactory()) {
      var subject = GbfsFeedLoaderAndMapper.create(
        parameters("file:src/test/resources/gbfs/geofencing-problems/gbfs.json"),
        httpClientFactory
      );
      subject.update();
      subject.getUpdated();

      assertThat(subject.getGeofencingZones()).hasSize(2);
      assertThat(
        subject.getGeofencingZoneProblems().stream().map(GeofencingZoneProblem::type).toList()
      )
        .containsExactly(
          GeofencingZoneProblem.Type.INVALID_GEOMETRY,
          GeofencingZoneProblem.Type.MISSING_GEOMETRY,
          GeofencingZoneProblem.Type.UNREADABLE_GEOMETRY,
          GeofencingZoneProblem.Type.NO_RULES
        )
        .inOrder();
    }
  }

  private static GbfsVehicleRentalDataSourceParameters parameters(String url) {
    return new GbfsVehicleRentalDataSourceParameters(
      url,
      "en",
      false,
      HttpHeaders.empty(),
      "tieroslo",
      true,
      true,
      false,
      RentalPickupType.ALL
    );
  }
}
