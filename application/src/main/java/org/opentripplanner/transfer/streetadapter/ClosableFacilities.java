package org.opentripplanner.transfer.streetadapter;

import java.util.Set;
import org.opentripplanner.street.api.path.SerializableStreetPath;

/**
 * The facilities of a street path that can be closed: the elevators with an id. An elevator
 * without an id can not be reported out of service, so it can not be avoided.
 */
public final class ClosableFacilities {

  private ClosableFacilities() {}

  /** The ids of the elevators on the path. */
  public static Set<String> ids(SerializableStreetPath path) {
    return path.closableFacilities();
  }

  /** Whether the path has a facility that can be closed. */
  public static boolean mayBeClosed(SerializableStreetPath path) {
    return !ids(path).isEmpty();
  }
}
