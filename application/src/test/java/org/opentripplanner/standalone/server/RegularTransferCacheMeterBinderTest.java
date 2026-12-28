package org.opentripplanner.standalone.server;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;

import io.micrometer.core.instrument.Tag;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
import org.opentripplanner.transit.transfer.regular.api.report.RegularTransferCacheMetrics;

class RegularTransferCacheMeterBinderTest {

  private static final List<Tag> TAGS = List.of(Tag.of("cache", "raptorTransfers"));

  @Test
  void exposesTheCountersAsMetersWithAFixedSetOfTags() {
    var metrics = new TestMetrics();
    var registry = new SimpleMeterRegistry();
    new RegularTransferCacheMeterBinder(metrics, "raptorTransfersCache", TAGS).bindTo(registry);

    metrics.size.set(7);
    metrics.hits.set(30);
    metrics.misses.set(5);
    metrics.puts.set(4);
    metrics.evictions.set(2);
    metrics.loadFailures.set(1);
    metrics.loadNanos.set(TimeUnit.SECONDS.toNanos(10));

    assertEquals(7.0, registry.get("cache.size").gauge().value());
    assertEquals(30.0, registry.get("cache.gets").tag("result", "hit").functionCounter().count());
    assertEquals(5.0, registry.get("cache.gets").tag("result", "miss").functionCounter().count());
    assertEquals(4.0, registry.get("cache.puts").functionCounter().count());
    assertEquals(2.0, registry.get("cache.evictions").functionCounter().count());
    var load = registry.get("cache.load.duration").functionTimer();
    // The creations and the failures
    assertEquals(5.0, load.count());
    assertEquals(10.0, load.totalTime(TimeUnit.SECONDS));

    // Nothing is tagged by key, so the number of meters does not depend on the requests
    assertThat(registry.getMeters()).hasSize(6);
    registry
      .getMeters()
      .forEach(m ->
        assertThat(m.getId().getTags()).contains(Tag.of("cache", "raptorTransfersCache"))
      );
  }

  private static final class TestMetrics implements RegularTransferCacheMetrics {

    final AtomicLong size = new AtomicLong();
    final AtomicLong hits = new AtomicLong();
    final AtomicLong misses = new AtomicLong();
    final AtomicLong puts = new AtomicLong();
    final AtomicLong evictions = new AtomicLong();
    final AtomicLong loadFailures = new AtomicLong();
    final AtomicLong loadNanos = new AtomicLong();

    @Override
    public long size() {
      return size.get();
    }

    @Override
    public long hitCount() {
      return hits.get();
    }

    @Override
    public long missCount() {
      return misses.get();
    }

    @Override
    public long putCount() {
      return puts.get();
    }

    @Override
    public long evictionCount() {
      return evictions.get();
    }

    @Override
    public long loadFailureCount() {
      return loadFailures.get();
    }

    @Override
    public long totalLoadTimeNanos() {
      return loadNanos.get();
    }
  }
}
