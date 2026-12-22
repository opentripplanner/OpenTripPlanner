package org.opentripplanner.street.model.edge;

import java.time.Duration;
import java.util.Optional;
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

  /// Marker for an escalator without a known traversal duration.
  static final int UNKNOWN_DURATION = -1;

  private EscalatorTraversal() {}

  /// Convert an optional duration to seconds, using [#UNKNOWN_DURATION] if it is `null`.
  static int toSeconds(@Nullable Duration duration) {
    return duration == null ? UNKNOWN_DURATION : Math.toIntExact(duration.toSeconds());
  }

  /// Convert seconds back to a duration, or empty if it is [#UNKNOWN_DURATION].
  static Optional<Duration> toDuration(int durationSeconds) {
    return durationSeconds < 0
      ? Optional.empty()
      : Optional.of(Duration.ofSeconds(durationSeconds));
  }

  /// Traverse an escalator.
  ///
  /// Only walking is allowed, and not in a wheelchair. If `duration_s` is known (not
  /// [#UNKNOWN_DURATION]) it is used as the traversal time, otherwise the time is computed from
  /// `length` and the escalator speed of the request.
  static State[] traverse(Edge edge, State s0, double length, int duration_s) {
    if (s0.currentMode() == TraverseMode.WALK && !s0.getRequest().wheelchairEnabled()) {
      var s1 = s0.edit(edge);
      double time;
      if (duration_s < 0) {
        time = length / s0.getRequest().walk().escalator().speed();
      } else {
        time = duration_s;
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
