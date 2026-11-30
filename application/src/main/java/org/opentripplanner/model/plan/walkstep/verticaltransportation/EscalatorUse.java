package org.opentripplanner.model.plan.walkstep.verticaltransportation;

import org.jspecify.annotations.Nullable;
import org.opentripplanner.street.model.path.step.VerticalDirection;
import org.opentripplanner.street.service.streetdetails.model.Level;

/**
 * Represents information about a single use of an escalator related to
 * {@link org.opentripplanner.model.plan.walkstep.WalkStep}.
 */
public final class EscalatorUse extends VerticalTransportationUse {

  public EscalatorUse(
    @Nullable Level from,
    @Nullable Level to,
    VerticalDirection verticalDirection
  ) {
    super(from, to, verticalDirection);
  }
}
