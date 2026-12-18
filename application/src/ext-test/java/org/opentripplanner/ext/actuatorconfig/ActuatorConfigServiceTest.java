package org.opentripplanner.ext.actuatorconfig;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.opentripplanner.model.projectinfo.OtpProjectInfo.projectInfo;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.opentripplanner.framework.application.OtpFileNames;
import org.opentripplanner.standalone.config.BuildConfig;
import org.opentripplanner.standalone.config.OtpConfigLoader;
import org.opentripplanner.standalone.config.RouterConfig;

class ActuatorConfigServiceTest {

  /** The report has the variables, not their values. */
  @Test
  void variablesAreNotResolved() {
    var loader = OtpConfigLoader.fromString(
      """
      {
        configVersion: "v-${maven.version}",
        updaters: [
          {
            type: "real-time-alerts",
            feedId: "f",
            url: "https://example.com/alerts",
            headers: { Authorization: "Bearer ${maven.version}" }
          }
        ]
      }
      """
    );
    var router = loader.loadRouterConfig();
    var version = projectInfo().version.version;

    // The config uses the value
    assertEquals("v-" + version, router.getConfigVersion());

    var text = new ActuatorConfigService(loader.loadOtpConfig(), BuildConfig.DEFAULT, router)
      .routerConfig()
      .toString();

    assertTrue(text.contains("v-${maven.version}"), text);
    assertTrue(text.contains("Bearer ${maven.version}"), text);
    assertTrue(text.contains("https://example.com/alerts"), text);
    assertFalse(text.contains(version), text);
  }

  @Test
  void allConfigFiles() {
    var loader = OtpConfigLoader.fromString("{ configVersion: \"v1\" }");
    var subject = new ActuatorConfigService(
      loader.loadOtpConfig(),
      BuildConfig.DEFAULT,
      RouterConfig.DEFAULT
    );
    var all = subject.all();

    assertEquals(
      List.of(
        OtpFileNames.OTP_CONFIG_FILENAME,
        OtpFileNames.BUILD_CONFIG_FILENAME,
        OtpFileNames.ROUTER_CONFIG_FILENAME
      ),
      List.copyOf(all.propertyNames())
    );
    assertEquals(
      "{\"configVersion\":\"v1\"}",
      all.get(OtpFileNames.OTP_CONFIG_FILENAME).toString()
    );
    // A missing config is reported as an empty object
    assertEquals("{}", all.get(OtpFileNames.ROUTER_CONFIG_FILENAME).toString());
  }
}
