package org.opentripplanner.raptor.rangeraptor.transit;

import org.opentripplanner.raptor.spi.RaptorBoardOrAlightEvent;
import org.opentripplanner.raptor.spi.RaptorConstants;
import org.opentripplanner.raptor.spi.RaptorTransferConstraint;
import org.opentripplanner.raptor.spi.RaptorTripSchedule;
import org.opentripplanner.raptor.spi.RaptorTripScheduleSearch;
import org.opentripplanner.utils.tostring.ToStringBuilder;

/**
 * This trip search will only match trips that is within the given slack of the timeLimit.
 * <p>
 * Let say we want to board a trip and the 'earliest boarding time' is 12:10:00, and the slack is
 * 60 seconds. Then all trip leaving from 12:10:00 to 12:11:00 is accepted. This is used to prevent
 * boarding trips that depart long after the Range Raptor search window. The Range Raptor algorithm
 * implemented here uses this wrapper for round 1, for all other rounds the normal {@code
 * TripScheduleBoardSearch} or {@code TripScheduleAlightSearch} is used.
 * <p>
 * This class do not perform the trip search, but delegates this.
 * <p>
 * Most trips found are not within the slack. The search is then its own result, an empty event
 * (the fly-weight pattern), so no object is created for it. The result of a search is valid
 * until the next search.
 * <p>
 * The search is for one iteration of a Range Raptor search. It knows the later iterations in
 * which its searches match no trip, see {@link #matchesNoTripInIteration(int)}.
 *
 * @param <T> The TripSchedule type defined by the user of the raptor API.
 */
public final class TripScheduleExactMatchSearch<T extends RaptorTripSchedule> implements
  RaptorTripScheduleSearch<T>,
  RaptorBoardOrAlightEvent<T> {

  private final int slack;
  private final RaptorTripScheduleSearch<T> delegate;
  private final TransitCalculator<T> calculator;
  private final int iterationDepartureTime;

  /** The earliest board time of the last search that found a trip that is not within the slack. */
  private int earliestBoardTime;

  /**
   * The smallest {@link RaptorBoardOrAlightEvent#earliestBoardTimeMargin()} of what the searches
   * found, within the slack or not.
   */
  private int minEarliestBoardTimeMargin = Integer.MAX_VALUE;

  /**
   * @param slack                  a trip matches if it is less than this after the time limit of
   *                               a search; negative in a reverse search
   * @param iterationDepartureTime the departure time of the Range Raptor iteration that the time
   *                               limits of the searches are of
   */
  TripScheduleExactMatchSearch(
    RaptorTripScheduleSearch<T> delegate,
    TransitCalculator<T> calculator,
    int slack,
    int iterationDepartureTime
  ) {
    this.delegate = delegate;
    this.slack = slack;
    this.calculator = calculator;
    this.iterationDepartureTime = iterationDepartureTime;
  }

  @Override
  public RaptorBoardOrAlightEvent<T> search(
    int timeLimit,
    int stopPositionInPattern,
    int tripIndexLimit
  ) {
    RaptorBoardOrAlightEvent<T> result = delegate.search(
      timeLimit,
      stopPositionInPattern,
      tripIndexLimit
    );
    minEarliestBoardTimeMargin = Math.min(
      minEarliestBoardTimeMargin,
      result.earliestBoardTimeMargin()
    );

    if (result.empty() || result.transferConstraint().isNotAllowed()) {
      return result;
    }
    if (isWithinSlack(timeLimit, result.time())) {
      return result;
    }
    this.earliestBoardTime = result.earliestBoardTime();
    return this;
  }

  /**
   * {@code true} if no search matches a trip when the searches that were done are done again in
   * the iteration with the given departure time: each for the same stop position and trip index
   * limit, with a time limit that is as much earlier (later in a reverse search) as the departure
   * time of that iteration is. Then there is no need to do them.
   * <p>
   * A search finds the trip it found before, or none as before, as long as the time limit is
   * moved by less than the {@link RaptorBoardOrAlightEvent#earliestBoardTimeMargin()} of what it
   * found. That trip is at or after the time limit it was found with, so it is not within the
   * slack of a time limit that is moved by the slack or more.
   */
  public boolean matchesNoTripInIteration(int iterationDepartureTime) {
    int timeLimitsMovedBy = calculator.duration(
      iterationDepartureTime,
      this.iterationDepartureTime
    );
    return Math.abs(slack) <= timeLimitsMovedBy && timeLimitsMovedBy < minEarliestBoardTimeMargin;
  }

  /* An empty RaptorBoardOrAlightEvent: the trip found is not within the slack */

  @Override
  public int tripScheduleIndex() {
    return RaptorConstants.NOT_FOUND;
  }

  @Override
  public T trip() {
    return null;
  }

  @Override
  public int stopPositionInPattern() {
    throw new UnsupportedOperationException();
  }

  @Override
  public int time() {
    throw new UnsupportedOperationException();
  }

  @Override
  public int earliestBoardTime() {
    return earliestBoardTime;
  }

  @Override
  public RaptorTransferConstraint transferConstraint() {
    return RaptorTransferConstraint.REGULAR_TRANSFER;
  }

  @Override
  public boolean empty() {
    return true;
  }

  @Override
  public String toString() {
    return ToStringBuilder.of(TripScheduleExactMatchSearch.class)
      .addNum("slack", slack)
      .addObj("delegate", delegate)
      .toString();
  }

  private boolean isWithinSlack(int timeLimit, int time) {
    return calculator.isBefore(time, timeLimit + slack);
  }
}
