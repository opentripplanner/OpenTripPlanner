package org.opentripplanner.street.model.edge;

import java.time.Duration;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.locationtech.jts.geom.LineString;
import org.opentripplanner.core.model.i18n.I18NString;
import org.opentripplanner.street.geometry.GeometryUtils;
import org.opentripplanner.street.model.vertex.Vertex;
import org.opentripplanner.street.search.state.State;

/** Represents an escalator. An escalator edge can only be traversed by walking */
public class EscalatorEdge extends Edge {

  private final double length;

  /// Traversal time in seconds, or [EscalatorTraversal#UNKNOWN_DURATION].
  private final int duration_s;

  private EscalatorEdge(Vertex v1, Vertex v2, double length, @Nullable Duration duration) {
    super(v1, v2);
    this.length = length;
    this.duration_s = EscalatorTraversal.toSeconds(duration);
  }

  @Override
  public State[] traverse(State s0) {
    return EscalatorTraversal.traverse(this, s0, length, duration_s);
  }

  @Override
  public boolean isEscalator() {
    return true;
  }

  @Override
  public LineString getGeometry() {
    return GeometryUtils.makeLineString(fromv.getCoordinate(), tov.getCoordinate());
  }

  @Override
  public double getDistanceMeters() {
    return length;
  }

  /**
   * Parsed content of duration tag in OSM, if any. Not a calculated value.
   *
   * @return Duration, or empty
   */
  public Optional<Duration> getDuration() {
    return EscalatorTraversal.toDuration(duration_s);
  }

  @Override
  public I18NString getName() {
    return EscalatorTraversal.NAME;
  }

  public static EscalatorEdge createEscalatorEdge(
    Vertex from,
    Vertex to,
    double length,
    @Nullable Duration duration
  ) {
    return connectToGraph(new EscalatorEdge(from, to, length, duration));
  }
}
