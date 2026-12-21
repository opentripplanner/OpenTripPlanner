package org.opentripplanner.street.api.path;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.opentripplanner.core.model.basic.Cost;
import org.opentripplanner.street.model.edge.Edge;
import org.opentripplanner.street.search.state.State;
import org.opentripplanner.street.service.streetdetails.StreetDetailsService;

/// A [StreetPath] for tests which consists of the given legs. Its cost and duration are derived
/// from the legs.
public class TestStreetPath implements StreetPath {

  private final List<StreetLeg> legs;

  private TestStreetPath(List<StreetLeg> legs) {
    this.legs = List.copyOf(legs);
  }

  public static TestStreetPath of(StreetLeg... legs) {
    return new TestStreetPath(List.of(legs));
  }

  @Override
  public Cost generalizedCost() {
    return Cost.costOfSeconds(legs.stream().mapToInt(StreetLeg::generalizedCost).sum());
  }

  @Override
  public Duration duration() {
    return legs.isEmpty()
      ? Duration.ZERO
      : Duration.between(legs.getFirst().startTime(), legs.getLast().endTime());
  }

  @Override
  public Instant startTime() {
    return legs.isEmpty() ? null : legs.getFirst().startTime();
  }

  @Override
  public Instant endTime() {
    return legs.isEmpty() ? null : legs.getLast().endTime();
  }

  @Override
  public ElevationChange elevationChange() {
    return new ElevationChange(0, 0);
  }

  @Override
  public boolean arrivesWithRentedVehicleFromStation() {
    return false;
  }

  @Override
  public List<StreetLeg> computeLegs(
    double ellipsoidToGeoidDifference,
    StreetDetailsService streetDetailsService
  ) {
    return legs;
  }

  @Override
  public State lastState() {
    return null;
  }

  @Override
  public List<Edge> edges() {
    return List.of();
  }

  @Override
  public Double distanceMeters() {
    return legs.stream().mapToDouble(StreetLeg::distanceMeters).sum();
  }
}
