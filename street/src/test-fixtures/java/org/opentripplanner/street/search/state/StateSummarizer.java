package org.opentripplanner.street.search.state;

import java.util.List;
import org.opentripplanner.street.path.DefaultStreetPath;
import org.opentripplanner.street.path.DefaultVertexArrival;

/// Converts the path that leads to a [State] into a list of strings, one for each traversed edge,
/// so that tests can compare a whole path with a single assertion.
///
/// Each string has the form `MODE EDGE_NAME`, for example `CAR AB street`. When the bike is walked
/// the mode is prefixed with a bicycle (`🚲WALK AB street`). Edges without a traverse mode, like
/// the free edges that link a temporary vertex to the street graph, are shown without one. Edges
/// without a name are shown with their class name.
public class StateSummarizer {

  private StateSummarizer() {}

  /// Returns one string for each edge on the path to `state`, in the order of travel. This is the
  /// case for both depart-at and arrive-by searches.
  public static List<String> summarize(State state) {
    return ((DefaultStreetPath) DefaultVertexArrival.of(state).toPath())
      .listStates()
      .stream()
      .filter(s -> s.getBackEdge() != null)
      .map(StateSummarizer::toString)
      .toList();
  }

  private static String toString(State state) {
    var edge = state.getBackEdge();
    var name =
      edge.getDefaultName() != null ? edge.getDefaultName() : edge.getClass().getSimpleName();
    var mode = state.getBackMode();

    if (mode == null) {
      return name;
    }
    var bike = state.isBackWalkingBike() ? "🚲" : "";
    return bike + mode + " " + name;
  }
}
