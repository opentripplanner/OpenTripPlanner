package org.opentripplanner.transit.elevatorstatus.model;

import java.util.Objects;

/**
 * Whether an elevator is in service.
 *
 * @param elevatorId the id of the elevator in the street graph, see
 *                   {@code ElevatorHopEdge#id()}
 * @param inService  {@code false} if the elevator is out of service, and can not be used
 */
public record ElevatorStatus(String elevatorId, boolean inService) {
  public ElevatorStatus {
    Objects.requireNonNull(elevatorId);
  }
}
