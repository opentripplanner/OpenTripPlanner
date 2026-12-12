package org.opentripplanner.standalone.config.configure;

import dagger.Module;
import dagger.Provides;
import jakarta.inject.Singleton;
import org.opentripplanner.ext.configreport.ConfigReportService;
import org.opentripplanner.raptor.RaptorServiceFactory;
import org.opentripplanner.raptor.api.request.RaptorEnvironment;
import org.opentripplanner.routing.algorithm.raptoradapter.transit.TripSchedule;
import org.opentripplanner.routing.api.request.RouteRequest;
import org.opentripplanner.standalone.config.BuildConfig;
import org.opentripplanner.standalone.config.ConfigModel;
import org.opentripplanner.standalone.config.DebugUiConfig;
import org.opentripplanner.standalone.config.OtpConfig;
import org.opentripplanner.standalone.config.RouterConfig;
import org.opentripplanner.standalone.config.routerconfig.RaptorEnvironmentFactory;
import org.opentripplanner.transit.transfer.regular.api.parameters.TransferParameters;

/**
 * Map {@link ConfigModel} into more specific types like {@link BuildConfig} to simplify DI in other
 * modules.
 */
@Module
public class ConfigModule {

  @Provides
  static OtpConfig provideOtpConfig(ConfigModel model) {
    return model.otpConfig();
  }

  @Provides
  static BuildConfig provideBuildConfig(ConfigModel model) {
    return model.buildConfig();
  }

  @Provides
  static TransferParameters<RouteRequest> provideTransferParameters(ConfigModel model) {
    return model.transferParameters();
  }

  @Provides
  static RouterConfig provideRouterConfig(ConfigModel model) {
    return model.routerConfig();
  }

  @Provides
  @Singleton
  static ConfigReportService provideConfigReportService(ConfigModel model) {
    return new ConfigReportService(model.otpConfig(), model.buildConfig(), model.routerConfig());
  }

  @Provides
  static DebugUiConfig provideDebugUiConfig(ConfigModel model) {
    return model.debugUiConfig();
  }

  @Provides
  @Singleton
  static RaptorServiceFactory<TripSchedule> providesRaptorServiceFactory(
    RouterConfig routerConfig,
    RaptorEnvironment environment
  ) {
    return new RaptorServiceFactory<>(routerConfig.transitTuningConfig(), environment);
  }

  @Provides
  @Singleton
  static RaptorEnvironment providesRaptorEnvironment(RouterConfig routerConfig) {
    int searchThreadPoolSize = routerConfig.transitTuningConfig().searchThreadPoolSize();
    return RaptorEnvironmentFactory.create(searchThreadPoolSize);
  }
}
