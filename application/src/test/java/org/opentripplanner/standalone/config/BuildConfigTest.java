package org.opentripplanner.standalone.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.fail;
import static org.opentripplanner.ext.fares.FaresConfig.FareServiceType.HIGHEST_FARE_IN_FREE_TRANSFER_WINDOW;
import static org.opentripplanner.framework.application.OtpFileNames.BUILD_CONFIG_FILENAME;
import static org.opentripplanner.graph_builder.module.BoardingLocationCoordinateSource.TRANSIT;
import static org.opentripplanner.standalone.config.framework.json.JsonSupport.jsonNodeForTest;
import static org.opentripplanner.standalone.config.framework.json.JsonSupport.jsonNodeFromResource;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.opentripplanner.osm.model.CompoundRefTagGroup;
import org.opentripplanner.standalone.config.framework.json.NodeAdapter;

class BuildConfigTest {

  private static final String SOURCE = "BuildConfigTest";

  /**
   * Test that the build-config.json example used in documentation is valid.
   */
  @Test
  void validateExample() {
    var node = jsonNodeFromResource("standalone/config/" + BUILD_CONFIG_FILENAME);

    // Setup so we get access to the NodeAdapter
    var a = new NodeAdapter(node, SOURCE);
    new BuildConfig(a, false);

    // Test for unused parameters
    var buf = new StringBuilder();
    a.logAllWarnings(m -> buf.append("\n").append(m));
    if (!buf.isEmpty()) {
      fail(buf.toString());
    }
  }

  @Test
  public void boardingLocationRefs() {
    var node = jsonNodeForTest("{ 'boardingLocations' : { 'refTags' : ['a-ha', 'royksopp'] } }");

    var subject = new BuildConfig(node, "Test", false);

    assertEquals(Set.of("a-ha", "royksopp"), subject.boardingLocations.refTags());
  }

  @Test
  public void boardingLocationCoordinateSource() {
    var node = jsonNodeForTest("{ 'boardingLocations' : { 'coordinateSource' : 'transit' } }");

    var subject = new BuildConfig(node, "Test", false);

    assertEquals(TRANSIT, subject.boardingLocations.coordinateSource());
  }

  @Test
  public void elevatorRefTags() {
    var node = jsonNodeForTest(
      "{ 'elevatorRefTags' : [ {'tagGroup': ['ref']}, {'tagGroup': ['manufacturer', 'ref']} ] }"
    );

    var subject = new BuildConfig(node, "Test", false);

    assertEquals(
      List.of(CompoundRefTagGroup.of("ref"), CompoundRefTagGroup.of("manufacturer", "ref")),
      subject.elevatorRefTags
    );
  }

  @Test
  public void fareService() {
    var node = jsonNodeForTest("{ 'fares' : \"highestFareInFreeTransferWindow\" }");
    var conf = new BuildConfig(node, "Test", false);
    assertEquals(HIGHEST_FARE_IN_FREE_TRANSFER_WINDOW, conf.fareConfig.type());
  }

  @Test
  public void transitShapeSimplificationToleranceMetersDefaultsToDisabled() {
    var node = jsonNodeForTest("{ }");
    var subject = new BuildConfig(node, "Test", false);

    assertEquals(0.0, subject.transitShapeSimplificationToleranceMeters());
  }

  @Test
  public void transitShapeSimplificationToleranceMeters() {
    var node = jsonNodeForTest("{ 'transitShapeSimplificationToleranceMeters' : 5.0 }");
    var subject = new BuildConfig(node, "Test", false);

    assertEquals(5.0, subject.transitShapeSimplificationToleranceMeters());
  }

  @Test
  public void transitShapeSimplificationToleranceMetersClampsNegativeValueToZero() {
    var node = jsonNodeForTest("{ 'transitShapeSimplificationToleranceMeters' : -5.0 }");
    var subject = new BuildConfig(node, "Test", false);

    assertEquals(0.0, subject.transitShapeSimplificationToleranceMeters());
  }
}
