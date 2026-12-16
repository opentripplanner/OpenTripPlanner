package org.opentripplanner.standalone.config;

import static org.junit.jupiter.api.Assertions.fail;
import static org.opentripplanner.framework.application.OtpFileNames.BUILD_CONFIG_FILENAME;
import static org.opentripplanner.framework.application.OtpFileNames.DEBUG_UI_CONFIG_FILENAME;
import static org.opentripplanner.framework.application.OtpFileNames.ROUTER_CONFIG_FILENAME;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Consumer;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.opentest4j.AssertionFailedError;
import org.opentripplanner.generate.doc.framework.GeneratesDocumentation;
import org.opentripplanner.standalone.config.framework.json.ConfigVariableResolver;
import org.opentripplanner.standalone.config.framework.json.JsonSupport;
import org.opentripplanner.standalone.config.framework.json.NodeAdapter;
import org.opentripplanner.test.support.FilePatternSource;
import org.opentripplanner.transit.speed_test.options.SpeedTestConfig;

@GeneratesDocumentation
public class ExampleConfigTest {

  @FilePatternSource(
    pattern = {
      "test/performance/**/" + ROUTER_CONFIG_FILENAME,
      "application/src/test/resources/standalone/config/**/" + ROUTER_CONFIG_FILENAME,
      "application/src/ext-test/resources/**/" + ROUTER_CONFIG_FILENAME,
    }
  )
  @ParameterizedTest(name = "Check validity of {0}")
  void routerConfig(Path filename) {
    testConfig(filename, a -> new RouterConfig(a, true));
  }

  @FilePatternSource(
    pattern = {
      "application/src/test/resources/standalone/config/**/" + BUILD_CONFIG_FILENAME,
      "application/src/ext-test/resources/**/" + BUILD_CONFIG_FILENAME,
    }
  )
  @ParameterizedTest(name = "Check validity of {0}")
  void buildConfig(Path filename) {
    testConfig(filename, a -> new BuildConfig(a, true));
  }

  @FilePatternSource(pattern = "test/performance/**/speed-test-config.json")
  @ParameterizedTest(name = "Check validity of {0}")
  void speedTestConfig(Path filename) {
    testConfig(filename, SpeedTestConfig::createFromConfig);
  }

  @FilePatternSource(pattern = { "test/performance/**/otp-config.json" })
  @ParameterizedTest(name = "Check validity of {0}")
  void otpConfig(Path filename) {
    testConfig(filename, nodeAdapter -> new OtpConfig(nodeAdapter, true));
  }

  @FilePatternSource(
    pattern = { "application/src/test/resources/standalone/config/" + DEBUG_UI_CONFIG_FILENAME }
  )
  @ParameterizedTest(name = "Check validity of {0}")
  void debugUiConfig(Path filename) {
    testConfig(filename, nodeAdapter -> new DebugUiConfig(nodeAdapter, true));
  }

  @FilePatternSource(
    pattern = { "application/src/test/resources/standalone/config/invalid-config.json" }
  )
  @ParameterizedTest(name = "Fail when parsing an invalid config from {0}")
  void failInvalidConfig(Path filename) {
    Assertions.assertThrows(AssertionFailedError.class, () ->
      testConfig(filename, a -> new BuildConfig(a, true))
    );
  }

  private void testConfig(Path path, Consumer<NodeAdapter> buildConfig) {
    try {
      // The environment directives are replaced in the text, the variables when a value is read
      var json = Files.readString(path).replaceAll("\\$\\{env:[.\\w]+}", "some-value");
      var node = JsonSupport.jsonNodeFromString(json);
      var a = new NodeAdapter(node, path.toString(), ConfigVariableResolver.of(n -> "some-value"));
      buildConfig.accept(a);

      // Test for unused parameters
      var buf = new StringBuilder();
      a.logAllWarnings(m -> buf.append("\n").append(m));
      if (!buf.isEmpty()) {
        fail(buf.toString());
      }
    } catch (IOException e) {
      throw new RuntimeException(e);
    }
  }
}
