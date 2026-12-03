package org.opentripplanner.ext.actuatorconfig.resource;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import org.opentripplanner.ext.actuatorconfig.ActuatorConfigService;

/**
 * Report the configuration (otp-config, build-config and router-config) OTP is running with, see
 * {@link ActuatorConfigService}.
 * <p>
 * The JSON is returned as text. The resource is also served by the Actuator web application, which
 * has no JSON provider.
 */
@Path("/actuators/config")
@Produces(MediaType.APPLICATION_JSON)
public class ActuatorConfigResource {

  private final ActuatorConfigService service;

  @SuppressWarnings("unused")
  public ActuatorConfigResource(@Context ActuatorConfigService service) {
    this.service = service;
  }

  @GET
  public String all() {
    return service.all().toPrettyString();
  }

  @GET
  @Path("/otp-config.json")
  public String otpConfig() {
    return service.otpConfig().toPrettyString();
  }

  @GET
  @Path("/build-config.json")
  public String buildConfig() {
    return service.buildConfig().toPrettyString();
  }

  @GET
  @Path("/router-config.json")
  public String routerConfig() {
    return service.routerConfig().toPrettyString();
  }
}
