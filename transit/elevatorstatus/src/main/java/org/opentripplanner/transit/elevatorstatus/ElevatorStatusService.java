package org.opentripplanner.transit.elevatorstatus;

/**
 * Read access to the status of the elevators, as of one committed
 * {@link ElevatorStatusRepositorySnapshot}. A request gets the service of the snapshot it
 * started with, so the status does not change while the request runs.
 */
public interface ElevatorStatusService {
  /**
   * Whether the elevator is out of service. An elevator without a status is in service.
   *
   * @param elevatorId the id of the elevator in the street graph, see {@code ElevatorHopEdge#id()}
   */
  boolean isOutOfService(String elevatorId);
}
