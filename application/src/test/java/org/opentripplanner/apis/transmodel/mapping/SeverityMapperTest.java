package org.opentripplanner.apis.transmodel.mapping;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.opentripplanner.apis.transmodel.mapping.SeverityMapper.getTransmodelSeverity;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.opentripplanner.routing.alertpatch.AlertSeverity;

class SeverityMapperTest {

  @Test
  void mapNullToNormal() {
    assertEquals("normal", getTransmodelSeverity(null));
  }

  @Test
  void mapSeverities() {
    assertEquals("unknown", getTransmodelSeverity(AlertSeverity.UNKNOWN_SEVERITY));
    assertEquals("noImpact", getTransmodelSeverity(AlertSeverity.INFO));
    assertEquals("verySlight", getTransmodelSeverity(AlertSeverity.VERY_SLIGHT));
    assertEquals("slight", getTransmodelSeverity(AlertSeverity.SLIGHT));
    assertEquals("normal", getTransmodelSeverity(AlertSeverity.WARNING));
    assertEquals("severe", getTransmodelSeverity(AlertSeverity.SEVERE));
    assertEquals("verySevere", getTransmodelSeverity(AlertSeverity.VERY_SEVERE));
  }

  /**
   * The deprecated 'undefined' value of the API enum is never returned by OTP.
   */
  @ParameterizedTest
  @EnumSource(AlertSeverity.class)
  void undefinedIsNeverReturned(AlertSeverity severity) {
    assertNotEquals("undefined", getTransmodelSeverity(severity));
  }
}
