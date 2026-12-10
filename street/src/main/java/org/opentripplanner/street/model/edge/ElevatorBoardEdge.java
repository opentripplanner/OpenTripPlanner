package org.opentripplanner.street.model.edge;

import org.locationtech.jts.geom.LineString;
import org.opentripplanner.core.model.i18n.I18NString;
import org.opentripplanner.core.model.i18n.NonLocalizedString;
import org.opentripplanner.street.geometry.GeometryUtils;
import org.opentripplanner.street.model.vertex.ElevatorHopVertex;
import org.opentripplanner.street.model.vertex.Vertex;
import org.opentripplanner.street.search.state.State;
import org.opentripplanner.street.search.state.StateEditor;

/**
 * A relatively high cost edge for boarding an elevator.
 */
public class ElevatorBoardEdge extends Edge implements BikeWalkableEdge, ElevatorEdge {

  public static final NonLocalizedString ELEVATOR_BOARD_EDGE = new NonLocalizedString(
    "ElevatorBoardEdge"
  );
  /**
   * The polyline geometry of this edge. It's generally a polyline with two coincident points, but
   * some elevators have horizontal dimension, e.g. the ones on the Eiffel Tower.
   */
  private final LineString geometry;

  private ElevatorBoardEdge(Vertex from, ElevatorHopVertex to) {
    super(from, to);
    geometry = GeometryUtils.makeLineString(from.getX(), from.getY(), to.getX(), to.getY());
  }

  public static ElevatorBoardEdge createElevatorBoardEdge(Vertex from, ElevatorHopVertex to) {
    return connectToGraph(new ElevatorBoardEdge(from, to));
  }

  @Override
  public State[] traverse(State s0) {
    StateEditor s1 = createEditorForDrivingOrWalking(s0, this);
    if (s1 == null) {
      return State.empty();
    }

    var req = s0.getRequest();

    long time = req.elevator().boardSlack().toSeconds();
    s1.incrementWeight(req.elevator().boardCost() + req.elevator().reluctance() * time);
    s1.incrementTimeInSeconds(time);

    return s1.makeStateArray();
  }

  /**
   * Board edges are always called "ElevatorBoardEdge", so the name is a placeholder and not the name
   * of a street. It does not show up in the turn-by-turn directions, because boarding is not a step
   * of its own: the elevator step is created when alighting.
   */
  @Override
  public I18NString getName() {
    return ELEVATOR_BOARD_EDGE;
  }

  @Override
  public boolean nameIsDerived() {
    return true;
  }

  @Override
  public LineString getGeometry() {
    return geometry;
  }
}
