package org.opentripplanner.street.path;

import org.opentripplanner.street.search.state.State;

/// Creates [DefaultStreetPath]s for tests.
public class StreetPathForTest {

  private StreetPathForTest() {}

  /// The chronological path of the search ending in the given state, see
  /// [DefaultVertexArrival#toPath()].
  public static DefaultStreetPath path(State finalState) {
    return (DefaultStreetPath) DefaultVertexArrival.of(finalState).toPath();
  }
}
