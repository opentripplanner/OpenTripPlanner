package org.opentripplanner.raptor.rangeraptor.destination;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.opentripplanner.raptor.api.model.RaptorAccessEgress;
import org.opentripplanner.raptor.api.path.RaptorPath;
import org.opentripplanner.raptor.api.view.ArrivalView;
import org.opentripplanner.raptor.rangeraptor.debug.DebugHandlerFactory;
import org.opentripplanner.raptor.rangeraptor.internalapi.DebugHandler;
import org.opentripplanner.raptor.rangeraptor.internalapi.ParetoSetCost;
import org.opentripplanner.raptor.rangeraptor.internalapi.SlackProvider;
import org.opentripplanner.raptor.rangeraptor.internalapi.WorkerLifeCycle;
import org.opentripplanner.raptor.rangeraptor.transit.RaptorTransitCalculator;
import org.opentripplanner.raptor.spi.RaptorConstants;
import org.opentripplanner.raptor.spi.RaptorCostCalculator;
import org.opentripplanner.raptor.spi.RaptorStopNameResolver;
import org.opentripplanner.raptor.spi.RaptorTripSchedule;
import org.opentripplanner.raptor.util.paretoset.ParetoComparator;
import org.opentripplanner.raptor.util.paretoset.ParetoSet;
import org.opentripplanner.utils.lang.OtpNumberFormat;
import org.opentripplanner.utils.logging.Throttle;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The responsibility of this class is to collect result paths for destination arrivals. It does so
 * using a pareto set of {@link DestinationArrival}s. The comparator is passed in as an argument to
 * the constructor, making it possible to collect different sets in different scenarios.
 * <p>
 * The {@link DestinationArrival}s are stored in the pareto set, and the paths are built lazily when
 * {@link #listPaths()} is called. This is safe because the arrival chain of a destination arrival
 * is not changed by the search: McRaptor's per-stop pareto sets keep all accepted arrivals
 * indefinitely, and StdRaptor copies the values of the mutable stop-arrival state into the chain.
 *
 * @param <T> The TripSchedule type defined by the user of the raptor API.
 */
public class DestinationArrivalPaths<T extends RaptorTripSchedule> {

  private static final Logger LOG = LoggerFactory.getLogger(DestinationArrivalPaths.class);
  private static final Throttle THROTTLE_MISS_MATCH = Throttle.ofOneSecond();

  private final RaptorTransitCalculator<T> transitCalculator;
  private final SlackProvider slackProvider;
  private final PathMapper<T> pathMapper;
  private final DebugHandler<ArrivalView<?>> debugHandler;
  private final RaptorStopNameResolver stopNameResolver;
  private boolean reachedCurrentRound = false;
  private int iterationDepartureTime = RaptorConstants.TIME_NOT_SET;

  private final ParetoSet<DestinationArrival<T>> arrivals;

  /**
   * {@code true} if the arrival time is a criterion of the comparator of {@link #arrivals}, see
   * {@link #qualify}.
   */
  private final boolean arrivalTimeIsCriterion;

  /**
   * {@code true} if c1 is a criterion of the comparator of {@link #arrivals}, see
   * {@link #qualify}.
   */
  private final boolean c1IsCriterion;

  /**
   * The best arrival time of all arrivals accepted into {@link #arrivals}, also of those dropped
   * from it later.
   */
  private int bestArrivalTime;

  /**
   * The fewest transfers and the lowest c1 of all arrivals accepted into {@link #arrivals}, also
   * of those dropped from it later.
   */
  private int fewestTransfers = Integer.MAX_VALUE;
  private int lowestC1 = Integer.MAX_VALUE;

  /** The number of arrivals accepted into {@link #arrivals}. */
  private int numberOfArrivalsAdded = 0;

  /** Reused by {@link #qualify}; never added to {@link #arrivals}. Not thread-safe. */
  private final DestinationArrival<T> probe = DestinationArrival.createProbe();

  @Nullable
  private final RaptorCostCalculator<T> costCalculator;

  /**
   * Used to calculate the time-shifted departure time of the arrival. Null if the pareto
   * comparator does not use the departure time, then the iteration departure time is used.
   */
  @Nullable
  private final TimeShiftedDepartureTime<T> departureTimeCalculator;

  /**
   * @param arrivalTimeIsCriterion {@code true} if the arrival time is a criterion of the
   *                               {@code arrivalComparator}, see
   *                               {@link DestinationArrivalParetoSetComparators#arrivalTimeIsCriterion}.
   * @param c1IsCriterion          {@code true} if c1 is a criterion of the
   *                               {@code arrivalComparator}, see {@link ParetoSetCost#useC1()}.
   */
  public DestinationArrivalPaths(
    ParetoComparator<DestinationArrival<T>> arrivalComparator,
    boolean arrivalTimeIsCriterion,
    boolean c1IsCriterion,
    RaptorTransitCalculator<T> transitCalculator,
    @Nullable RaptorCostCalculator<T> costCalculator,
    @Nullable TimeShiftedDepartureTime<T> departureTimeCalculator,
    SlackProvider slackProvider,
    PathMapper<T> pathMapper,
    DebugHandlerFactory<T> debugHandlerFactory,
    RaptorStopNameResolver stopNameResolver,
    WorkerLifeCycle lifeCycle
  ) {
    this.arrivals = ParetoSet.of(
      arrivalComparator,
      debugHandlerFactory.paretoSetDestinationArrivalListener()
    );
    this.arrivalTimeIsCriterion = arrivalTimeIsCriterion;
    this.c1IsCriterion = c1IsCriterion;
    this.bestArrivalTime = transitCalculator.unreachedTime();
    this.departureTimeCalculator = departureTimeCalculator;
    this.transitCalculator = transitCalculator;
    this.costCalculator = costCalculator;
    this.slackProvider = slackProvider;
    this.pathMapper = pathMapper;
    this.debugHandler = debugHandlerFactory.debugDestinationArrival();
    this.stopNameResolver = stopNameResolver;
    lifeCycle.onPrepareForNextRound(_ -> clearReachedCurrentRoundFlag());
    lifeCycle.onSetupIteration(this::setRangeRaptorIterationDepartureTime);
  }

  public void add(ArrivalView<T> stopArrival, RaptorAccessEgress egressPath) {
    var destArrival = createDestinationArrivalView(stopArrival, egressPath);

    if (destArrival == null) {
      return;
    }

    var errors = new ArrayList<String>();

    rejectArrivalIfItExceedsTimeLimit(destArrival).ifPresent(errors::add);

    if (errors.isEmpty()) {
      addDestinationArrivalToPaths(destArrival);
    } else {
      debugReject(destArrival, String.join(" ", errors));
    }
  }

  private void addDestinationArrivalToPaths(DestinationArrival<T> destArrival) {
    if (arrivals.add(destArrival)) {
      ++numberOfArrivalsAdded;
      reachedCurrentRound = true;
      if (transitCalculator.isBefore(destArrival.arrivalTime(), bestArrivalTime)) {
        bestArrivalTime = destArrival.arrivalTime();
      }
      if (destArrival.numberOfTransfers() < fewestTransfers) {
        fewestTransfers = destArrival.numberOfTransfers();
      }
      if (destArrival.c1() < lowestC1) {
        lowestC1 = destArrival.c1();
      }
    }
  }

  /**
   * Check if destination was reached in the current round.
   */
  public boolean isReachedCurrentRound() {
    return reachedCurrentRound;
  }

  public void setRangeRaptorIterationDepartureTime(int iterationDepartureTime) {
    this.iterationDepartureTime = iterationDepartureTime;
  }

  public boolean isEmpty() {
    return arrivals.isEmpty();
  }

  /**
   * The number of destination arrivals added so far, also those that were dropped later. As long
   * as it is the same, within an iteration, {@link #qualify} gives the same answer for the same
   * arrival.
   */
  public int numberOfArrivalsAdded() {
    return numberOfArrivalsAdded;
  }

  /**
   * Check whether the given arrival could produce a pareto-optimal result. Called by McRaptor's
   * heuristic pruning only - never called by StdRaptor.
   * <p>
   * <b>Do NOT replace this method with one creating a new {@link DestinationArrival} per call.</b>
   * It is called for every stop arrival in every round, so it is one of the hottest code paths in
   * McRaptor. The pareto-set needs an element to compare with, and an object created here is
   * not reliably removed by the JVM's escape analysis. The result is millions of short-lived
   * objects and a measurable slowdown of the search. Instead, the same primitive signature is
   * used and the values are written into a single reusable probe. The probe is never stored by
   * the pareto set.
   * <p>
   * <b>Thread-safety:</b> This method is NOT thread-safe, because the probe is shared by all
   * callers of this instance. An instance belongs to one search and is used by one thread only.
   * {@code Optimization#PARALLEL} runs separate searches (the heuristics), each with its own
   * instance. Do not call this method from several threads, and do not fall back to allocating a
   * probe per call.
   */
  public boolean qualify(int arrivalTime, int numberOfTransfers, int cost, int c2) {
    // An arrival time better than that of every arrival accepted so far is better than each
    // arrival in the set, so none of them dominates the given arrival.
    if (arrivalTimeIsCriterion && transitCalculator.isBefore(arrivalTime, bestArrivalTime)) {
      return true;
    }
    // The same goes for the number of transfers, which every comparator compares, and for c1 if
    // it is compared: a c1 below that of an arrival is below its relaxed c1 too.
    if (numberOfTransfers < fewestTransfers || (c1IsCriterion && cost < lowestC1)) {
      return true;
    }
    // The probe uses the iteration departure time, which is never later than the actual
    // (time-shifted) departure time. The duration of the probe is therefore too long, and it is
    // not a lower bound. A journey that is optimal on duration can be pruned if a journey with
    // fewer transfers is already in the result and the optimal departure is within the same
    // iteration. This is a known limitation, see package.md, section "Destination pareto-set",
    // and I03_SameIterationOptimalDepartureDroppedTest.
    probe.setProbeValues(iterationDepartureTime, arrivalTime, numberOfTransfers, cost, c2);
    return arrivals.qualify(probe);
  }

  public Collection<RaptorPath<T>> listPaths() {
    return arrivals.stream().map(this::buildAndValidatePath).toList();
  }

  public void debugReject(ArrivalView<T> stopArrival, RaptorAccessEgress egress, String reason) {
    if (isDebugOn()) {
      var destinationArrival = createDestinationArrivalView(stopArrival, egress);
      if (destinationArrival != null) {
        debugReject(destinationArrival, reason);
      }
    }
  }

  public void debugReject(DestinationArrival<T> arrival, String reason) {
    if (isDebugOn()) {
      debugHandler.reject(arrival, null, reason);
    }
  }

  @Override
  public String toString() {
    return arrivals.toString(DestinationArrival::toString);
  }

  public final boolean isDebugOn() {
    return debugHandler != null;
  }

  /* private methods */

  private RaptorPath<T> buildAndValidatePath(DestinationArrival<T> arrival) {
    var path = pathMapper.mapToPath(arrival);
    assertGeneralizedCostIsCalculatedCorrectByMapper(arrival, path, stopNameResolver);
    return path;
  }

  private void clearReachedCurrentRoundFlag() {
    reachedCurrentRound = false;
  }

  @Nullable
  private DestinationArrival<T> createDestinationArrivalView(
    ArrivalView<T> stopArrival,
    RaptorAccessEgress egressPath
  ) {
    int departureTime = transitCalculator.calculateEgressDepartureTime(
      stopArrival.arrivalTime(),
      egressPath,
      slackProvider.transferSlack()
    );
    if (departureTime == RaptorConstants.TIME_NOT_SET) {
      return null;
    }

    int arrivalTime = transitCalculator.plusDuration(departureTime, egressPath.durationInSeconds());
    int journeyDepartureTime =
      departureTimeCalculator == null
        ? iterationDepartureTime
        : departureTimeCalculator.calculate(stopArrival, iterationDepartureTime);

    int waitTimeInSeconds = Math.abs(departureTime - stopArrival.arrivalTime());

    int additionalCost;

    // If the aggregatedCost exist(McRaptor), then the cost of waiting is added.
    if (costCalculator != null) {
      additionalCost = egressPath.c1();
      additionalCost += costCalculator.waitCost(waitTimeInSeconds);
      additionalCost += costCalculator.costEgress(egressPath.stop(), egressPath.hasRides());
    }
    // If the aggregatedCost is zero(StdRaptor), then cost calculation is skipped.
    else {
      additionalCost = RaptorConstants.ZERO;
    }

    return new DestinationArrival<>(
      egressPath,
      stopArrival,
      iterationDepartureTime,
      journeyDepartureTime,
      arrivalTime,
      additionalCost,
      stopArrival.c2()
    );
  }

  /**
   * If the total cost generated by the mapper is not equal to the total cost calculated by Raptor,
   * there is probably a mistake in the mapper! This is a rather critical error and should be fixed.
   * To avoid dropping legal paths from the result set, we log this as an error and allow the path
   * to be included in the result!!!
   * <p>
   * The path mapper might not map the cost to each leg exactly as the Raptor does but the total
   * should be the same. Raptor only have stop-arrival, while the path have legs. A transit leg
   * alight BEFORE the transit stop arrival due to alight-slack.
   */
  static <T extends RaptorTripSchedule> void assertGeneralizedCostIsCalculatedCorrectByMapper(
    DestinationArrival<T> destArrival,
    RaptorPath<T> path,
    RaptorStopNameResolver stopNameResolver
  ) {
    if (path.c1() != destArrival.c1()) {
      THROTTLE_MISS_MATCH.throttle(() ->
        LOG.warn(
          "Cost mismatch - Mapper: {}, stop-arrivals: {}, path: {}  {}",
          OtpNumberFormat.formatCostCenti(path.c1()),
          raptorCostsAsString(destArrival),
          path.toStringDetailed(stopNameResolver),
          THROTTLE_MISS_MATCH.setupInfo()
        )
      );
    }
  }

  /**
   * Return the cost of all stop arrivals including the destination in reverse order:
   * <p>
   * {@code $1200 $950 $600} (Egress, bus, and access arrival)
   */
  private static String raptorCostsAsString(DestinationArrival<?> destArrival) {
    var arrivalCosts = new ArrayList<String>();
    ArrivalView<?> it = destArrival;
    while (it != null) {
      arrivalCosts.add(OtpNumberFormat.formatCostCenti(it.c1()));
      it = it.previous();
    }
    // Remove decimals if zero
    return String.join(" ", arrivalCosts).replaceAll("\\.00", "");
  }

  private Optional<String> rejectArrivalIfItExceedsTimeLimit(ArrivalView<T> destArrival) {
    var egress = destArrival.egressPath().egress();
    int arrivalTime = transitCalculator.timeMinusPenalty(destArrival.arrivalTime(), egress);
    if (transitCalculator.exceedsTimeLimit(arrivalTime)) {
      return Optional.of(transitCalculator.exceedsTimeLimitReason());
    }
    return Optional.empty();
  }
}
