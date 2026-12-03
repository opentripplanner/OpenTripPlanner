package org.opentripplanner.ext.actuatorconfig;

import org.opentripplanner.framework.application.OtpFileNames;
import org.opentripplanner.standalone.config.BuildConfig;
import org.opentripplanner.standalone.config.OtpConfig;
import org.opentripplanner.standalone.config.RouterConfig;
import org.opentripplanner.standalone.config.framework.json.NodeAdapter;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.JsonNodeFactory;

/**
 * Report the configuration OTP is running with, as it is read: variables like {@code ${NAME}} are
 * reported as they are, not resolved. So a secret injected with a variable is not reported.
 * <p>
 * The {@code ${file:NAME}} and {@code ${env:NAME}} directives are replaced before the config is
 * parsed, so the inserted text is reported. The build-config and router-config are the ones used,
 * also when they are loaded from the graph.
 */
public class ActuatorConfigService {

  private final OtpConfig otpConfig;
  private final BuildConfig buildConfig;
  private final RouterConfig routerConfig;

  public ActuatorConfigService(
    OtpConfig otpConfig,
    BuildConfig buildConfig,
    RouterConfig routerConfig
  ) {
    this.otpConfig = otpConfig;
    this.buildConfig = buildConfig;
    this.routerConfig = routerConfig;
  }

  public JsonNode otpConfig() {
    return report(otpConfig.root);
  }

  public JsonNode buildConfig() {
    return report(buildConfig.asNodeAdapter());
  }

  public JsonNode routerConfig() {
    return report(routerConfig.asNodeAdapter());
  }

  /** All three config files in one JSON object, keyed by file name. */
  public JsonNode all() {
    var result = JsonNodeFactory.instance.objectNode();
    result.set(OtpFileNames.OTP_CONFIG_FILENAME, otpConfig());
    result.set(OtpFileNames.BUILD_CONFIG_FILENAME, buildConfig());
    result.set(OtpFileNames.ROUTER_CONFIG_FILENAME, routerConfig());
    return result;
  }

  /** Return a copy, so the config is not changed by the caller. A missing config is empty. */
  private static JsonNode report(NodeAdapter config) {
    var json = config.rawNode();
    return json.isMissingNode() ? JsonNodeFactory.instance.objectNode() : json.deepCopy();
  }
}
