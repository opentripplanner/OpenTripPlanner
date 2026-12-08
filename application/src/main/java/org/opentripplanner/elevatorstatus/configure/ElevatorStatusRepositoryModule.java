package org.opentripplanner.elevatorstatus.configure;

import dagger.Module;
import dagger.Provides;
import jakarta.inject.Singleton;
import org.opentripplanner.core.framework.transaction.configure.TransitDomain;
import org.opentripplanner.core.model.transaction.RepositoryHandle;
import org.opentripplanner.core.model.transaction.RepositoryRegistry;
import org.opentripplanner.transit.elevatorstatus.ElevatorStatusRepository;
import org.opentripplanner.transit.elevatorstatus.ElevatorStatusRepositorySnapshot;
import org.opentripplanner.transit.elevatorstatus.configure.ElevatorStatusFactory;

/**
 * Registers the elevator status repository on the transit domain's transaction framework. It is
 * registered there, and not on the street domain, so a status change and the transit data derived
 * from it are written on the same writer thread. All elevators are in service at startup.
 */
@Module
public abstract class ElevatorStatusRepositoryModule {

  @Provides
  @Singleton
  public static RepositoryHandle<
    ElevatorStatusRepositorySnapshot,
    ElevatorStatusRepository
  > elevatorStatusRepositoryHandle(@TransitDomain RepositoryRegistry repositoryRegistry) {
    return ElevatorStatusFactory.registerRepository(repositoryRegistry);
  }
}
