package org.opentripplanner.raptor.rangeraptor.multicriteria;

import java.util.Arrays;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;
import org.opentripplanner.raptor.rangeraptor.multicriteria.arrivals.McStopArrivals;
import org.opentripplanner.raptor.rangeraptor.multicriteria.arrivals.StopArrivalFilter;
import org.opentripplanner.raptor.rangeraptor.multicriteria.arrivals.stop.McStopArrival;
import org.opentripplanner.raptor.rangeraptor.multicriteria.arrivals.stop.McStopArrivalFactory;
import org.opentripplanner.raptor.rangeraptor.multicriteria.heuristic.HeuristicsProvider;
import org.opentripplanner.raptor.rangeraptor.multicriteria.ride.AbstractPatternRide;
import org.opentripplanner.raptor.spi.RaptorTransfer;
import org.opentripplanner.raptor.spi.RaptorTripSchedule;

/**
 * The candidates for new stop arrivals found in one step of a round: either the arrivals by
 * transit or the arrivals by transfer. {@link #commit()} adds them to the stop arrivals, in the
 * order they were found.
 * <p>
 * Most candidates are rejected, so a candidate is kept as the values it is compared by (stop,
 * arrival time, round, c1 and c2) and what its arrival is created from, and the {@link
 * McStopArrival} is only created when the arrival is accepted, or when a listener or the debugger
 * needs a rejected arrival.
 * <p>
 * A candidate is dropped at once, without being kept, if its stop is known to reject it (see
 * {@link McStopArrivals#isRejected}) or if the destination pruning rejects it (see
 * {@link HeuristicsProvider#rejectDestinationArrivalEarly}). The stop of a kept candidate is told
 * to expect it (see {@link McStopArrivals#expectStopArrival}), so that later candidates that are
 * not better are dropped too.
 * <p>
 * An existing arrival, forwarded from another segment of a via search, can be added as well; it
 * keeps its place in the order.
 *
 * @param <T> The TripSchedule type defined by the user of the raptor API.
 */
final class StopArrivalCandidates<T extends RaptorTripSchedule> {

  /** The values kept for each candidate: stop, arrival time, round, c1 and c2. */
  private static final int N_VALUES = 5;

  /** Stored in place of the round of a candidate that is an existing arrival. */
  private static final int ARRIVAL_EXISTS = -1;

  /** Stored in {@link #destinationArrivalsVersion} until a candidate passes the heuristics. */
  private static final int NO_VERSION = -1;

  private static final int INITIAL_CAPACITY = 256;

  private final McStopArrivalFactory<T> stopArrivalFactory;
  private final HeuristicsProvider<T> heuristics;
  private final StopArrivalFilter<T> destinationPruning;
  private final StopArrivalFilter<T> noPruning = StopArrivalFilter.none();
  private final boolean pruneCandidates;
  private final McStopArrivals<T> arrivals;

  /**
   * The {@link HeuristicsProvider#destinationArrivalsVersion()} when the first candidate passed
   * the heuristics. As long as the version is unchanged, every candidate still passes them, and
   * {@link #commit()} does not ask the heuristics again.
   */
  private int destinationArrivalsVersion = NO_VERSION;

  /** Creates the arrival of the candidate at index {@link #current}, during {@link #commit()}. */
  private final Supplier<McStopArrival<T>> createCurrent = this::createCurrent;
  private int current;

  /**
   * What the arrival of each candidate is created from: the ride of an arrival by transit, or the
   * previous arrival of an arrival by transfer. For an existing arrival, the arrival itself.
   */
  private Object[] sources = new Object[INITIAL_CAPACITY];

  /** The transfer of each candidate, {@code null} for candidates by transit. */
  @Nullable
  private RaptorTransfer[] transfers;

  /** The {@link #N_VALUES} values of each candidate. */
  private int[] values = new int[INITIAL_CAPACITY * N_VALUES];
  private int size = 0;

  private StopArrivalCandidates(
    McStopArrivalFactory<T> stopArrivalFactory,
    HeuristicsProvider<T> heuristics,
    McStopArrivals<T> arrivals,
    boolean byTransfer
  ) {
    this.stopArrivalFactory = stopArrivalFactory;
    this.heuristics = heuristics;
    this.destinationPruning = heuristics::rejectDestinationArrivalBasedOnHeuristic;
    this.pruneCandidates = heuristics.canRejectArrivalsEarly();
    this.arrivals = arrivals;
    this.transfers = byTransfer ? new RaptorTransfer[INITIAL_CAPACITY] : null;
  }

  /**
   * Candidates for arrivals by transit, added with {@link #addTransitArrival}.
   *
   * @param heuristics prunes the candidates that cannot reach the destination.
   * @param arrivals   the stop arrivals the candidates are committed to.
   */
  static <T extends RaptorTripSchedule> StopArrivalCandidates<T> ofTransitArrivals(
    McStopArrivalFactory<T> stopArrivalFactory,
    HeuristicsProvider<T> heuristics,
    McStopArrivals<T> arrivals
  ) {
    return new StopArrivalCandidates<>(stopArrivalFactory, heuristics, arrivals, false);
  }

  /**
   * Candidates for arrivals by transfer, added with {@link #addTransferArrival}.
   *
   * @param heuristics prunes the candidates that cannot reach the destination.
   * @param arrivals   the stop arrivals the candidates are committed to.
   */
  static <T extends RaptorTripSchedule> StopArrivalCandidates<T> ofTransferArrivals(
    McStopArrivalFactory<T> stopArrivalFactory,
    HeuristicsProvider<T> heuristics,
    McStopArrivals<T> arrivals
  ) {
    return new StopArrivalCandidates<>(stopArrivalFactory, heuristics, arrivals, true);
  }

  /**
   * Return {@code true} if the arrival of the given ride at the stop is rejected by the arrival
   * the stop expects, see {@link McStopArrivals#isRejectedByExpectedStopArrival}. Then there is
   * no need to call {@link #addTransitArrival}, which would drop it.
   * <p>
   * This is the first and cheapest test of {@link #addTransitArrival}, and most candidates end
   * here. It is kept small, so the JIT compiler inlines it into the loop that finds the
   * candidates, which it does not do with {@link #addTransitArrival}.
   */
  boolean isTransitArrivalRejectedByExpected(
    AbstractPatternRide<T> ride,
    int alightStop,
    int stopArrivalTime,
    int c1
  ) {
    return arrivals.isRejectedByExpectedStopArrival(
      alightStop,
      stopArrivalTime,
      ride.prevArrival().round() + 1,
      c1,
      stopArrivalFactory.transitStopArrivalC2(ride)
    );
  }

  /**
   * The same as {@link #isTransitArrivalRejectedByExpected}, for an arrival by transfer and
   * {@link #addTransferArrival}.
   */
  boolean isTransferArrivalRejectedByExpected(
    McStopArrival<T> previous,
    RaptorTransfer transfer,
    int arrivalTime
  ) {
    return arrivals.isRejectedByExpectedStopArrival(
      transfer.stop(),
      arrivalTime,
      previous.round(),
      previous.c1() + transfer.c1(),
      previous.c2()
    );
  }

  /**
   * Add the arrival of the given ride at a stop as a candidate. The arguments are those of
   * {@link McStopArrivalFactory#createTransitStopArrival}.
   */
  void addTransitArrival(AbstractPatternRide<T> ride, int alightStop, int stopArrivalTime, int c1) {
    final int round = ride.prevArrival().round() + 1;
    final int c2 = stopArrivalFactory.transitStopArrivalC2(ride);

    if (
      arrivals.isRejected(alightStop, stopArrivalTime, round, c1, c2, true) ||
      isPruned(alightStop, stopArrivalTime, c1, c2)
    ) {
      return;
    }
    keep(ride, null, alightStop, stopArrivalTime, round, c1, c2);
  }

  /**
   * Add the arrival by the given transfer from a previous arrival as a candidate. The arguments
   * are those of {@link McStopArrivalFactory#createTransferStopArrival}.
   */
  void addTransferArrival(McStopArrival<T> previous, RaptorTransfer transfer, int arrivalTime) {
    final int stop = transfer.stop();
    final int round = previous.round();
    final int c1 = previous.c1() + transfer.c1();
    final int c2 = previous.c2();

    if (
      arrivals.isRejected(stop, arrivalTime, round, c1, c2, false) ||
      isPruned(stop, arrivalTime, c1, c2)
    ) {
      return;
    }
    keep(previous, transfer, stop, arrivalTime, round, c1, c2);
  }

  /** Add an existing arrival. Its values are not copied, the arrival has them. */
  void addArrival(McStopArrival<T> arrival) {
    int index = nextIndex();
    sources[index] = arrival;
    values[index * N_VALUES + 2] = ARRIVAL_EXISTS;
  }

  int size() {
    return size;
  }

  /**
   * Add the candidates to the stop arrivals, in the order they were added, and clear the list. A
   * candidate is accepted on the same terms as an arrival: if the heuristics do not reject it and
   * it is pareto-optimal at its stop.
   * <p>
   * The candidates passed the heuristics when they were added. The heuristics are only asked
   * again if a destination arrival has been added since then; until then their answer is the
   * same.
   */
  @SuppressWarnings("unchecked")
  void commit() {
    final boolean arrivedOnBoard = arrivedOnBoard();

    for (int index = 0; index < size; ++index) {
      final int[] v = values;
      final int i = index * N_VALUES;
      final int round = v[i + 2];

      if (round == ARRIVAL_EXISTS) {
        var arrival = (McStopArrival<T>) sources[index];
        if (!heuristics.rejectDestinationArrivalBasedOnHeuristic(arrival)) {
          arrivals.addStopArrival(arrival);
        }
        continue;
      }
      final int stop = v[i];
      final int arrivalTime = v[i + 1];
      final int c1 = v[i + 3];
      final int c2 = v[i + 4];
      current = index;

      arrivals.addStopArrival(
        stop,
        arrivalTime,
        round,
        c1,
        c2,
        arrivedOnBoard,
        createCurrent,
        candidatesPassHeuristics() ? noPruning : destinationPruning
      );
    }
    removeAll();
  }

  /**
   * Drop all candidates without adding them to the stop arrivals, and tell their stops to stop
   * expecting them.
   */
  void clear() {
    for (int index = 0; index < size; ++index) {
      if (round(index) != ARRIVAL_EXISTS) {
        arrivals.forgetExpectedStopArrival(stop(index));
      }
    }
    removeAll();
  }

  /**
   * The existing arrival at the given index, or {@code null} if the candidate is not an existing
   * arrival.
   */
  @Nullable
  @SuppressWarnings("unchecked")
  McStopArrival<T> arrival(int index) {
    return round(index) == ARRIVAL_EXISTS ? (McStopArrival<T>) sources[index] : null;
  }

  int stop(int index) {
    return values[index * N_VALUES];
  }

  int arrivalTime(int index) {
    return values[index * N_VALUES + 1];
  }

  int round(int index) {
    return values[index * N_VALUES + 2];
  }

  int c1(int index) {
    return values[index * N_VALUES + 3];
  }

  int c2(int index) {
    return values[index * N_VALUES + 4];
  }

  /** An arrival by transit arrives on-board, an arrival by transfer does not. */
  boolean arrivedOnBoard() {
    return transfers == null;
  }

  /** Create the arrival of the candidate at the given index, by transit or by transfer. */
  @SuppressWarnings("unchecked")
  McStopArrival<T> createArrival(int index) {
    if (transfers == null) {
      return stopArrivalFactory.createTransitStopArrival(
        (AbstractPatternRide<T>) sources[index],
        stop(index),
        arrivalTime(index),
        c1(index)
      );
    }
    return stopArrivalFactory.createTransferStopArrival(
      (McStopArrival<T>) sources[index],
      transfers[index],
      arrivalTime(index)
    );
  }

  /* private methods */

  /**
   * Keep a candidate that is not known to be rejected, and tell its stop to expect it.
   *
   * @param transfer the transfer of a candidate by transfer, {@code null} for one by transit.
   */
  private void keep(
    Object source,
    @Nullable RaptorTransfer transfer,
    int stop,
    int arrivalTime,
    int round,
    int c1,
    int c2
  ) {
    arrivals.expectStopArrival(stop, arrivalTime, round, c1, c2);

    final int index = nextIndex();
    final int[] v = values;
    final int i = index * N_VALUES;
    sources[index] = source;
    if (transfer != null) {
      transfers[index] = transfer;
    }
    v[i] = stop;
    v[i + 1] = arrivalTime;
    v[i + 2] = round;
    v[i + 3] = c1;
    v[i + 4] = c2;
  }

  private void removeAll() {
    Arrays.fill(sources, 0, size, null);
    if (transfers != null) {
      Arrays.fill(transfers, 0, size, null);
    }
    size = 0;
    destinationArrivalsVersion = NO_VERSION;
  }

  /**
   * Return {@code true} if the destination pruning rejects a candidate with the given values.
   * The first time a candidate passes, the version of the destination arrivals it passed is
   * noted, see {@link #candidatesPassHeuristics()}.
   */
  private boolean isPruned(int stop, int arrivalTime, int c1, int c2) {
    if (!pruneCandidates) {
      return false;
    }
    if (heuristics.rejectDestinationArrivalEarly(stop, arrivalTime, c1, c2)) {
      return true;
    }
    if (destinationArrivalsVersion == NO_VERSION) {
      destinationArrivalsVersion = heuristics.destinationArrivalsVersion();
    }
    return false;
  }

  /**
   * Return {@code true} if no destination arrival has been added since the first candidate passed
   * the heuristics: then every candidate still passes them.
   */
  private boolean candidatesPassHeuristics() {
    return (
      destinationArrivalsVersion != NO_VERSION &&
      destinationArrivalsVersion == heuristics.destinationArrivalsVersion()
    );
  }

  private McStopArrival<T> createCurrent() {
    return createArrival(current);
  }

  private int nextIndex() {
    if (size == sources.length) {
      sources = Arrays.copyOf(sources, size * 2);
      values = Arrays.copyOf(values, values.length * 2);
      if (transfers != null) {
        transfers = Arrays.copyOf(transfers, size * 2);
      }
    }
    return size++;
  }
}
