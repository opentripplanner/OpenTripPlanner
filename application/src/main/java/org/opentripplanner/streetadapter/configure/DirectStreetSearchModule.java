package org.opentripplanner.streetadapter.configure;

import dagger.Module;
import dagger.Provides;
import jakarta.inject.Singleton;
import org.opentripplanner.framework.application.OTPRequestTimeoutException;
import org.opentripplanner.service.vehiclerental.VehicleRentalService;
import org.opentripplanner.street.api.search.DirectStreetSearch;
import org.opentripplanner.street.search.direct.DefaultDirectStreetSearch;
import org.opentripplanner.street.service.StreetLimitationParametersService;

/**
 * Provides the one {@link DirectStreetSearch}, shared by all requests. Before each street search,
 * it checks that the HTTP request has not timed out.
 */
@Module
public abstract class DirectStreetSearchModule {

  @Provides
  @Singleton
  public static DirectStreetSearch directStreetSearch(
    StreetLimitationParametersService streetLimitationParametersService,
    VehicleRentalService vehicleRentalService
  ) {
    return new DefaultDirectStreetSearch(
      streetLimitationParametersService,
      vehicleRentalService,
      OTPRequestTimeoutException::checkForTimeout
    );
  }
}
