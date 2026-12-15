package org.opentripplanner.street.api.path;

import java.time.Duration;
import java.time.Instant;
import org.opentripplanner.core.model.basic.Cost;

/// A [VertexArrival] for tests with the given values, instead of one from a street search.
///
/// The arrival has no street path: [#toPath()] returns [StreetPath#EMPTY]. Use the arrival of a real search, like
/// `DefaultVertexArrival.of(state)`, if the test needs the path.
public final class TestVertexArrival implements VertexArrival {

  private final Duration duration;
  private final Cost generalizedCost;
  private final boolean containsModeCar;
  private final boolean containsOnlyWalkMode;

  private TestVertexArrival(Builder builder) {
    this.duration = builder.duration;
    this.generalizedCost = builder.generalizedCost;
    this.containsModeCar = builder.containsModeCar;
    this.containsOnlyWalkMode = builder.containsOnlyWalkMode;
  }

  /// A builder for an arrival on foot.
  public static Builder ofWalking() {
    return new Builder();
  }

  /// A builder for an arrival by car.
  public static Builder ofDriving() {
    var builder = new Builder();
    builder.containsModeCar = true;
    builder.containsOnlyWalkMode = false;
    return builder;
  }

  /// A builder for an arrival with a rented car. It is the same as [#ofDriving()].
  public static Builder ofCarRental() {
    return ofDriving();
  }

  @Override
  public Cost generalizedCost() {
    return generalizedCost;
  }

  @Override
  public Duration duration() {
    return duration;
  }

  @Override
  public boolean containsModeCar() {
    return containsModeCar;
  }

  @Override
  public boolean containsOnlyWalkMode() {
    return containsOnlyWalkMode;
  }

  @Override
  public Instant startTime() {
    return Instant.EPOCH;
  }

  @Override
  public Instant endTime() {
    return startTime().plus(duration);
  }

  @Override
  public double traversalDistance() {
    return 0;
  }

  @Override
  public StreetPath toPath() {
    return StreetPath.EMPTY;
  }

  @Override
  public SerializableStreetPath toSerializable() {
    return StreetPath.EMPTY.toSerializable();
  }

  @Override
  public String toString() {
    return "TestVertexArrival{" + duration + ", " + generalizedCost + "}";
  }

  public static class Builder {

    private Duration duration = Duration.ZERO;
    private Cost generalizedCost = Cost.ZERO;
    private boolean containsModeCar = false;
    private boolean containsOnlyWalkMode = true;

    private Builder() {}

    public Builder withDurationSeconds(int seconds) {
      this.duration = Duration.ofSeconds(seconds);
      return this;
    }

    public Builder withGeneralizedCost(Cost generalizedCost) {
      this.generalizedCost = generalizedCost;
      return this;
    }

    public TestVertexArrival build() {
      return new TestVertexArrival(this);
    }
  }
}
