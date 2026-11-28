package org.opentripplanner.raptor.rangeraptor.multicriteria.arrivals;

import java.util.function.Supplier;
import org.opentripplanner.raptor.rangeraptor.multicriteria.arrivals.stop.McStopArrival;
import org.opentripplanner.raptor.spi.RaptorTripSchedule;

/**
 * A condition a stop arrival must meet to be kept, whatever the other arrivals at its stop are.
 * The arrival is given by its values, so the condition can be tested before the arrival is
 * created.
 *
 * @param <T> The TripSchedule type defined by the user of the raptor API.
 */
@FunctionalInterface
public interface StopArrivalFilter<T extends RaptorTripSchedule> {
  /** A filter that rejects no arrival. */
  static <T extends RaptorTripSchedule> StopArrivalFilter<T> none() {
    return (stop, arrivalTime, c1, c2, arrival) -> false;
  }

  /**
   * {@code true} if an arrival with the given values is rejected. The values must be those of the
   * arrival the supplier creates.
   */
  boolean reject(int stop, int arrivalTime, int c1, int c2, Supplier<McStopArrival<T>> arrival);
}
