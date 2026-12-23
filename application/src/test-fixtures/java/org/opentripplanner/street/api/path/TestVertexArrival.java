package org.opentripplanner.street.api.path;

import java.time.Duration;
import java.time.Instant;
import org.jspecify.annotations.Nullable;
import org.opentripplanner.core.model.basic.Cost;
import org.opentripplanner.street.search.TraverseMode;

/// A [VertexArrival] for tests with the given values, instead of one from a street search.
public final class TestVertexArrival implements VertexArrival {

  private final Duration duration;
  private final Cost generalizedCost;
  private final double distance;
  private final boolean containsModeCar;
  private final boolean containsOnlyWalkMode;
  private final SerializableStreetPath serializablePath;

  private TestVertexArrival(Builder builder) {
    this.duration = builder.duration;
    this.generalizedCost = builder.generalizedCost;
    this.distance = builder.distance;
    this.containsModeCar = builder.containsModeCar;
    this.containsOnlyWalkMode = builder.containsOnlyWalkMode;
    this.serializablePath =
      builder.serializablePath == null
        ? SerializableStreetPath.straightLine(builder.distance)
        : builder.serializablePath;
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
    return distance;
  }

  /// A path with a single leg, which has the values of this arrival.
  @Override
  public StreetPath toPath() {
    return TestStreetPath.of(
      TestStreetLeg.of()
        .withMode(containsModeCar ? TraverseMode.CAR : TraverseMode.WALK)
        .withStartTime(startTime())
        .withDuration(duration)
        .withDistanceMeters(distance)
        .withGeneralizedCost(generalizedCost.toSeconds())
        .build()
    );
  }

  @Override
  public SerializableStreetPath toSerializable() {
    return serializablePath;
  }

  @Override
  public String toString() {
    return "TestVertexArrival{" + duration + ", " + generalizedCost + "}";
  }

  public static class Builder {

    private Duration duration = Duration.ZERO;
    private Cost generalizedCost = Cost.ZERO;
    private double distance = 0;
    private boolean containsModeCar = false;
    private boolean containsOnlyWalkMode = true;

    @Nullable
    private SerializableStreetPath serializablePath;

    private Builder() {}

    public Builder withDurationSeconds(int seconds) {
      this.duration = Duration.ofSeconds(seconds);
      return this;
    }

    public Builder withGeneralizedCost(Cost generalizedCost) {
      this.generalizedCost = generalizedCost;
      return this;
    }

    public Builder withDistance(double meters) {
      this.distance = meters;
      return this;
    }

    /// By default, this is a straight line of the distance of the arrival.
    public Builder withSerializablePath(SerializableStreetPath path) {
      this.serializablePath = path;
      return this;
    }

    public TestVertexArrival build() {
      return new TestVertexArrival(this);
    }
  }
}
