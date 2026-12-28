package org.opentripplanner.updater.alert.siri.mapping;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.opentripplanner.updater.alert.siri.mapping.SiriSeverityMapper.getAlertSeverityForSiriSeverity;

import org.junit.jupiter.api.Test;
import org.opentripplanner.routing.alertpatch.AlertSeverity;
import uk.org.siri.siri21.SeverityEnumeration;

class SiriSeverityMapperTest {

  @Test
  void mapNullToWarning() {
    assertEquals(AlertSeverity.WARNING, getAlertSeverityForSiriSeverity(null));
  }

  /**
   * SIRI does not distinguish between 'no severity given' and 'undefined severity', so both
   * 'undefined' and 'normal' are mapped to {@link AlertSeverity#WARNING}.
   */
  @Test
  void mapUndefinedToWarning() {
    assertEquals(
      AlertSeverity.WARNING,
      getAlertSeverityForSiriSeverity(SeverityEnumeration.UNDEFINED)
    );
    assertEquals(
      AlertSeverity.WARNING,
      getAlertSeverityForSiriSeverity(SeverityEnumeration.NORMAL)
    );
  }

  @Test
  void mapSeverities() {
    assertEquals(
      AlertSeverity.UNKNOWN_SEVERITY,
      getAlertSeverityForSiriSeverity(SeverityEnumeration.UNKNOWN)
    );
    assertEquals(
      AlertSeverity.INFO,
      getAlertSeverityForSiriSeverity(SeverityEnumeration.NO_IMPACT)
    );
    assertEquals(
      AlertSeverity.VERY_SLIGHT,
      getAlertSeverityForSiriSeverity(SeverityEnumeration.VERY_SLIGHT)
    );
    assertEquals(AlertSeverity.SLIGHT, getAlertSeverityForSiriSeverity(SeverityEnumeration.SLIGHT));
    assertEquals(AlertSeverity.SEVERE, getAlertSeverityForSiriSeverity(SeverityEnumeration.SEVERE));
    assertEquals(
      AlertSeverity.VERY_SEVERE,
      getAlertSeverityForSiriSeverity(SeverityEnumeration.VERY_SEVERE)
    );
  }
}
