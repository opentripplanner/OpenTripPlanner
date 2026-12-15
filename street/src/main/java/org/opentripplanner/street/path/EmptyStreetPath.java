package org.opentripplanner.street.path;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.locationtech.jts.geom.LineString;
import org.opentripplanner.core.model.basic.Cost;
import org.opentripplanner.street.api.path.ElevationChange;
import org.opentripplanner.street.api.path.SerializableStreetPath;
import org.opentripplanner.street.api.path.StreetLeg;
import org.opentripplanner.street.api.path.StreetPath;
import org.opentripplanner.street.api.path.VertexArrival;
import org.opentripplanner.street.geometry.GeometryUtils;
import org.opentripplanner.street.model.vertex.Vertex;
import org.opentripplanner.street.service.streetdetails.StreetDetailsService;

/// A path which is not the result of a street search, see [StreetPath#EMPTY].
///
/// It is an enum so the instance stays a singleton when it is deserialized as part of the graph.
public enum EmptyStreetPath implements StreetPath {
  INSTANCE;

  private static final String NO_SEARCH_MESSAGE =
    "The empty path is not the result of a street search.";

  @Override
  public Cost generalizedCost() {
    return Cost.ZERO;
  }

  @Override
  public Duration duration() {
    return Duration.ZERO;
  }

  @Override
  public Instant startTime() {
    throw new UnsupportedOperationException(NO_SEARCH_MESSAGE);
  }

  @Override
  public Instant endTime() {
    throw new UnsupportedOperationException(NO_SEARCH_MESSAGE);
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
    return List.of();
  }

  @Override
  public double traversalDistance() {
    return 0;
  }

  /// The empty path does not know the length of the way it stands for, use
  /// [SerializableStreetPath#straightLine(double)] instead.
  @Override
  public SerializableStreetPath toSerializable() {
    throw new UnsupportedOperationException(NO_SEARCH_MESSAGE);
  }

  @Override
  public VertexArrival toVertexArrival() {
    return new StreetPathVertexArrival(this);
  }

  @Override
  public Vertex fromVertex() {
    throw new UnsupportedOperationException(NO_SEARCH_MESSAGE);
  }

  @Override
  public Vertex toVertex() {
    throw new UnsupportedOperationException(NO_SEARCH_MESSAGE);
  }

  @Override
  public boolean isEmpty() {
    return true;
  }

  @Override
  public LineString geometry() {
    return GeometryUtils.getGeometryFactory().createLineString();
  }

  @Override
  public boolean containsOnlyWalkMode() {
    return true;
  }

  @Override
  public boolean containsModeCar() {
    return false;
  }

  @Override
  public String toString() {
    return "EmptyStreetPath";
  }
}
