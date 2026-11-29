package org.opentripplanner.raptor.rangeraptor.support;

import static org.opentripplanner.raptor.rangeraptor.transit.RoundTracker.isFirstRound;
import static org.opentripplanner.raptor.spi.RaptorTripScheduleSearch.UNBOUNDED_TRIP_INDEX;

import com.carrotsearch.hppc.IntObjectHashMap;
import java.util.Arrays;
import org.opentripplanner.raptor.api.model.RaptorAccessEgress;
import org.opentripplanner.raptor.api.view.TransitArrival;
import org.opentripplanner.raptor.rangeraptor.internalapi.RoutingStrategy;
import org.opentripplanner.raptor.rangeraptor.internalapi.SlackProvider;
import org.opentripplanner.raptor.rangeraptor.internalapi.WorkerLifeCycle;
import org.opentripplanner.raptor.rangeraptor.transit.RaptorTransitCalculator;
import org.opentripplanner.raptor.rangeraptor.transit.TripScheduleExactMatchSearch;
import org.opentripplanner.raptor.spi.RaptorBoardOrAlightEvent;
import org.opentripplanner.raptor.spi.RaptorConstants;
import org.opentripplanner.raptor.spi.RaptorConstrainedBoardingSearch;
import org.opentripplanner.raptor.spi.RaptorTimeTable;
import org.opentripplanner.raptor.spi.RaptorTripSchedule;
import org.opentripplanner.raptor.spi.RaptorTripScheduleSearch;

/**
 * Shared boarding logic for all time-dependent {@link RoutingStrategy}s.
 * <p>
 * Handles trip search creation and earliest-board-time calculation for both regular and
 * constrained (guaranteed/stay-seated) boardings. The choice between an exact trip search and a
 * standard trip search depends on whether this is the first iteration and the first round, and
 * whether time-dependent access is in use.
 * <p>
 * An exact trip search only matches a trip that departs within the step of the iteration, so most
 * routes have no trip to board in the first round of an iteration. The exact trip search of a
 * route is kept, and the route is known to be without boarding until the iteration in which one
 * of its searches can match a trip, see {@link #isRouteWithoutBoarding(int)}.
 */
public final class TimeBasedBoardingSupport<T extends RaptorTripSchedule> {

  private final SlackProvider slackProvider;
  private final RaptorTransitCalculator<T> calculator;
  private final boolean hasTimeDependentAccess;

  private boolean inFirstIteration = true;
  private RaptorTimeTable<T> timeTable;
  private RaptorTripScheduleSearch<T> tripSearch;
  private int round;
  private int iterationDepartureTime;

  /** {@code true} in the rounds with an exact trip search, see {@link #createTripSearch}. */
  private boolean exactTripSearch = false;

  /**
   * The exact trip search of the last visit of a route, by the index of the route. The searches
   * are of the iterations in which the access arrivals to board from were the same, see
   * {@link #noteAccessArrival}.
   */
  private final IntObjectHashMap<TripScheduleExactMatchSearch<T>> exactTripSearches =
    new IntObjectHashMap<>();

  /** The route {@link #isRouteWithoutBoarding(int)} was asked about last. */
  private int routeIndex = RaptorConstants.NOT_SET;

  /**
   * The access arrivals of round zero: those of the iteration before, replaced by those of the
   * current iteration as they are noted. The departure times are relative to the departure time
   * of the iteration.
   */
  private RaptorAccessEgress[] accessPaths = new RaptorAccessEgress[16];
  private int[] accessDepartureTimes = new int[16];
  private int nAccessArrivals = 0;
  private int nAccessArrivalsOfIterationBefore = 0;
  private boolean accessArrivalsAsInIterationBefore = true;

  /**
   * @param hasTimeDependentAccess {@code true} if any access path is time-dependent, which disables
   *                               the exact-trip-search optimisation in round 1
   * @param calculator             direction-aware arithmetic for forward/reverse searches
   * @param subscriptions          worker lifecycle hooks used to track iteration and round state
   */
  public TimeBasedBoardingSupport(
    boolean hasTimeDependentAccess,
    SlackProvider slackProvider,
    RaptorTransitCalculator<T> calculator,
    WorkerLifeCycle subscriptions
  ) {
    this.hasTimeDependentAccess = hasTimeDependentAccess;
    this.slackProvider = slackProvider;
    this.calculator = calculator;

    subscriptions.onSetupIteration(this::setupIteration);
    subscriptions.onIterationComplete(() -> inFirstIteration = false);
    subscriptions.onPrepareForNextRound(this::prepareForNextRound);
  }

  /**
   * Note an access arrival that is accepted at its stop. The access arrivals of round zero are
   * what the first round boards from. If they are not those of the iteration before, the same
   * paths in the same order with the same departure time relative to the iteration, what is
   * known about the routes is forgotten, see {@link #isRouteWithoutBoarding(int)}.
   */
  public void noteAccessArrival(RaptorAccessEgress accessPath, int departureTime) {
    if (round != 0) {
      return;
    }
    final int i = nAccessArrivals++;
    final int time = departureTime - iterationDepartureTime;

    if (
      i < nAccessArrivalsOfIterationBefore &&
      accessPaths[i] == accessPath &&
      accessDepartureTimes[i] == time
    ) {
      return;
    }
    accessArrivalsAsInIterationBefore = false;

    if (i == accessPaths.length) {
      accessPaths = Arrays.copyOf(accessPaths, i * 2);
      accessDepartureTimes = Arrays.copyOf(accessDepartureTimes, i * 2);
    }
    accessPaths[i] = accessPath;
    accessDepartureTimes[i] = time;
  }

  /**
   * {@code true} if no trip of the given route can be boarded in the current round, so there is
   * no need to visit the route: nothing is on board before the first boarding. It is asked before
   * {@link #prepareForTransitWith(RaptorTimeTable)} for the route.
   * <p>
   * This is known in a round with an exact trip search, for a route that was visited in the same
   * round of an earlier iteration, and only if every access arrival that is accepted is passed
   * to {@link #noteAccessArrival} and nothing else is boarded from in that round: the arrivals to
   * board from are then the same in the two iterations, a number of iteration steps earlier, and
   * the exact trip search of that visit tells whether the same searches can match a trip now,
   * see {@link TripScheduleExactMatchSearch#matchesNoTripInIteration(int)}.
   */
  public boolean isRouteWithoutBoarding(int routeIndex) {
    if (!exactTripSearch) {
      return false;
    }
    this.routeIndex = routeIndex;
    var search = exactTripSearches.get(routeIndex);
    return search != null && search.matchesNoTripInIteration(iterationDepartureTime);
  }

  /**
   * Set the timetable for the pattern about to be boarded and create a suitable trip search. Must
   * be called once per pattern before any {@code searchForBoarding} calls.
   */
  public void prepareForTransitWith(RaptorTimeTable<T> timeTable) {
    this.timeTable = timeTable;
    this.tripSearch = createTripSearch(timeTable);
  }

  /**
   * The trip search of the pattern set with {@link #prepareForTransitWith}. A routing strategy
   * that calls it directly, with {@link #earliestBoardTime}, does what
   * {@link #searchForRegularBoarding(int, int, int, int)} does. The trip searches of the routing
   * strategies are of different classes, and the JIT compiler only inlines a call where it has
   * seen one or two classes: a strategy that calls the search itself has a call of its own.
   */
  public RaptorTripScheduleSearch<T> tripSearch() {
    return tripSearch;
  }

  /**
   * Same as {@link #searchForRegularBoarding(int, int, int, int)}, but with {@code onTripIndex}
   * unbounded.
   */
  public RaptorBoardOrAlightEvent<T> searchForRegularBoarding(
    int prevArrivalTime,
    int stopPos,
    int boardSlack
  ) {
    return searchForRegularBoarding(prevArrivalTime, stopPos, boardSlack, UNBOUNDED_TRIP_INDEX);
  }

  /**
   * Search for the earliest trip that can be boarded at {@code stopPos}, applying
   * {@code boardSlack} to the previous arrival time to derive the earliest board time.
   *
   * @param prevArrivalTime the time at which the traveller arrives at the board stop
   * @param stopPos         the stop position within the pattern's stop sequence
   * @param boardSlack      minimum seconds between arrival and boarding
   * @param onTripIndex     upper bound on the trip index (used when already on a trip); pass
   *                        {@link RaptorTripScheduleSearch#UNBOUNDED_TRIP_INDEX} for no bound
   * @return the board event, or an empty event if no trip is found
   */
  public RaptorBoardOrAlightEvent<T> searchForRegularBoarding(
    int prevArrivalTime,
    int stopPos,
    int boardSlack,
    int onTripIndex
  ) {
    int earliestBoardTime = earliestBoardTime(prevArrivalTime, boardSlack);
    return tripSearch.search(earliestBoardTime, stopPos, onTripIndex);
  }

  /**
   * Search for a constrained boarding (stay-seated or guaranteed transfer) at the current stop.
   * <p>
   * If {@code prevTransitStopArrival} is {@code null} — meaning the traveller did not arrive by
   * transit — no constrained transfer can apply, and an empty event is returned.
   * <p>
   * When a previous transit arrival exists, the alight slack of that leg is subtracted to derive
   * the actual transit arrival time, which is passed to the constrained transfer search together
   * with the earliest board time computed from {@code prevArrivalTime} and {@code boardSlack}.
   *
   * @param prevTransitStopArrival the transit arrival that is the source of a potential constrained
   *                               transfer; {@code null} if the traveller did not arrive by transit
   * @param prevArrivalTime        the wall-clock arrival time at the board stop; may differ from
   *                               {@code prevTransitStopArrival} when a walking transfer bridges
   *                               the two stops
   * @param boardSlack             minimum seconds between {@code prevArrivalTime} and boarding;
   *                               stay-seated and guaranteed transfers may override this
   * @param txSearch               the constrained transfer search for the target pattern
   * @return the constrained board event, or an empty event if no constrained transfer is found
   */
  public RaptorBoardOrAlightEvent<T> searchForConstrainedBoarding(
    TransitArrival<T> prevTransitStopArrival,
    int prevArrivalTime,
    int boardSlack,
    RaptorConstrainedBoardingSearch<T> txSearch
  ) {
    // Get the previous transit stop arrival (transfer source)
    if (prevTransitStopArrival == null) {
      return RaptorBoardOrAlightEvent.empty(earliestBoardTime(prevArrivalTime, boardSlack));
    }

    int prevTransitStopArrivalTime = prevTransitStopArrival.arrivalTime();

    int prevTransitArrivalTime = calculator.minusDuration(
      prevTransitStopArrivalTime,
      slackProvider.alightSlack(prevTransitStopArrival.trip().pattern().slackIndex())
    );

    int earliestBoardTime = earliestBoardTime(prevArrivalTime, boardSlack);

    return txSearch.find(
      timeTable,
      slackProvider.transferSlack(),
      prevTransitStopArrival.trip(),
      prevTransitStopArrival.stop(),
      prevTransitArrivalTime,
      earliestBoardTime
    );
  }

  /**
   * Compute the earliest time at which a trip may be boarded.
   * <p>
   * In a forward search this adds board slack; in a reverse search it subtracts alight slack.
   * The direction-specific arithmetic is delegated to the {@link RaptorTransitCalculator}.
   */
  public int earliestBoardTime(int prevArrivalTime, int boardSlack) {
    return calculator.plusDuration(prevArrivalTime, boardSlack);
  }

  /**
   * Create a trip search appropriate for the current iteration and round.
   * <p>
   * For every iteration after the first, and only in round 1, an <em>exact</em> trip search is
   * used when there is no time-dependent access. This restricts the first departure to fall within
   * the iteration's time-window — preventing the access path from being time-shifted past the
   * previous iteration's departure time. The restriction also enables departure-time to be used as
   * a pareto criterion in timetable view.
   * <p>
   * The optimisation is skipped for the first iteration because a traveller could board a bus,
   * ride one stop, walk back to the origin, and then wait to board a later trip — results that
   * would correctly be dominated by later iterations, but only after those iterations run.
   */
  private RaptorTripScheduleSearch<T> createTripSearch(RaptorTimeTable<T> timeTable) {
    if (exactTripSearch) {
      var search = calculator.createExactTripSearch(timeTable, iterationDepartureTime);

      if (routeIndex != RaptorConstants.NOT_SET) {
        exactTripSearches.put(routeIndex, search);
        routeIndex = RaptorConstants.NOT_SET;
      }
      return search;
    }
    return calculator.createTripSearch(timeTable);
  }

  private void setupIteration(int iterationDepartureTime) {
    this.iterationDepartureTime = iterationDepartureTime;
    this.nAccessArrivalsOfIterationBefore = nAccessArrivals;
    this.nAccessArrivals = 0;
    this.accessArrivalsAsInIterationBefore = true;
  }

  private void prepareForNextRound(int round) {
    this.round = round;
    this.exactTripSearch = !inFirstIteration && isFirstRound(round) && !hasTimeDependentAccess;
    this.routeIndex = RaptorConstants.NOT_SET;

    if (
      isFirstRound(round) &&
      !(accessArrivalsAsInIterationBefore && nAccessArrivals == nAccessArrivalsOfIterationBefore)
    ) {
      exactTripSearches.clear();
    }
  }
}
