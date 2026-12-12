package org.opentripplanner.updater.alert.siri;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Metrics;
import org.opentripplanner.framework.application.OTPFeature;

/**
 * Records Micrometer metrics for SIRI-SX alert updates, so operators can see when a producer sends
 * data OTP can't use. Metrics are only recorded when the Actuator API is enabled.
 */
public class SiriSXMetrics {

  static final String UNMAPPED_DIRECTION_REF = "siri.sx.unmapped.direction.ref";

  private SiriSXMetrics() {}

  /**
   * Count a DirectionRef in an affected line that could not be mapped to a direction, and was
   * therefore ignored.
   */
  public static void countUnmappedDirectionRef(String feedId) {
    if (OTPFeature.ActuatorAPI.isOn()) {
      Counter.builder(UNMAPPED_DIRECTION_REF)
        .description("SIRI-SX DirectionRef values that could not be mapped to a direction")
        .tag("feedId", feedId)
        .register(Metrics.globalRegistry)
        .increment();
    }
  }
}
