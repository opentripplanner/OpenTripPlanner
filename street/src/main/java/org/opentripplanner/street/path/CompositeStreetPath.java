package org.opentripplanner.street.path;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.locationtech.jts.geom.LineString;
import org.opentripplanner.core.model.basic.Cost;
import org.opentripplanner.street.api.path.ElevationChange;
import org.opentripplanner.street.api.path.StreetLeg;
import org.opentripplanner.street.api.path.StreetPath;
import org.opentripplanner.street.api.path.VertexArrival;
import org.opentripplanner.street.geometry.GeometryUtils;
import org.opentripplanner.street.model.vertex.Vertex;
import org.opentripplanner.street.service.streetdetails.StreetDetailsService;

/// A path made up of paths or arrivals which follow each other in time, see
/// [StreetPath#concat(VertexArrival...)].
///
/// The parts are not necessarily the result of the same street search. One of them may not be
/// part of the street network at all, like a ride on a flexible trip. Therefore, the search can't
/// be continued or repeated.
///
/// The cost, duration, times and modes are read from the parts, which is cheap. The parts are only
/// turned into paths, once, when the details of the path are needed, like for the legs.
public final class CompositeStreetPath implements StreetPath {

  /// The parts may hold the states of a search. A composite path is built for a request and never
  /// stored.
  private final List<VertexArrival> parts;
  private final Duration duration;
  private final Duration waitingDuration;

  /// The parts as paths, built when they are first needed.
  @Nullable
  private List<StreetPath> paths;

  public CompositeStreetPath(List<VertexArrival> parts) {
    if (parts.isEmpty()) {
      throw new IllegalArgumentException("A composite path needs at least one part");
    }
    this.parts = List.copyOf(parts);
    // Computed from the start and end time, rather than adding up the rounded durations of the
    // paths, the same way as for a single street search.
    long millis = Duration.between(startTime(), endTime()).toMillis();
    this.duration = Duration.ofSeconds((millis + 999L) / 1000L);
    this.waitingDuration = waitingDuration(this.parts);
  }

  @Override
  public Cost generalizedCost() {
    return parts.stream().map(VertexArrival::generalizedCost).reduce(Cost.ZERO, Cost::plus);
  }

  @Override
  public Duration duration() {
    return duration;
  }

  @Override
  public Duration waitingDuration() {
    return waitingDuration;
  }

  @Override
  public Instant startTime() {
    return parts.getFirst().startTime();
  }

  @Override
  public Instant endTime() {
    return parts.getLast().endTime();
  }

  @Override
  public ElevationChange elevationChange() {
    double gained = 0;
    double lost = 0;
    for (var path : paths()) {
      var change = path.elevationChange();
      gained += change.elevationGainedMeters();
      lost += change.elevationLostMeters();
    }
    return new ElevationChange(gained, lost);
  }

  @Override
  public boolean arrivesWithRentedVehicleFromStation() {
    return paths().getLast().arrivesWithRentedVehicleFromStation();
  }

  @Override
  public List<StreetLeg> computeLegs(
    double ellipsoidToGeoidDifference,
    StreetDetailsService streetDetailsService
  ) {
    return paths()
      .stream()
      .flatMap(path -> path.computeLegs(ellipsoidToGeoidDifference, streetDetailsService).stream())
      .toList();
  }

  @Override
  public double traversalDistance() {
    return parts.stream().mapToDouble(VertexArrival::traversalDistance).sum();
  }

  @Override
  public Vertex fromVertex() {
    return paths().getFirst().fromVertex();
  }

  @Override
  public Vertex toVertex() {
    return paths().getLast().toVertex();
  }

  @Override
  public VertexArrival toVertexArrival() {
    return new StreetPathVertexArrival(this);
  }

  @Override
  public boolean isEmpty() {
    return paths().stream().allMatch(StreetPath::isEmpty);
  }

  @Override
  public LineString geometry() {
    var geometries = paths()
      .stream()
      .filter(path -> !path.isEmpty())
      .map(StreetPath::geometry);
    return GeometryUtils.concatenateLineStrings(geometries::iterator);
  }

  @Override
  public boolean containsOnlyWalkMode() {
    return parts.stream().allMatch(VertexArrival::containsOnlyWalkMode);
  }

  @Override
  public boolean containsModeCar() {
    return parts.stream().anyMatch(VertexArrival::containsModeCar);
  }

  @Override
  public boolean equals(Object o) {
    return o instanceof CompositeStreetPath other && parts.equals(other.parts);
  }

  @Override
  public int hashCode() {
    return parts.hashCode();
  }

  @Override
  public String toString() {
    return "CompositeStreetPath" + parts;
  }

  /// The waiting in the gaps between the parts, plus the waiting inside each part. A part found by a
  /// single search, or a ride on a flexible trip, doesn't wait. Only a part which is combined from
  /// parts (a way through via locations) which is then combined with a ride on a flexible trip.
  private static Duration waitingDuration(List<VertexArrival> parts) {
    var waiting = parts.getFirst().waitingDuration();
    for (int i = 1; i < parts.size(); i++) {
      var gap = Duration.between(parts.get(i - 1).endTime(), parts.get(i).startTime());
      waiting = waiting.plus(gap).plus(parts.get(i).waitingDuration());
    }
    return waiting;
  }

  private List<StreetPath> paths() {
    if (paths == null) {
      paths = parts.stream().map(VertexArrival::toPath).toList();
    }
    return paths;
  }
}
