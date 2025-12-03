package org.opentripplanner.routing.algorithm.raptoradapter.transit;

import java.util.List;
import java.util.Objects;
import org.opentripplanner.framework.model.TimeAndCost;
import org.opentripplanner.raptor.spi.RaptorConstants;
import org.opentripplanner.routing.cost.CostLimit;
import org.opentripplanner.street.api.path.StreetPath;
import org.opentripplanner.street.api.path.VertexArrival;

/**
 * Default implementation of the RaptorAccessEgress interface.
 * <p>
 * Implementation note: The street path is lazy. Duration, cost and the modes used are read from
 * the {@link VertexArrival} without building the path. For egress searches
 * ({@code request.arriveBy() == true}) building the path means reversing the whole state chain,
 * which is deferred until the path is used, like when mapping a winning itinerary.
 */
public class DefaultAccessEgress implements RoutingAccessEgress {

  private final int stop;
  private final int durationInSeconds;
  private final int generalizedCost;
  private final int timePenalty;

  /** Keep this to be able to map back to itinerary */
  private final TimeAndCost penalty;

  private final List<VertexArrival> arrivals;

  public DefaultAccessEgress(int stop, VertexArrival arrival) {
    this(stop, List.of(arrival));
  }

  public DefaultAccessEgress(int stop, List<VertexArrival> arrivals) {
    this(
      stop,
      (int) arrivals
        .stream()
        .mapToLong(a -> a.duration().toSeconds())
        .sum(),
      CostLimit.toRaptorCost(
        arrivals
          .stream()
          .mapToDouble(a -> a.generalizedCost().toCentiSeconds() / 100.0)
          .sum()
      ),
      TimeAndCost.ZERO,
      arrivals
    );
  }

  /**
   * Create an access/egress with the given duration and cost instead of the ones of the street
   * search. This is meant for subclasses which compute them differently, like in tests.
   */
  protected DefaultAccessEgress(
    int stop,
    int durationInSeconds,
    int generalizedCost,
    TimeAndCost penalty,
    List<VertexArrival> arrivals
  ) {
    this.stop = stop;
    this.durationInSeconds = durationInSeconds;
    this.generalizedCost = generalizedCost;
    this.timePenalty = penalty.isZero() ? RaptorConstants.TIME_NOT_SET : penalty.timeInSeconds();
    this.penalty = penalty;
    this.arrivals = Objects.requireNonNull(arrivals);
  }

  /**
   * Create a new access/egress for the same stop and street search as {@code other}. Duration and
   * cost are derived from the street search again, so any penalty of {@code other} is dropped.
   */
  protected DefaultAccessEgress(DefaultAccessEgress other) {
    this(other.stop, other.arrivals);
  }

  protected DefaultAccessEgress(DefaultAccessEgress other, TimeAndCost penalty) {
    // In the API we have a cost associated with the time-penalty. In Raptor, there is no
    // association between the time-penalty and the cost. So, we add the time-penalty cost to
    // the generalized cost here. In logic later on, we will remove it.
    this(
      other.stop(),
      other.durationInSeconds(),
      other.c1() + penalty.cost().toCentiSeconds(),
      penalty,
      other.arrivals
    );
    if (other.penalty() != TimeAndCost.ZERO) {
      throw new IllegalStateException("Can not add penalty twice...");
    }
  }

  @Override
  public int durationInSeconds() {
    return durationInSeconds;
  }

  @Override
  public int timePenalty() {
    return timePenalty;
  }

  @Override
  public int stop() {
    return stop;
  }

  @Override
  public int c1() {
    return generalizedCost;
  }

  @Override
  public boolean hasOpeningHours() {
    return false;
  }

  /**
   * The street paths of this access/egress in chronological order. The paths are built on every
   * call, so only call this for paths which are actually used, like when mapping an itinerary.
   */
  public List<StreetPath> streetPaths() {
    return arrivals.stream().map(VertexArrival::toPath).toList();
  }

  @Override
  public boolean isRentingVehicleFromStation() {
    return arrivals.stream().allMatch(VertexArrival::isRentingVehicleFromStation);
  }

  /**
   * Return true if any part of the access/egress is traversed by car.
   */
  public boolean containsModeCar() {
    return arrivals.stream().allMatch(VertexArrival::containsModeCar);
  }

  @Override
  public boolean isWalkOnly() {
    return arrivals.stream().allMatch(VertexArrival::containsOnlyWalkMode);
  }

  @Override
  public TimeAndCost penalty() {
    return penalty;
  }

  /**
   * Return a new copy of this with the requested penalty.
   * <p>
   * OVERRIDE THIS IF KEEPING THE TYPE IS IMPORTANT!
   */
  @Override
  public RoutingAccessEgress withPenalty(TimeAndCost penalty) {
    return new DefaultAccessEgress(this, penalty);
  }

  @Override
  public int earliestDepartureTime(int requestedDepartureTime) {
    return requestedDepartureTime;
  }

  @Override
  public int latestArrivalTime(int requestedArrivalTime) {
    return requestedArrivalTime;
  }

  @Override
  public int numberOfViaLocationsVisited() {
    return Math.max(0, finalStates.size() - 1);
  }

  @Override
  public String toString() {
    return asString(true, true, summary());
  }

  @Override
  public final boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    // We check the contract of DefaultAccessEgress used for routing for equality, we do not care
    // if the entries are different implementation or have different AStar paths(finalState).
    if (!(o instanceof RoutingAccessEgress that)) {
      return false;
    }
    return (
      stop() == that.stop() &&
      durationInSeconds() == that.durationInSeconds() &&
      c1() == that.c1() &&
      penalty().equals(that.penalty())
    );
  }

  @Override
  public int hashCode() {
    return Objects.hash(stop, durationInSeconds, generalizedCost, penalty);
  }

  /**
   * Include summary information in toString. We only include information relevant for using this in
   * routing (not latestState).
   */
  private String summary() {
    return penalty.isZero() ? null : "w/penalty" + penalty;
  }
}
