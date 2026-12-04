package org.opentripplanner.street.model.path.step;

import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.opentripplanner.street.service.streetdetails.model.Level;

/**
 * The vertical transportation equipment (elevator, escalator or stairs) used in a
 * {@link StreetStep}, together with the levels it connects in the direction of travel.
 * <p>
 * The levels are {@code null} when no valid level information was found. This is the case, for
 * example, when the level of an elevator is not set in OSM and OTP uses the default level, or when
 * the level information of an inclined edge is not in the correct format.
 */
public sealed interface VerticalTransportation {
  /** The level where the equipment is entered. */
  @Nullable
  Level from();

  /** The level where the equipment is exited. */
  @Nullable
  Level to();

  VerticalDirection verticalDirection();

  record Elevator(
    @Nullable Level from,
    @Nullable Level to,
    VerticalDirection verticalDirection
  ) implements VerticalTransportation {
    public Elevator {
      Objects.requireNonNull(verticalDirection);
    }
  }

  record Escalator(
    @Nullable Level from,
    @Nullable Level to,
    VerticalDirection verticalDirection
  ) implements VerticalTransportation {
    public Escalator {
      Objects.requireNonNull(verticalDirection);
    }
  }

  record Stairs(
    @Nullable Level from,
    @Nullable Level to,
    VerticalDirection verticalDirection
  ) implements VerticalTransportation {
    public Stairs {
      Objects.requireNonNull(verticalDirection);
    }
  }
}
