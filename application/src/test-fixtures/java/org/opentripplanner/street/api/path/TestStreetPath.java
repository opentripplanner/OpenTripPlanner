package org.opentripplanner.street.api.path;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.locationtech.jts.geom.LineString;
import org.opentripplanner.core.model.basic.Cost;
import org.opentripplanner.street.geometry.GeometryUtils;
import org.opentripplanner.street.model.vertex.Vertex;
import org.opentripplanner.street.path.StreetPathVertexArrival;
import org.opentripplanner.street.search.TraverseMode;
import org.opentripplanner.street.service.streetdetails.StreetDetailsService;

/// A [StreetPath] for tests which consists of the given legs. Its cost and duration are derived
/// from the legs. An empty path starts and ends at [TestStreetLeg#DEFAULT_START_TIME] and has no
/// vertices.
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
  public Instant startTime() {
    return legs.isEmpty() ? TestStreetLeg.DEFAULT_START_TIME : legs.getFirst().startTime();
  }

  @Override
  public Instant endTime() {
    return legs.isEmpty() ? TestStreetLeg.DEFAULT_START_TIME : legs.getLast().endTime();
  }

  @Override
  public double traversalDistance() {
    return legs.stream().mapToDouble(StreetLeg::distanceMeters).sum();
  }

  @Override
  public boolean containsModeCar() {
    return legs.stream().anyMatch(l -> l.computeMode() == TraverseMode.CAR);
  }

  @Override
  public boolean containsOnlyWalkMode() {
    return legs.stream().allMatch(l -> l.computeMode() == TraverseMode.WALK);
  }

  @Override
  public SerializableStreetPath toSerializable() {
    throw new UnsupportedOperationException("A test path has no edges to store");
  }

  @Override
  public Vertex fromVertex() {
    return legs.getFirst().from().vertex();
  }

  @Override
  public Vertex toVertex() {
    return legs.getLast().to().vertex();
  }

  @Override
  public VertexArrival toVertexArrival() {
    return new StreetPathVertexArrival(this);
  }

  @Override
  public boolean isEmpty() {
    return legs.isEmpty();
  }

  @Override
  public LineString geometry() {
    return GeometryUtils.concatenateLineStrings(legs.stream().map(StreetLeg::geometry).toList());
  }
}
