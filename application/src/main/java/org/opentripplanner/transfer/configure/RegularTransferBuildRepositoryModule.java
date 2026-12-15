package org.opentripplanner.transfer.configure;

import dagger.Module;
import dagger.Provides;
import jakarta.inject.Singleton;
import org.opentripplanner.street.api.path.SerializableStreetPath;
import org.opentripplanner.transit.transfer.regular.RegularTransferBuildRepository;
import org.opentripplanner.transit.transfer.regular.configure.RegularTransferFactory;

@Module
public class RegularTransferBuildRepositoryModule {

  @Provides
  @Singleton
  public RegularTransferBuildRepository<SerializableStreetPath> provideRegularTransferBuildRepository() {
    return RegularTransferFactory.createBuildRepository();
  }
}
