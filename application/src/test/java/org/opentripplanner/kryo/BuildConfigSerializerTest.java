package org.opentripplanner.kryo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.opentripplanner.model.projectinfo.OtpProjectInfo.projectInfo;
import static org.opentripplanner.routing.graph.kryosupport.KryoTestHelper.writeAndRead;

import org.junit.jupiter.api.Test;
import org.opentripplanner.standalone.config.BuildConfig;
import org.opentripplanner.standalone.config.framework.file.ConfigFileLoader;
import org.opentripplanner.standalone.config.framework.json.ConfigVariableResolver;
import org.opentripplanner.standalone.config.framework.json.NodeAdapter;

class BuildConfigSerializerTest {

  @Test
  void roundTripDefaultConfig() {
    BuildConfig read = writeAndRead(BuildConfig.DEFAULT);
    assertEquals(BuildConfig.DEFAULT.toJson(), read.toJson());
  }

  @Test
  void roundTripConfigWithValues() {
    var json = "{ configVersion: \"v1\", subwayAccessTime: 3.5, maxStopToShapeSnapDistance: 77 }";
    var original = new BuildConfig(ConfigFileLoader.nodeFromString(json, "test"), "test", false);

    BuildConfig read = writeAndRead(original);

    assertEquals("v1", read.configVersion);
    assertEquals(original.subwayAccessTime, read.subwayAccessTime);
    assertEquals(original.toJson(), read.toJson());
  }

  /** The graph holds the variable, not its value. It is resolved when the graph is loaded. */
  @Test
  void variablesAreSerializedUnresolved() {
    var json = "{ configVersion: \"v-${maven.version}\" }";
    var original = new BuildConfig(ConfigFileLoader.nodeFromString(json, "test"), "test", false);

    BuildConfig read = writeAndRead(original);

    assertTrue(read.toJson().contains("v-${maven.version}"), read.toJson());
    assertEquals("v-" + projectInfo().version.version, read.configVersion);
  }

  /** The graph may be loaded in another environment, a missing variable is kept as is. */
  @Test
  void missingVariableIsKeptWhenTheGraphIsLoaded() {
    var json = "{ configVersion: \"${NONE_EXISTING_ENV_VARIABLE}\" }";
    var node = ConfigFileLoader.nodeFromString(json, "test");
    var original = new BuildConfig(
      new NodeAdapter(node, "test", ConfigVariableResolver.KEEP_MISSING),
      false
    );

    BuildConfig read = writeAndRead(original);

    assertEquals("${NONE_EXISTING_ENV_VARIABLE}", read.configVersion);
  }

  /** A typed parameter cannot hold the placeholder, the default value is used. */
  @Test
  void missingVariableInTypedParameterGivesDefault() {
    var json = "{ maxStopToShapeSnapDistance: \"${NONE_EXISTING_ENV_VARIABLE}\" }";
    var node = ConfigFileLoader.nodeFromString(json, "test");
    var original = new BuildConfig(
      new NodeAdapter(node, "test", ConfigVariableResolver.KEEP_MISSING),
      false
    );

    BuildConfig read = writeAndRead(original);

    assertEquals(BuildConfig.DEFAULT.maxStopToShapeSnapDistance, read.maxStopToShapeSnapDistance);
  }
}
