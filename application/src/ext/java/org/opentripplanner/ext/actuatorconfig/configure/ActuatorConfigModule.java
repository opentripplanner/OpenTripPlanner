package org.opentripplanner.ext.actuatorconfig.configure;

import dagger.Module;
import dagger.Provides;
import jakarta.inject.Singleton;
import org.opentripplanner.ext.actuatorconfig.ActuatorConfigService;
import org.opentripplanner.standalone.config.ConfigModel;

@Module
public class ActuatorConfigModule {

  /**
   * The config model may be updated with the config embedded in the graph when the graph is
   * loaded. The service is created on the first request, after that.
   */
  @Provides
  @Singleton
  static ActuatorConfigService provideActuatorConfigService(ConfigModel model) {
    return new ActuatorConfigService(model.otpConfig(), model.buildConfig(), model.routerConfig());
  }
}
