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

/// Builds a [StreetLeg] for tests with the given values, instead of computing it from the states
/// of a street search.
///
/// By default, the leg is a 10-minute walk between two intersections, without steps.
public class TestStreetLegBuilder {

  public static final Instant DEFAULT_START_TIME = Instant.parse("2026-11-23T10:00:00Z");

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

  private TestStreetLegBuilder() {}

  public static TestStreetLegBuilder of() {
    return new TestStreetLegBuilder();
  }

  public TestStreetLegBuilder withMode(TraverseMode mode) {
    this.mode = mode;
    return this;
  }

  public TestStreetLegBuilder withStartTime(Instant startTime) {
    this.startTime = startTime;
    return this;
  }

  public TestStreetLegBuilder withDuration(Duration duration) {
    this.duration = duration;
    return this;
  }

  /// The leg starts at `vertex`, which also gives the place its name.
  public TestStreetLegBuilder withFrom(Vertex vertex) {
    this.from = place(vertex);
    return this;
  }

  /// The leg ends at `vertex`, which also gives the place its name.
  public TestStreetLegBuilder withTo(Vertex vertex) {
    this.to = place(vertex);
    return this;
  }

  public TestStreetLegBuilder withDistanceMeters(double distanceMeters) {
    this.distanceMeters = distanceMeters;
    return this;
  }

  public TestStreetLegBuilder withGeneralizedCost(int generalizedCost) {
    this.generalizedCost = generalizedCost;
    return this;
  }

  public TestStreetLegBuilder withSteps(StreetStep... steps) {
    this.steps = List.of(steps);
    return this;
  }

  /// The leg is traversed with a vehicle rented from `network`.
  public TestStreetLegBuilder withRentedVehicle(String network) {
    this.rentedVehicle = true;
    this.vehicleRentalNetwork = network;
    return this;
  }

  public StreetLeg build() {
    var geometry = GeometryUtils.getGeometryFactory().createLineString(new Coordinate[] {
      from.vertex().getCoordinate(),
      to.vertex().getCoordinate(),
    });
    return new TestStreetLeg(
      mode,
      startTime,
      startTime.plus(duration),
      from,
      to,
      distanceMeters,
      generalizedCost,
      geometry,
      steps,
      rentedVehicle,
      vehicleRentalNetwork
    );
  }

  private static StreetLegPlace place(Vertex vertex) {
    return new StreetLegPlace(vertex, vertex.getName(), false);
  }

  private record TestStreetLeg(
    TraverseMode computeMode,
    Instant startTime,
    Instant endTime,
    StreetLegPlace from,
    StreetLegPlace to,
    double distanceMeters,
    int generalizedCost,
    LineString geometry,
    List<StreetStep> computeSteps,
    boolean rentedVehicle,
    @Nullable String vehicleRentalNetwork
  ) implements StreetLeg {
    @Nullable
    @Override
    public ElevationProfile elevationProfile() {
      return null;
    }

    @Override
    public OptionalDouble maxSlope() {
      return OptionalDouble.empty();
    }

    @Override
    public boolean isWheelchairAccessible() {
      return true;
    }
  }
}
