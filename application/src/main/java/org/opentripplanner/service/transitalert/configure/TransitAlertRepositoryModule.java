package org.opentripplanner.service.transitalert.configure;

import dagger.Module;
import dagger.Provides;
import jakarta.inject.Singleton;
import org.opentripplanner.core.framework.transaction.configure.TransitDomain;
import org.opentripplanner.core.model.transaction.RepositoryHandle;
import org.opentripplanner.core.model.transaction.RepositoryRegistry;
import org.opentripplanner.service.transitalert.TransitAlertRepository;
import org.opentripplanner.service.transitalert.TransitAlertRepositorySnapshot;
import org.opentripplanner.service.transitalert.internal.DefaultTransitAlertRepository;
import org.opentripplanner.service.transitalert.internal.TransitAlertRepositoryLifecycle;

@Module
public abstract class TransitAlertRepositoryModule {

  @Provides
  @Singleton
  public static RepositoryHandle<
    TransitAlertRepositorySnapshot,
    TransitAlertRepository
  > transitAlertRepositoryHandle(@TransitDomain RepositoryRegistry repositoryRegistry) {
    return repositoryRegistry.registerRepository(
      new DefaultTransitAlertRepository(),
      new TransitAlertRepositoryLifecycle()
    );
  }
}
