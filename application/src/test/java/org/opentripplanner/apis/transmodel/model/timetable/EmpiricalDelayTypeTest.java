package org.opentripplanner.apis.transmodel.model.timetable;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import org.junit.jupiter.api.Test;
import org.opentripplanner.apis.transmodel.model.framework.TransmodelScalars;

class EmpiricalDelayTypeTest {

  @Test
  void create() {
    var subject = EmpiricalDelayType.create();

    assertEquals(EmpiricalDelayType.NAME, subject.getName());
    assertFalse(subject.getDescription().isEmpty());

    var p50 = subject.getFieldDefinition("p50");
    assertNotNull(p50);
    assertEquals(TransmodelScalars.DURATION_SCALAR, p50.getType());

    var p90 = subject.getFieldDefinition("p90");
    assertNotNull(p90);
    assertEquals(TransmodelScalars.DURATION_SCALAR, p90.getType());
  }

  @Test
  void dataFetcherForTripTimeOnDate() {}
}
