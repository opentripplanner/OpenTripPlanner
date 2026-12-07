package org.opentripplanner.street.api.path;

import java.util.List;
import org.opentripplanner.street.path.DefaultStreetPath;
import org.opentripplanner.street.search.state.State;

/**
 * Gives tests access to the states of a {@link StreetPath}, which are deliberately not part of its
 * public API.
 */
@Deprecated
public class TestStreetPathHelper {

  private TestStreetPathHelper() {}

  /**
   * The states of the path in chronological order.
   */
  @Deprecated
  public static List<State> states(StreetPath path) {
    return ((DefaultStreetPath) path).states();
  }

  /**
   * The states in chronological order of the path ending (for arriveBy searches: starting) in the
   * given state.
   */
  @Deprecated
  public static List<State> states(State finalState) {
    return states(new DefaultStreetPath(finalState));
  }
}
