package org.opentripplanner.street.service.streetdetails.configure;

import dagger.Binds;
import dagger.Module;
import org.opentripplanner.street.service.streetdetails.StreetDetailsService;
import org.opentripplanner.street.service.streetdetails.internal.DefaultStreetDetailsService;

@Module
public interface StreetDetailsServiceModule {
  @Binds
  StreetDetailsService bind(DefaultStreetDetailsService service);
}
