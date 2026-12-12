package org.opentripplanner.street.model.edge;

import java.time.Duration;
import java.util.Objects;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.locationtech.jts.geom.LineString;
import org.opentripplanner.core.model.i18n.I18NString;
import org.opentripplanner.street.geometry.GeometryUtils;
import org.opentripplanner.street.model.vertex.Vertex;
import org.opentripplanner.street.search.state.State;

/// An escalator defined by a GTFS pathway (`pathway_mode=4`).
///
/// It is traversed exactly like an [EscalatorEdge] from OSM, but additionally keeps the
/// pathway-specific information from GTFS: the signposted name.
public class PathwayEscalatorEdge extends Edge {

  private final double length;

  /// Traversal time in seconds, or [EscalatorTraversal#UNKNOWN_DURATION].
  private final int duration_s;

  @Nullable
  private final I18NString signpostedAs;

  private PathwayEscalatorEdge(
    Vertex from,
    Vertex to,
    double length,
    @Nullable Duration duration,
    @Nullable I18NString signpostedAs
  ) {
    super(from, to);
    this.length = length;
    this.duration_s = EscalatorTraversal.toSeconds(duration);
    this.signpostedAs = signpostedAs;
  }

  /// Create the edge and connect it to the graph.
  ///
  /// @param duration the GTFS `traversal_time`; if `null` the time is computed from the length
  ///                 and the escalator speed of the request.
  public static PathwayEscalatorEdge create(
    Vertex from,
    Vertex to,
    double length,
    @Nullable Duration duration,
    @Nullable I18NString signpostedAs
  ) {
    return connectToGraph(new PathwayEscalatorEdge(from, to, length, duration, signpostedAs));
  }

  @Override
  public State[] traverse(State s0) {
    return EscalatorTraversal.traverse(this, s0, length, duration_s);
  }

  @Override
  public LineString getGeometry() {
    return GeometryUtils.makeLineString(fromv.getCoordinate(), tov.getCoordinate());
  }

  @Override
  public double getDistanceMeters() {
    return length;
  }

  /// The GTFS `traversal_time`, if any. Not a calculated value.
  public Optional<Duration> getDuration() {
    return EscalatorTraversal.toDuration(duration_s);
  }

  /// The text on signage that directs passengers onto this escalator, if any.
  public Optional<I18NString> signpostedAs() {
    return Optional.ofNullable(signpostedAs);
  }

  @Override
  public boolean isEscalator() {
    return true;
  }

  @Override
  public boolean isPathway() {
    return true;
  }

  /// The signposted name, or the generic escalator name if there is no signage.
  @Override
  public I18NString getName() {
    return Objects.requireNonNullElse(signpostedAs, EscalatorTraversal.NAME);
  }
}
