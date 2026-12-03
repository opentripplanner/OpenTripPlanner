package org.opentripplanner.model.plan.walkstep.verticaltransportation;

import org.jspecify.annotations.Nullable;
import org.opentripplanner.street.model.path.step.VerticalTransportation;

/**
 * Maps the {@link VerticalTransportation} of a street step to the {@link VerticalTransportationUse}
 * of a {@link org.opentripplanner.model.plan.walkstep.WalkStep}.
 */
public class VerticalTransportationUseMapper {

  private VerticalTransportationUseMapper() {}

  @Nullable
  public static VerticalTransportationUse map(
    @Nullable VerticalTransportation verticalTransportation
  ) {
    return switch (verticalTransportation) {
      case null -> null;
      case VerticalTransportation.Elevator e -> new ElevatorUse(
        e.from(),
        e.to(),
        e.verticalDirection()
      );
      case VerticalTransportation.Escalator e -> new EscalatorUse(
        e.from(),
        e.to(),
        e.verticalDirection()
      );
      case VerticalTransportation.Stairs s -> new StairsUse(
        s.from(),
        s.to(),
        s.verticalDirection()
      );
    };
  }
}
