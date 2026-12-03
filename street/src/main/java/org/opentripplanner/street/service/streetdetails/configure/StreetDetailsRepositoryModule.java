package org.opentripplanner.street.service.streetdetails.configure;

import dagger.Binds;
import dagger.Module;
import org.opentripplanner.street.service.streetdetails.StreetDetailsRepository;
import org.opentripplanner.street.service.streetdetails.internal.DefaultStreetDetailsRepository;

@Module
public interface StreetDetailsRepositoryModule {
  @Binds
  StreetDetailsRepository bind(DefaultStreetDetailsRepository repository);
}
