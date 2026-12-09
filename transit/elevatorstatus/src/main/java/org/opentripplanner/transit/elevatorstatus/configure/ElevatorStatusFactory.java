package org.opentripplanner.transit.elevatorstatus.configure;

import org.opentripplanner.core.model.transaction.RepositoryHandle;
import org.opentripplanner.core.model.transaction.RepositoryRegistry;
import org.opentripplanner.transit.elevatorstatus.ElevatorStatusRepository;
import org.opentripplanner.transit.elevatorstatus.ElevatorStatusRepositorySnapshot;
import org.opentripplanner.transit.elevatorstatus.ElevatorStatusService;
import org.opentripplanner.transit.elevatorstatus.internal.DefaultElevatorStatusRepository;
import org.opentripplanner.transit.elevatorstatus.internal.DefaultElevatorStatusService;
import org.opentripplanner.transit.elevatorstatus.internal.ElevatorStatusRepositoryLifecycle;

/**
 * Creates the implementations of the elevator-status component, so code outside the component
 * never references its {@code internal} classes. This module has no dependency injection.
 */
public final class ElevatorStatusFactory {

  private ElevatorStatusFactory() {}

  /**
   * Register an empty elevator status repository on the given transaction framework: all elevators
   * are in service. Registration is not thread-safe, so do it at startup.
   */
  public static RepositoryHandle<
    ElevatorStatusRepositorySnapshot,
    ElevatorStatusRepository
  > registerRepository(RepositoryRegistry repositoryRegistry) {
    return repositoryRegistry.registerRepository(
      new DefaultElevatorStatusRepository(),
      new ElevatorStatusRepositoryLifecycle()
    );
  }

  /** Create the service that reads the status of the elevators from the given snapshot. */
  public static ElevatorStatusService createService(ElevatorStatusRepositorySnapshot snapshot) {
    return new DefaultElevatorStatusService(snapshot);
  }
}
