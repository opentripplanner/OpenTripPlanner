package org.opentripplanner.gbfs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.time.Instant;
import java.util.Date;
import org.junit.jupiter.api.Test;

class GbfsFeedLoaderImplTest {

  @Test
  void convertsDateToEpochSeconds() {
    Instant timestamp = Instant.parse("2026-11-24T14:22:05Z");
    Date date = Date.from(timestamp);

    assertEquals(Integer.valueOf(1795530125), GbfsFeedLoaderImpl.toEpochSeconds(date));
  }

  @Test
  void preservesIntegerEpochSeconds() {
    Integer timestamp = 1795530125;

    assertEquals(timestamp, GbfsFeedLoaderImpl.toEpochSeconds(timestamp));
  }

  @Test
  void handlesNullLastUpdated() {
    assertNull(GbfsFeedLoaderImpl.toEpochSeconds(null));
  }
}
