package org.opentripplanner.street.api.path;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.OptionalDouble;
import org.jspecify.annotations.Nullable;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.LineString;
import org.opentripplanner.street.api.path.step.StreetStep;
import org.opentripplanner.street.geometry.GeometryUtils;
import org.opentripplanner.street.model.StreetModelForTest;
import org.opentripplanner.street.model.elevation.ElevationProfile;
import org.opentripplanner.street.model.vertex.Vertex;
import org.opentripplanner.street.search.TraverseMode;

/// A [StreetLeg] for tests with the given values.
public final class TestStreetLeg implements StreetLeg {

  public static final Instant DEFAULT_START_TIME = Instant.parse("2026-11-23T10:00:00Z");

  private final TraverseMode mode;
  private final Instant startTime;
  private final Instant endTime;
  private final StreetLegPlace from;
  private final StreetLegPlace to;
  private final double distanceMeters;
  private final int generalizedCost;
  private final LineString geometry;
  private final List<StreetStep> steps;
  private final boolean rentedVehicle;

  @Nullable
  private final String vehicleRentalNetwork;

  private TestStreetLeg(Builder builder) {
    this.mode = builder.mode;
    this.startTime = builder.startTime;
    this.endTime = builder.startTime.plus(builder.duration);
    this.from = builder.from;
    this.to = builder.to;
    this.distanceMeters = builder.distanceMeters;
    this.generalizedCost = builder.generalizedCost;
    this.geometry = GeometryUtils.getGeometryFactory().createLineString(new Coordinate[] {
      from.vertex().getCoordinate(),
      to.vertex().getCoordinate(),
    });
    this.steps = builder.steps;
    this.rentedVehicle = builder.rentedVehicle;
    this.vehicleRentalNetwork = builder.vehicleRentalNetwork;
  }

  /// A builder for a leg which by default is a 10-minute walk between two intersections, without
  /// steps.
  public static Builder of() {
    return new Builder();
  }

  @Override
  public Instant startTime() {
    return startTime;
  }

  @Override
  public Instant endTime() {
    return endTime;
  }

  @Override
  public TraverseMode computeMode() {
    return mode;
  }

  @Override
  public StreetLegPlace from() {
    return from;
  }

  @Override
  public StreetLegPlace to() {
    return to;
  }

  @Override
  public double distanceMeters() {
    return distanceMeters;
  }

  @Override
  public int generalizedCost() {
    return generalizedCost;
  }

  @Override
  public LineString geometry() {
    return geometry;
  }

  @Nullable
  @Override
  public ElevationProfile elevationProfile() {
    return null;
  }

  @Override
  public List<StreetStep> computeSteps() {
    return steps;
  }

  @Override
  public boolean rentedVehicle() {
    return rentedVehicle;
  }

  @Nullable
  @Override
  public String vehicleRentalNetwork() {
    return vehicleRentalNetwork;
  }

  @Override
  public OptionalDouble maxSlope() {
    return OptionalDouble.empty();
  }

  @Override
  public boolean isWheelchairAccessible() {
    return true;
  }

  public static class Builder {

    private TraverseMode mode = TraverseMode.WALK;
    private Instant startTime = DEFAULT_START_TIME;
    private Duration duration = Duration.ofMinutes(10);
    private StreetLegPlace from = place(StreetModelForTest.intersectionVertex("from", 1, 1));
    private StreetLegPlace to = place(StreetModelForTest.intersectionVertex("to", 2, 2));
    private double distanceMeters = 800;
    private int generalizedCost = 1200;
    private List<StreetStep> steps = List.of();
    private boolean rentedVehicle = false;

    @Nullable
    private String vehicleRentalNetwork;

    private Builder() {}

    public Builder withMode(TraverseMode mode) {
      this.mode = mode;
      return this;
    }

    public Builder withStartTime(Instant startTime) {
      this.startTime = startTime;
      return this;
    }

    public Builder withDuration(Duration duration) {
      this.duration = duration;
      return this;
    }

    /// The leg starts at `vertex`, which also gives the place its name.
    public Builder withFrom(Vertex vertex) {
      this.from = place(vertex);
      return this;
    }

    /// The leg ends at `vertex`, which also gives the place its name.
    public Builder withTo(Vertex vertex) {
      this.to = place(vertex);
      return this;
    }

    public Builder withDistanceMeters(double distanceMeters) {
      this.distanceMeters = distanceMeters;
      return this;
    }

    public Builder withGeneralizedCost(int generalizedCost) {
      this.generalizedCost = generalizedCost;
      return this;
    }

    public Builder withSteps(StreetStep... steps) {
      this.steps = List.of(steps);
      return this;
    }

    /// The leg is traversed with a vehicle rented from `network`.
    public Builder withRentedVehicle(String network) {
      this.rentedVehicle = true;
      this.vehicleRentalNetwork = network;
      return this;
    }

    public TestStreetLeg build() {
      return new TestStreetLeg(this);
    }

    private static StreetLegPlace place(Vertex vertex) {
      return new StreetLegPlace(vertex, vertex.getName(), false);
    }
  }
}
