package org.opentripplanner.street.api.path;

import java.time.Duration;
import org.opentripplanner.core.model.basic.Cost;

/// Builds a [VertexArrival] for tests, with the given values instead of running a street search.
///
/// The arrival has no path: [VertexArrival#toPath()] throws. Use the arrival of a real search,
/// like `DefaultVertexArrival.of(state)`, if the test needs the path.
public class TestVertexArrivalBuilder {

  private Duration duration = Duration.ZERO;
  private Cost generalizedCost = Cost.ZERO;
  private boolean containsModeCar = false;
  private boolean containsOnlyWalkMode = true;
  private boolean rentingVehicleFromStation = false;

  private TestVertexArrivalBuilder() {}

  /// An arrival on foot.
  public static TestVertexArrivalBuilder ofWalking() {
    return new TestVertexArrivalBuilder();
  }

  /// An arrival by car.
  public static TestVertexArrivalBuilder ofDriving() {
    var builder = new TestVertexArrivalBuilder();
    builder.containsModeCar = true;
    builder.containsOnlyWalkMode = false;
    return builder;
  }

  /// An arrival with a car rented from a station.
  public static TestVertexArrivalBuilder ofCarRental() {
    var builder = ofDriving();
    builder.rentingVehicleFromStation = true;
    return builder;
  }

  public TestVertexArrivalBuilder withDurationSeconds(int seconds) {
    this.duration = Duration.ofSeconds(seconds);
    return this;
  }

  public TestVertexArrivalBuilder withGeneralizedCost(Cost generalizedCost) {
    this.generalizedCost = generalizedCost;
    return this;
  }

  public VertexArrival build() {
    var duration = this.duration;
    var generalizedCost = this.generalizedCost;
    var containsModeCar = this.containsModeCar;
    var containsOnlyWalkMode = this.containsOnlyWalkMode;
    var rentingVehicleFromStation = this.rentingVehicleFromStation;
    return new VertexArrival() {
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
      public boolean isRentingVehicleFromStation() {
        return rentingVehicleFromStation;
      }

      @Override
      public StreetPath toPath() {
        throw new UnsupportedOperationException("A test arrival has no path");
      }

      @Override
      public String toString() {
        return "TestVertexArrival{" + duration + ", " + generalizedCost + "}";
      }
    };
  }
}
