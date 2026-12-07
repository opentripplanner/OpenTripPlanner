package org.opentripplanner.service.elevatorstatus.internal;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import org.opentripplanner.service.elevatorstatus.ElevatorStatusChange;
import org.opentripplanner.service.elevatorstatus.ElevatorStatusChangeBuilder;
import org.opentripplanner.service.elevatorstatus.model.ElevatorStatus;

/**
 * Builds a {@link DefaultElevatorStatusChange} against the elevators out of service of a
 * snapshot.
 */
class DefaultElevatorStatusChangeBuilder implements ElevatorStatusChangeBuilder {

  private final Set<String> baseOutOfServiceIds;
  /** Whether each elevator is in service, in the order the elevators were first set. */
  private final Map<String, Boolean> inServiceById = new LinkedHashMap<>();
  private boolean prepared = false;

  DefaultElevatorStatusChangeBuilder(Set<String> baseOutOfServiceIds) {
    this.baseOutOfServiceIds = baseOutOfServiceIds;
  }

  @Override
  public ElevatorStatusChangeBuilder setStatuses(Collection<ElevatorStatus> statuses) {
    for (var status : statuses) {
      // An elevator is out of service if one of its statuses is
      inServiceById.merge(status.elevatorId(), status.inService(), Boolean::logicalAnd);
    }
    return this;
  }

  @Override
  public ElevatorStatusChange prepare() {
    if (prepared) {
      throw new IllegalStateException("The change is already prepared.");
    }
    prepared = true;
    var statuses = inServiceById
      .entrySet()
      .stream()
      .map(e -> new ElevatorStatus(e.getKey(), e.getValue()))
      .toList();
    var outOfServiceIds = DefaultElevatorStatusRepository.outOfServiceIdsAfter(
      baseOutOfServiceIds,
      statuses
    );
    return new DefaultElevatorStatusChange(
      statuses,
      outOfServiceIds,
      !outOfServiceIds.equals(baseOutOfServiceIds)
    );
  }
}
