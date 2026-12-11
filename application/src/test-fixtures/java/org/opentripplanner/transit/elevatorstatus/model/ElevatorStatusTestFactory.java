package org.opentripplanner.transit.elevatorstatus.model;

/** Creates {@link ElevatorStatus}es that read well in tests. */
public class ElevatorStatusTestFactory {

  public static ElevatorStatus inService(String elevatorId) {
    return new ElevatorStatus(elevatorId, true);
  }

  public static ElevatorStatus outOfService(String elevatorId) {
    return new ElevatorStatus(elevatorId, false);
  }
}
