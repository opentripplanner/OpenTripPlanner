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
 * Most trips found are not within the slack. The search then returns itself as the empty event
 * (the fly-weight pattern), so no object is created. The result of a search is only valid until
 * the next search.
 *
 * @param <T> The TripSchedule type defined by the user of the raptor API.
 */
public final class TripScheduleExactMatchSearch<T extends RaptorTripSchedule> implements
  RaptorTripScheduleSearch<T>,
  RaptorBoardOrAlightEvent<T> {

  private final int slack;
  private final RaptorTripScheduleSearch<T> delegate;
  private final TransitCalculator<T> calculator;

  /** The earliest board time of the last search that returned this as the empty event. */
  private int earliestBoardTime;

  TripScheduleExactMatchSearch(
    RaptorTripScheduleSearch<T> delegate,
    TransitCalculator<T> calculator,
    int slack
  ) {
    this.delegate = delegate;
    this.slack = slack;
    this.calculator = calculator;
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
    if (result.empty() || result.transferConstraint().isNotAllowed()) {
      return result;
    }
    if (isWithinSlack(timeLimit, result.time())) {
      return result;
    }
    this.earliestBoardTime = result.earliestBoardTime();
    return this;
  }

  /* The empty RaptorBoardOrAlightEvent returned when the trip found is not within the slack */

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
