package org.opentripplanner.standalone.config.routerconfig.updaters;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.opentripplanner.standalone.config.framework.json.JsonSupport.newNodeAdapterForTest;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.opentripplanner.framework.application.OtpAppException;
import org.opentripplanner.updater.vehicle_parking.VehicleParkingUpdaterParameters;

class VehicleParkingUpdaterConfigTest {

  @Test
  void defaultTimeout() {
    var parameters = createParameters("park-api", "");

    assertEquals(Duration.ofSeconds(5), parameters.timeout());
  }

  @Test
  void defaultBikelyTimeout() {
    var parameters = createParameters("bikely", "");

    assertEquals(Duration.ofSeconds(30), parameters.timeout());
  }

  @ParameterizedTest
  @ValueSource(strings = { "park-api", "bicycle-park-api", "bikeep", "bikely", "siri-fm", "liipi" })
  void customTimeout(String sourceType) {
    var parameters = createParameters(sourceType, ", \"timeout\": \"PT45S\"");

    assertEquals(Duration.ofSeconds(45), parameters.timeout());
  }

  @ParameterizedTest
  @ValueSource(strings = { "PT0S", "PT-5S", "invalid" })
  void invalidTimeout(String timeout) {
    assertThrows(OtpAppException.class, () ->
      createParameters("park-api", ", \"timeout\": \"" + timeout + "\"")
    );
  }

  private VehicleParkingUpdaterParameters createParameters(String sourceType, String extraConfig) {
    return VehicleParkingUpdaterConfig.create(
      "ref",
      newNodeAdapterForTest(
        """
        {
          "sourceType": "%s",
          "feedId": "parking",
          "url": "https://example.com/parking"
          %s
        }
        """.formatted(sourceType, extraConfig)
      )
    );
  }
}
