package org.opentripplanner.routing.algorithm.raptoradapter.transit;

import java.util.Objects;
import org.opentripplanner.framework.model.TimeAndCost;
import org.opentripplanner.raptor.spi.RaptorConstants;
import org.opentripplanner.routing.cost.CostLimit;
import org.opentripplanner.street.api.path.StreetPath;
import org.opentripplanner.street.api.path.VertexArrival;
import org.opentripplanner.street.path.DefaultVertexArrival;
import org.opentripplanner.street.search.state.State;

/**
 * Default implementation of the RaptorAccessEgress interface.
 * <p>
 * Implementation note: The street path is lazy. The duration and the modes used are read from the
 * {@link VertexArrival} without building the path. For egress searches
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

  private final VertexArrival arrival;

  /**
   * This is public to allow unit-tests full control over the field values.
   */
  public DefaultAccessEgress(
    int stop,
    int durationInSeconds,
    int generalizedCost,
    TimeAndCost penalty,
    State finalState
  ) {
    this(stop, durationInSeconds, generalizedCost, penalty, DefaultVertexArrival.of(finalState));
  }

  public DefaultAccessEgress(int stop, State finalState) {
    this(
      stop,
      (int) finalState.getElapsedTimeSeconds(),
      // The raw weight is used, since a cost which exceeds the limit may not fit into a Cost
      CostLimit.toRaptorCost(finalState.getWeight()),
      TimeAndCost.ZERO,
      finalState
    );
  }

  private DefaultAccessEgress(
    int stop,
    int durationInSeconds,
    int generalizedCost,
    TimeAndCost penalty,
    VertexArrival arrival
  ) {
    this.stop = stop;
    this.durationInSeconds = durationInSeconds;
    this.generalizedCost = generalizedCost;
    this.timePenalty = penalty.isZero() ? RaptorConstants.TIME_NOT_SET : penalty.timeInSeconds();
    this.penalty = penalty;
    this.arrival = Objects.requireNonNull(arrival);
  }

  /**
   * Create a new access/egress for the same stop and street search as {@code other}, without the
   * penalty of {@code other}.
   */
  protected DefaultAccessEgress(DefaultAccessEgress other) {
    this(
      other.stop,
      (int) other.arrival.duration().toSeconds(),
      other.generalizedCost - other.penalty.cost().toCentiSeconds(),
      TimeAndCost.ZERO,
      other.arrival
    );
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
      other.arrival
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
   * The street path of this access/egress in chronological order. The path is built on every
   * call, so only call this for paths which are actually used, like when mapping an itinerary.
   */
  public StreetPath streetPath() {
    return arrival.toPath();
  }

  @Override
  public boolean isRentingVehicleFromStation() {
    return arrival.isRentingVehicleFromStation();
  }

  /**
   * Return true if any part of the access/egress is traversed by car.
   */
  public boolean containsModeCar() {
    return arrival.containsModeCar();
  }

  @Override
  public boolean isWalkOnly() {
    return arrival.containsOnlyWalkMode();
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
  public String toString() {
    return asString(true, true, summary());
  }

  @Override
  public final boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    // We check the contract of DefaultAccessEgress used for routing for equality, we do not care
    // if the entries are different implementation or have different AStar paths(lastState).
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
