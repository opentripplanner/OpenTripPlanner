package org.opentripplanner.ext.ojp.mapping;

import static org.opentripplanner.ext.ojp.mapping.TextMapper.internationalText;

import org.jspecify.annotations.Nullable;
import org.opentripplanner.model.plan.leg.StreetLeg;
import org.opentripplanner.model.plan.walkstep.WalkStep;
import org.opentripplanner.ojp.schema.ojp.GuidanceAdviceEnumeration;
import org.opentripplanner.ojp.schema.ojp.PathGuidanceSectionStructure;
import org.opentripplanner.ojp.schema.ojp.PathGuidanceStructure;
import org.opentripplanner.ojp.schema.ojp.TrackSectionStructure;
import org.opentripplanner.ojp.schema.ojp.TurnActionEnumeration;
import org.opentripplanner.street.api.path.step.AbsoluteDirection;
import org.opentripplanner.street.api.path.step.RelativeDirection;

/**
 * Maps the walk steps of a street leg to OJP path guidance sections.
 */
class PathGuidanceMapper {

  @Nullable
  static PathGuidanceStructure map(StreetLeg leg) {
    var steps = leg.listWalkSteps();
    if (steps.isEmpty()) {
      return null;
    }
    return new PathGuidanceStructure().withPathGuidanceSection(
      steps.stream().map(PathGuidanceMapper::section).toList()
    );
  }

  private static PathGuidanceSectionStructure section(WalkStep step) {
    return new PathGuidanceSectionStructure()
      .withTurnDescription(internationalText(step.getDirectionText()))
      .withTurnAction(turnAction(step.getRelativeDirection()))
      .withGuidanceAdvice(guidanceAdvice(step.getRelativeDirection()))
      .withAbsoluteBearing(
        step.getAbsoluteDirection().map(PathGuidanceMapper::bearing).orElse(null)
      )
      .withTrackSection(new TrackSectionStructure().withLength((int) step.getDistance()));
  }

  @Nullable
  private static TurnActionEnumeration turnAction(RelativeDirection direction) {
    return switch (direction) {
      case DEPART, CONTINUE -> TurnActionEnumeration.STRAIGHT___ON;
      case SLIGHTLY_LEFT -> TurnActionEnumeration.HALF___LEFT;
      case LEFT -> TurnActionEnumeration.LEFT;
      case HARD_LEFT -> TurnActionEnumeration.SHARP___LEFT;
      case SLIGHTLY_RIGHT -> TurnActionEnumeration.HALF___RIGHT;
      case RIGHT -> TurnActionEnumeration.RIGHT;
      case HARD_RIGHT -> TurnActionEnumeration.SHARP___RIGHT;
      case UTURN_LEFT, UTURN_RIGHT -> TurnActionEnumeration.UTURN;
      case
        CIRCLE_CLOCKWISE,
        FOLLOW_SIGNS,
        EXIT_STATION,
        ENTER_STATION,
        ELEVATOR,
        ENTER_OR_EXIT_STATION,
        CIRCLE_COUNTERCLOCKWISE -> null;
    };
  }

  @Nullable
  private static GuidanceAdviceEnumeration guidanceAdvice(RelativeDirection direction) {
    return switch (direction) {
      case DEPART -> GuidanceAdviceEnumeration.ORIGIN;
      case CONTINUE -> GuidanceAdviceEnumeration.CONTINUE;
      case
        CIRCLE_CLOCKWISE,
        CIRCLE_COUNTERCLOCKWISE -> GuidanceAdviceEnumeration.STAY___IN___ROUNDABOUT;
      case ENTER_STATION, ENTER_OR_EXIT_STATION -> GuidanceAdviceEnumeration.ENTER;
      case EXIT_STATION -> GuidanceAdviceEnumeration.LEAVE;
      case
        SLIGHTLY_LEFT,
        LEFT,
        HARD_LEFT,
        SLIGHTLY_RIGHT,
        RIGHT,
        HARD_RIGHT,
        UTURN_LEFT,
        UTURN_RIGHT -> GuidanceAdviceEnumeration.TURN;
      case ELEVATOR, FOLLOW_SIGNS -> null;
    };
  }

  private static float bearing(AbsoluteDirection direction) {
    return switch (direction) {
      case NORTH -> 0f;
      case NORTHEAST -> 45f;
      case EAST -> 90f;
      case SOUTHEAST -> 135f;
      case SOUTH -> 180f;
      case SOUTHWEST -> 225f;
      case WEST -> 270f;
      case NORTHWEST -> 315f;
    };
  }
}
