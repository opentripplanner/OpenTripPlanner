package org.opentripplanner.ext.fares;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.opentripplanner.ext.fares.service.gtfs.v1.custom.CombinedInterlinedLegsFareService.CombinationMode.SAME_ROUTE;
import static org.opentripplanner.routing.graph.kryosupport.KryoTestHelper.writeAndRead;

import java.time.Duration;
import java.util.ArrayList;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.opentripplanner.ext.fares.service.NoopFareServiceFactory;
import org.opentripplanner.ext.fares.service.gtfs.v1.custom.CombinedInterlinedLegsFareService;
import org.opentripplanner.ext.fares.service.gtfs.v1.custom.HighestFareInFreeTransferWindowFareService;
import org.opentripplanner.framework.application.OtpAppException;
import org.opentripplanner.routing.fares.FareService;
import org.opentripplanner.standalone.config.BuildConfig;
import org.opentripplanner.standalone.config.framework.json.JsonSupport;
import org.opentripplanner.standalone.config.framework.json.NodeAdapter;
import tools.jackson.databind.JsonNode;

class FaresConfigurationTest extends JsonSupport {

  @Test
  void unknownFareOptionUsesBuildConfigDiagnostics() {
    var root = new NodeAdapter(
      jsonNodeForTest(
        """
        { "fares": { "type": "combine-interlined-legs", "mdoe": "same-route" } }
        """
      ),
      "fares test"
    );
    new BuildConfig(root, false);
    var warnings = new ArrayList<String>();
    root.logAllWarnings(warnings::add);
    assertTrue(warnings.stream().anyMatch(message -> message.contains("fares.mdoe")));
  }

  @Test
  void houston() {
    var node = jsonNodeForTest("\"highestFareInFreeTransferWindow\"");
    var service = createService(node);
    assertInstanceOf(HighestFareInFreeTransferWindowFareService.class, service);
  }

  @Test
  void houstonWithParams() {
    var node = jsonNodeForTest(
      """
        {
          "type": "highestFareInFreeTransferWindow",
          "freeTransferWindow": "30m",
          "analyzeInterlinedTransfers": true
        }
      """
    );
    var service = createService(node);
    assertInstanceOf(HighestFareInFreeTransferWindowFareService.class, service);

    var houston = (HighestFareInFreeTransferWindowFareService) service;
    assertEquals(Duration.ofMinutes(30), houston.freeTransferWindow());
    assertTrue(houston.analyzeInterlinedTransfers());
  }

  @Test
  void combineInterlinedLegs() {
    var node = jsonNodeForTest("\"combine-interlined-legs\"");
    var service = createService(node);
    assertInstanceOf(CombinedInterlinedLegsFareService.class, service);
  }

  @Test
  void combineInterlinedLegsWithParams() {
    var node = jsonNodeForTest(
      """
        {
          "type": "combine-interlined-legs",
          "mode": "SAME_ROUTE"
        }
      """
    );
    var service = createService(node);
    assertInstanceOf(CombinedInterlinedLegsFareService.class, service);

    var s = (CombinedInterlinedLegsFareService) service;
    assertEquals(SAME_ROUTE, s.mode());
  }

  @ParameterizedTest
  @ValueSource(strings = { "{}", "null", "{\"type\":null}", "\"off\"" })
  void missingTypeUsesTheDefaultFactory(String document) {
    assertInstanceOf(
      NoopFareServiceFactory.class,
      FaresConfiguration.createFactory(config(jsonNodeForTest(document)))
    );
  }

  @ParameterizedTest
  @ValueSource(strings = { "\"seattle\"", "{\"type\":\"seattle\"}" })
  void invalidTypeFailsWhenReadingBuildConfig(String document) {
    var error = assertThrows(OtpAppException.class, () -> config(jsonNodeForTest(document)));
    assertTrue(error.getMessage().contains("Unknown fare type"));
  }

  @Test
  void configuredFactoryOptionsSurviveGraphSerialization() {
    var houstonConfig = config(
      jsonNodeForTest(
        """
        { "type": "highest-fare-in-free-transfer-window", "freeTransferWindow": "30m", "analyzeInterlinedTransfers": true }
        """
      )
    );
    var houston = assertInstanceOf(
      HighestFareInFreeTransferWindowFareService.class,
      writeAndRead(FaresConfiguration.createFactory(houstonConfig)).makeFareService()
    );
    assertEquals(Duration.ofMinutes(30), houston.freeTransferWindow());
    assertTrue(houston.analyzeInterlinedTransfers());

    var combinedConfig = config(
      jsonNodeForTest(
        """
        { "type": "combine-interlined-legs", "mode": "same-route" }
        """
      )
    );
    var combined = assertInstanceOf(
      CombinedInterlinedLegsFareService.class,
      writeAndRead(FaresConfiguration.createFactory(combinedConfig)).makeFareService()
    );
    assertEquals(SAME_ROUTE, combined.mode());
  }

  private static FareService createService(JsonNode node) {
    return FaresConfiguration.createFactory(config(node)).makeFareService();
  }

  private static FaresConfig config(JsonNode node) {
    var root = jsonNodeForTest("{\"fares\":" + node + "}");
    return new BuildConfig(root, "fares test", false).fareConfig;
  }
}
