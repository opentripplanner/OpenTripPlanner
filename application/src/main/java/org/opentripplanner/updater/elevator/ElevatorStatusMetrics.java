package org.opentripplanner.updater.elevator;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Metrics;
import org.opentripplanner.framework.application.OTPFeature;

/**
 * Records Micrometer metrics for elevator status updates. Metrics are only recorded when the
 * Actuator API is enabled.
 */
public class ElevatorStatusMetrics {

  static final String TRANSFERS_PREPARED_AGAIN = "elevator.status.updates.transfers.prepared.again";

  private ElevatorStatusMetrics() {}

  /**
   * Count an update whose transfers were prepared again on the writer thread, because the
   * transfers or the elevators out of service changed since they were prepared.
   */
  public static void countTransfersPreparedAgain(String configRef) {
    if (OTPFeature.ActuatorAPI.isOn()) {
      Counter.builder(TRANSFERS_PREPARED_AGAIN)
        .description(
          "Elevator status updates whose transfers were prepared again on the writer thread"
        )
        .tag("configRef", configRef)
        .register(Metrics.globalRegistry)
        .increment();
    }
  }
}
