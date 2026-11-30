package org.opentripplanner.transfer.streetadapter;

import java.util.Set;
import java.util.stream.Collectors;
import org.opentripplanner.place.api.NearbyStop;
import org.opentripplanner.street.model.edge.ElevatorHopEdge;

/**
 * The facilities of a street path that can be closed: the elevators with an id. An elevator
 * without an id can not be reported out of service, so it can not be avoided.
 */
public final class ClosableFacilities {

  private ClosableFacilities() {}

  /** The ids of the elevators on the path. */
  public static Set<String> ids(NearbyStop path) {
    if (path.edges() == null) {
      return Set.of();
    }
    return path
      .edges()
      .stream()
      .filter(ElevatorHopEdge.class::isInstance)
      .flatMap(edge -> ((ElevatorHopEdge) edge).id().stream())
      .collect(Collectors.toUnmodifiableSet());
  }

  /** Whether the path has a facility that can be closed. */
  public static boolean mayBeClosed(NearbyStop path) {
    return !ids(path).isEmpty();
  }
}
