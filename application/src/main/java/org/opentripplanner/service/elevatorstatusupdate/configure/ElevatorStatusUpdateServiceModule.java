package org.opentripplanner.service.elevatorstatusupdate.configure;

import dagger.Module;
import dagger.Provides;
import jakarta.inject.Singleton;
import org.opentripplanner.core.framework.transaction.configure.TransitDomain;
import org.opentripplanner.core.model.transaction.RepositoryHandle;
import org.opentripplanner.core.model.transaction.RepositoryRegistry;
import org.opentripplanner.place.api.NearbyStop;
import org.opentripplanner.routing.api.request.RouteRequest;
import org.opentripplanner.service.elevatorstatus.ElevatorStatusRepository;
import org.opentripplanner.service.elevatorstatus.ElevatorStatusRepositorySnapshot;
import org.opentripplanner.service.elevatorstatusupdate.ElevatorStatusUpdateService;
import org.opentripplanner.service.elevatorstatusupdate.internal.DefaultElevatorStatusUpdateService;
import org.opentripplanner.street.elevator.ElevatorEdgeIndex;
import org.opentripplanner.transit.transfer.regular.RegularTransferRepository;
import org.opentripplanner.transit.transfer.regular.RegularTransferRepositorySnapshot;

@Module
public abstract class ElevatorStatusUpdateServiceModule {

  @Provides
  @Singleton
  public static ElevatorStatusUpdateService elevatorStatusUpdateService(
    ElevatorEdgeIndex elevatorEdgeIndex,
    @TransitDomain RepositoryRegistry repositoryRegistry,
    RepositoryHandle<
      ElevatorStatusRepositorySnapshot,
      ElevatorStatusRepository
    > elevatorStatusHandle,
    RepositoryHandle<
      RegularTransferRepositorySnapshot<NearbyStop, RouteRequest>,
      RegularTransferRepository<NearbyStop>
    > regularTransferHandle
  ) {
    return new DefaultElevatorStatusUpdateService(
      elevatorEdgeIndex,
      repositoryRegistry,
      elevatorStatusHandle,
      regularTransferHandle
    );
  }
}
