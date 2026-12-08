package org.opentripplanner.service.elevatorstatusupdate.internal;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.opentripplanner.core.model.transaction.RepositoryHandle;
import org.opentripplanner.core.model.transaction.RepositoryRegistry;
import org.opentripplanner.service.elevatorstatusupdate.ElevatorStatusUpdateService;
import org.opentripplanner.service.elevatorstatusupdate.PreparedElevatorStatusUpdate;
import org.opentripplanner.street.elevator.ElevatorEdgeIndex;
import org.opentripplanner.transit.elevatorstatus.ElevatorStatusRepositorySnapshot;
import org.opentripplanner.transit.elevatorstatus.model.ElevatorStatus;
import org.opentripplanner.transit.transfer.regular.RegularTransferRepositorySnapshot;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Prepares the elevator status and the transfers against snapshots read in one transaction scope,
 * so both are from the same commit.
 */
public class DefaultElevatorStatusUpdateService implements ElevatorStatusUpdateService {

  private static final Logger LOG = LoggerFactory.getLogger(
    DefaultElevatorStatusUpdateService.class
  );

  private final ElevatorEdgeIndex elevatorEdgeIndex;
  private final RepositoryRegistry repositoryRegistry;
  private final RepositoryHandle<ElevatorStatusRepositorySnapshot, ?> elevatorStatusHandle;
  private final RepositoryHandle<
    ? extends RegularTransferRepositorySnapshot<?, ?>,
    ?
  > regularTransferHandle;

  /**
   * @param repositoryRegistry the registry of the transit domain, the repositories of both handles
   *                           must be registered in it
   */
  public DefaultElevatorStatusUpdateService(
    ElevatorEdgeIndex elevatorEdgeIndex,
    RepositoryRegistry repositoryRegistry,
    RepositoryHandle<ElevatorStatusRepositorySnapshot, ?> elevatorStatusHandle,
    RepositoryHandle<? extends RegularTransferRepositorySnapshot<?, ?>, ?> regularTransferHandle
  ) {
    this.elevatorEdgeIndex = elevatorEdgeIndex;
    this.repositoryRegistry = repositoryRegistry;
    this.elevatorStatusHandle = elevatorStatusHandle;
    this.regularTransferHandle = regularTransferHandle;
    LOG.info(
      "Elevator status updates: {} elevators with an id in the graph",
      elevatorEdgeIndex.elevatorIds().size()
    );
  }

  @Override
  public PreparedElevatorStatusUpdate prepare(Collection<ElevatorStatus> statuses) {
    var scope = repositoryRegistry.scope();
    var elevatorChange = elevatorStatusHandle
      .repositorySnapshot(scope)
      .changeElevatorStatus()
      .setStatuses(List.copyOf(statuses))
      .prepare();
    var unknownIds = new HashSet<String>();
    for (var status : elevatorChange.statuses()) {
      if (!elevatorEdgeIndex.setOutOfService(status.elevatorId(), !status.inService())) {
        unknownIds.add(status.elevatorId());
      }
    }
    if (elevatorChange.outOfServiceChanged()) {
      logUnknown(unknownIds, elevatorChange.outOfServiceIds());
    }
    // Cheap if the elevators out of service did not change
    var transferChange = regularTransferHandle
      .repositorySnapshot(scope)
      .changeTransfers()
      .closeFacilities(elevatorChange.outOfServiceIds())
      .prepare();
    return new DefaultPreparedElevatorStatusUpdate(elevatorChange, transferChange);
  }

  private static void logUnknown(Set<String> unknownIds, Set<String> outOfServiceIds) {
    var unknownOutOfService = new HashSet<>(unknownIds);
    unknownOutOfService.retainAll(outOfServiceIds);
    if (!unknownOutOfService.isEmpty()) {
      LOG.warn(
        "Elevators out of service that are not in the street graph: {}",
        unknownOutOfService
      );
    }
  }
}
