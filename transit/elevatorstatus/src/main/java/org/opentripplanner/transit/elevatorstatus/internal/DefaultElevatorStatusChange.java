package org.opentripplanner.transit.elevatorstatus.internal;

import java.util.List;
import java.util.Set;
import org.opentripplanner.transit.elevatorstatus.ElevatorStatusChange;
import org.opentripplanner.transit.elevatorstatus.model.ElevatorStatus;

/**
 * @param statuses        the status of each elevator, one per elevator, applied to the state of
 *                        the repository
 * @param outOfServiceIds the elevators out of service after the change, against its snapshot
 */
record DefaultElevatorStatusChange(
  List<ElevatorStatus> statuses,
  Set<String> outOfServiceIds,
  boolean outOfServiceChanged
) implements ElevatorStatusChange {}
