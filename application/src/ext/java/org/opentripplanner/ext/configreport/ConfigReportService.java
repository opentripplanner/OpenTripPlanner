package org.opentripplanner.ext.configreport;

import java.util.LinkedHashMap;
import java.util.Map;
import org.opentripplanner.framework.application.OtpFileNames;
import org.opentripplanner.standalone.config.BuildConfig;
import org.opentripplanner.standalone.config.OtpConfig;
import org.opentripplanner.standalone.config.RouterConfig;
import tools.jackson.databind.JsonNode;

/**
 * Report the configuration OTP is running with, with sensitive values masked.
 * <p>
 * The configuration is masked in two steps. First, the config model masks all sensitive parameters
 * and all parameters it does not know. Then the {@link ConfigMasker} masks all URLs.
 */
public class ConfigReportService {

  private final OtpConfig otpConfig;
  private final BuildConfig buildConfig;
  private final RouterConfig routerConfig;
  private final ConfigMasker masker;

  public ConfigReportService(
    OtpConfig otpConfig,
    BuildConfig buildConfig,
    RouterConfig routerConfig
  ) {
    this.otpConfig = otpConfig;
    this.buildConfig = buildConfig;
    this.routerConfig = routerConfig;
    this.masker = new ConfigMasker();
  }

  public JsonNode otpConfig() {
    return masked(otpConfig.root.toMaskedJson(ConfigMasker.MASK));
  }

  public JsonNode buildConfig() {
    return masked(buildConfig.asNodeAdapter().toMaskedJson(ConfigMasker.MASK));
  }

  public JsonNode routerConfig() {
    return masked(routerConfig.asNodeAdapter().toMaskedJson(ConfigMasker.MASK));
  }

  /** All three config files, keyed by file name. */
  public Map<String, JsonNode> all() {
    var result = new LinkedHashMap<String, JsonNode>();
    result.put(OtpFileNames.OTP_CONFIG_FILENAME, otpConfig());
    result.put(OtpFileNames.BUILD_CONFIG_FILENAME, buildConfig());
    result.put(OtpFileNames.ROUTER_CONFIG_FILENAME, routerConfig());
    return result;
  }

  private JsonNode masked(JsonNode node) {
    return masker.mask(node);
  }
}
