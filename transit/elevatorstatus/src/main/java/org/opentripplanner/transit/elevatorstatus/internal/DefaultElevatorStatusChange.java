package org.opentripplanner.transit.elevatorstatus.internal;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.opentripplanner.transit.elevatorstatus.model.ElevatorStatus;
import org.opentripplanner.transit.elevatorstatus.model.ElevatorStatusChange;

/**
 * @param statuses        the status of each elevator, one per elevator, applied to the state of
 *                        the repository
 * @param outOfServiceIds the elevators out of service after the change, against its snapshot
 */
record DefaultElevatorStatusChange(
  List<ElevatorStatus> statuses,
  Set<String> outOfServiceIds,
  boolean outOfServiceChanged
) implements ElevatorStatusChange {
  /**
   * Prepare the change of {@code statuses} against the elevators out of service of a snapshot. An
   * elevator with more than one status is out of service if one of them is.
   */
  static DefaultElevatorStatusChange prepare(
    Set<String> baseOutOfServiceIds,
    Collection<ElevatorStatus> statuses
  ) {
    // Whether each elevator is in service, in the order the elevators first appear
    Map<String, Boolean> inServiceById = new LinkedHashMap<>();
    for (var status : statuses) {
      inServiceById.merge(status.elevatorId(), status.inService(), Boolean::logicalAnd);
    }
    var merged = inServiceById
      .entrySet()
      .stream()
      .map(e -> new ElevatorStatus(e.getKey(), e.getValue()))
      .toList();
    var outOfServiceIds = DefaultElevatorStatusRepository.outOfServiceIdsAfter(
      baseOutOfServiceIds,
      merged
    );
    return new DefaultElevatorStatusChange(
      merged,
      outOfServiceIds,
      !outOfServiceIds.equals(baseOutOfServiceIds)
    );
  }
}
