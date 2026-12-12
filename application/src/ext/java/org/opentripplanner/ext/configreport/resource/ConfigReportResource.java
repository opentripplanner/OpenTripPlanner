package org.opentripplanner.ext.configreport.resource;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import java.util.Map;
import org.opentripplanner.ext.configreport.ConfigReportService;
import tools.jackson.databind.JsonNode;

/**
 * Report the configuration (otp-config, build-config and router-config) OTP is running with.
 * Sensitive values are masked, see {@link ConfigReportService}.
 */
@Path("/report/config")
@Produces(MediaType.APPLICATION_JSON)
public class ConfigReportResource {

  private final ConfigReportService service;

  @SuppressWarnings("unused")
  public ConfigReportResource(@Context ConfigReportService service) {
    this.service = service;
  }

  @GET
  public Map<String, JsonNode> all() {
    return service.all();
  }

  @GET
  @Path("/otp-config.json")
  public JsonNode otpConfig() {
    return service.otpConfig();
  }

  @GET
  @Path("/build-config.json")
  public JsonNode buildConfig() {
    return service.buildConfig();
  }

  @GET
  @Path("/router-config.json")
  public JsonNode routerConfig() {
    return service.routerConfig();
  }
}
