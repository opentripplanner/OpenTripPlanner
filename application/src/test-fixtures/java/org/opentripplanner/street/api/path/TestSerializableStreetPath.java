package org.opentripplanner.street.api.path;

import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.locationtech.jts.geom.LineString;
import org.opentripplanner.street.api.request.StreetSearchRequest;
import org.opentripplanner.street.geometry.GeometryUtils;
import org.opentripplanner.street.geometry.WgsCoordinate;
import org.opentripplanner.street.model.vertex.Vertex;

/// A [SerializableStreetPath] for tests with the given values, instead of one with the edges of a
/// street search. It follows the street network, so it is not empty.
public final class TestSerializableStreetPath implements SerializableStreetPath {

  public static final double DISTANCE = 300;
  public static final LineString GEOMETRY = GeometryUtils.makeLineString(
    new WgsCoordinate(0, 0),
    new WgsCoordinate(0, 0.001),
    new WgsCoordinate(0, 0.002)
  );

  @Nullable
  private final StreetPath reTraversed;

  private final Set<String> closableFacilities;

  private TestSerializableStreetPath(
    @Nullable StreetPath reTraversed,
    Set<String> closableFacilities
  ) {
    this.reTraversed = reTraversed;
    this.closableFacilities = Set.copyOf(closableFacilities);
  }

  /// A path which consists of the given legs when it is traversed again. Without legs, it is like
  /// the path between two stops which are linked to the same place in the street network.
  public static TestSerializableStreetPath ofLegs(StreetLeg... legs) {
    return new TestSerializableStreetPath(TestStreetPath.of(legs), Set.of());
  }

  /// A path no request can traverse, like one through an elevator which is out of service.
  public static TestSerializableStreetPath notTraversable() {
    return new TestSerializableStreetPath(null, Set.of());
  }

  public TestSerializableStreetPath withClosableFacilities(String... ids) {
    return new TestSerializableStreetPath(reTraversed, Set.of(ids));
  }

  @Override
  public Optional<StreetPath> reTraverse(StreetSearchRequest request) {
    return Optional.ofNullable(reTraversed);
  }

  @Override
  public Vertex fromVertex() {
    throw new UnsupportedOperationException();
  }

  @Override
  public Vertex toVertex() {
    throw new UnsupportedOperationException();
  }

  @Override
  public boolean isEmpty() {
    return false;
  }

  @Override
  public double distance() {
    return DISTANCE;
  }

  @Override
  public LineString geometry() {
    return GEOMETRY;
  }

  @Override
  public Set<String> closableFacilities() {
    return closableFacilities;
  }
}
