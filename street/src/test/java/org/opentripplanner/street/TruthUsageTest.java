package org.opentripplanner.street;

import org.junit.jupiter.api.Test;
import org.opentripplanner.core.testfixtures.arch.TruthUsage;

class TruthUsageTest {

  @Test
  void truthIsOnlyUsedForCollectionsAndOptionals() {
    TruthUsage.verifyTestClasses(TruthUsageTest.class);
  }
}
