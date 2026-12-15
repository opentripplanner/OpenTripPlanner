package org.opentripplanner.street.path;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import org.opentripplanner.core.model.basic.Cost;
import org.opentripplanner.street.api.path.SerializableStreetPath;
import org.opentripplanner.street.api.path.StreetPath;
import org.opentripplanner.street.api.path.VertexArrival;

/// A [VertexArrival] at the end of a [StreetPath] which is already built, see
/// [StreetPath#toVertexArrival()]. Everything is read from the path, and [#toPath()] returns it.
public final class StreetPathVertexArrival implements VertexArrival {

  private final StreetPath path;

  public StreetPathVertexArrival(StreetPath path) {
    this.path = Objects.requireNonNull(path);
  }

  @Override
  public Cost generalizedCost() {
    return path.generalizedCost();
  }

  @Override
  public Duration duration() {
    return path.duration();
  }

  @Override
  public Instant startTime() {
    return path.startTime();
  }

  @Override
  public Instant endTime() {
    return path.endTime();
  }

  @Override
  public double traversalDistance() {
    return path.traversalDistance();
  }

  @Override
  public boolean containsModeCar() {
    return path.containsModeCar();
  }

  @Override
  public boolean containsOnlyWalkMode() {
    return path.containsOnlyWalkMode();
  }

  @Override
  public StreetPath toPath() {
    return path;
  }

  @Override
  public SerializableStreetPath toSerializable() {
    return path.toSerializable();
  }

  /// Two arrivals are equal if they are at the end of the same path.
  @Override
  public boolean equals(Object o) {
    return o instanceof StreetPathVertexArrival other && path.equals(other.path);
  }

  @Override
  public int hashCode() {
    return path.hashCode();
  }

  @Override
  public String toString() {
    return "StreetPathVertexArrival{" + path + "}";
  }
}
