package org.opentripplanner.street.model.edge;

import java.time.Duration;
import org.jspecify.annotations.Nullable;
import org.opentripplanner.core.model.i18n.I18NString;
import org.opentripplanner.core.model.i18n.LocalizedString;
import org.opentripplanner.street.search.TraverseMode;
import org.opentripplanner.street.search.state.State;

/// Traversal logic and default name shared by all edges that represent escalators, no matter
/// whether they come from OSM ([EscalatorEdge]) or from GTFS pathways ([PathwayEscalatorEdge]).
final class EscalatorTraversal {

  /// The generic, localized name of an escalator.
  static final I18NString NAME = new LocalizedString("name.escalator");

  private EscalatorTraversal() {}

  /// Traverse an escalator.
  ///
  /// Only walking is allowed, and not in a wheelchair. If `duration` is given it is used as the
  /// traversal time, otherwise the time is computed from `length` and the escalator speed of the
  /// request.
  static State[] traverse(Edge edge, State s0, double length, @Nullable Duration duration) {
    if (s0.currentMode() == TraverseMode.WALK && !s0.getRequest().wheelchairEnabled()) {
      var s1 = s0.edit(edge);
      double time;
      if (duration == null) {
        time = length / s0.getRequest().walk().escalator().speed();
      } else {
        time = duration.toSeconds();
      }
      s1.incrementWeight(s0.getRequest().walk().escalator().reluctance() * time);
      s1.incrementTimeInSeconds((long) time);
      s1.incrementTraversalDistanceMeters(length);
      return s1.makeStateArray();
    } else {
      return State.empty();
    }
  }
}
