package org.opentripplanner.place.api;

import java.time.Duration;
import java.util.Locale;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.street.api.path.SerializableStreetPath;
import org.opentripplanner.street.api.path.VertexArrival;
import org.opentripplanner.street.model.vertex.Vertex;

/**
 * A specific stop at a distance, found by a search from an origin. If the stop was found by a
 * street search, it also includes the arrival of that search at the stop.
 * <p>
 * The cost and duration of the arrival are cheap to read, so there can be many nearby stops. The
 * street path is only built by {@link VertexArrival#toPath()}, for the stops which are used,
 * like when mapping an itinerary.
 */
public class NearbyStop implements Comparable<NearbyStop> {

  private final FeedScopedId stopId;
  private final double distance;

  /**
   * The vertex where the street search reached the stop, or null if the stop was not found by a
   * street search.
   */
  @Nullable
  private final Vertex vertex;

  /**
   * The arrival of the street search at the stop, from the search origin, or
   * {@link VertexArrival#EMPTY} if the stop was not found by a street search.
   */
  private final VertexArrival arrival;

  /**
   * @param vertex The vertex where the street search reached the stop
   * @param arrival The arrival of the street search at the stop, from the search origin
   */
  public NearbyStop(
    FeedScopedId stopId,
    double distance,
    @Nullable Vertex vertex,
    VertexArrival arrival
  ) {
    this.stopId = Objects.requireNonNull(stopId);
    this.distance = distance;
    this.vertex = vertex;
    this.arrival = Objects.requireNonNull(arrival);
  }

  /**
   * Create a NearbyStop which was not found by a street search, like with a straight-line search.
   */
  public NearbyStop(FeedScopedId stopId, double distance) {
    this(stopId, distance, null, VertexArrival.EMPTY);
  }

  /**
   * Create a NearbyStop with a pre-computed street path, like a transfer between stops.
   */
  public NearbyStop(FeedScopedId stopId, double distance, VertexArrival arrival) {
    this(stopId, distance, null, arrival);
  }

  /**
   * Return {@code true} if this instance has a lower weight/cost than the given {@code other}.
   * If the costs are equal, the distance is compared instead. If that is equal (or worse) too, this
   * method returns {@code false}.
   */
  public boolean isBetter(NearbyStop other) {
    return compareTo(other) < 0;
  }

  /**
   * Duration it took to reach the stop.
   */
  public Duration duration() {
    return arrival.duration();
  }

  @Override
  public int hashCode() {
    return Objects.hash(stopId, distance, arrival);
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (o == null || getClass() != o.getClass()) {
      return false;
    }
    final NearbyStop that = (NearbyStop) o;
    return (
      Double.compare(that.distance, distance) == 0 &&
      stopId.equals(that.stopId) &&
      Objects.equals(arrival, that.arrival)
    );
  }

  public String toString() {
    return String.format(Locale.ROOT, "stop %s at %.1f meters", stopId, distance);
  }

  public FeedScopedId stopId() {
    return stopId;
  }

  public double distance() {
    return distance;
  }

  @Nullable
  @Deprecated
  public Vertex vertex() {
    return vertex;
  }

  /**
   * The arrival of the street search at the stop, from the search origin, or
   * {@link VertexArrival#EMPTY} if the stop was not found by a street search. Reading its cost and
   * duration is cheap.
   */
  public VertexArrival arrival() {
    return arrival;
  }

  /**
   * The path to the stop without the states of the search, to be stored, like in a transfer. It
   * is a straight line of the distance of the stop if the stop was not found by a street search.
   */
  public SerializableStreetPath toSerializablePath() {
    return arrival.toSerializable();
  }

  /**
   * Order by the generalized cost of the arrival, then by distance. Stops which were not found by a
   * street search all have the same cost, so they are ordered by distance only.
   */
  @Override
  public int compareTo(NearbyStop other) {
    int result = arrival.generalizedCost().compareTo(other.arrival.generalizedCost());
    return result != 0 ? result : Double.compare(distance, other.distance);
  }
}
