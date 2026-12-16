package org.opentripplanner.updater.alert.siri;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Duration;
import java.time.ZonedDateTime;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.opentripplanner.framework.io.HttpHeaders;
import org.opentripplanner.service.transitalert.internal.DefaultTransitAlertRepository;
import org.opentripplanner.updater.DefaultTransitRealTimeUpdateContext;
import org.opentripplanner.updater.TransitRealTimeUpdateContext;
import org.opentripplanner.updater.spi.WriteToGraphCallback;
import org.opentripplanner.updater.support.siri.SiriLoader;
import uk.org.siri.siri21.ServiceDelivery;
import uk.org.siri.siri21.Siri;
import uk.org.siri.siri21.SituationExchangeDeliveryStructure;

class SiriSXUpdaterTest {

  private static final String REQUESTOR_REF = "otp-test";

  /** Fetches and write results, in the order they happened. */
  private final List<String> events = new CopyOnWriteArrayList<>();
  private final FakeSiriLoader loader = new FakeSiriLoader();
  private volatile boolean failWrites = false;

  private ExecutorService writerThread;
  private SiriSXUpdater updater;

  @BeforeEach
  void setUp() {
    writerThread = Executors.newSingleThreadExecutor();

    var repository = new DefaultTransitAlertRepository();
    // The SIRI-SX handler only uses the alert repository, so the other parts are left out.
    var context = new DefaultTransitRealTimeUpdateContext(
      null,
      null,
      unavailable(),
      unavailable(),
      unavailable(),
      unavailable(),
      () -> {
        if (failWrites) {
          throw new IllegalStateException("Simulated failure while applying the delivery");
        }
        return repository;
      }
    );

    updater = new SiriSXUpdater(
      new SiriSXUpdaterParameters(
        "test",
        "F",
        "http://localhost/sx",
        REQUESTOR_REF,
        Duration.ofMinutes(1),
        Duration.ZERO,
        Duration.ofSeconds(10),
        false,
        HttpHeaders.empty()
      ),
      loader
    );
    updater.setup(graphWriter(context));
  }

  @AfterEach
  void tearDown() {
    writerThread.shutdownNow();
  }

  @Test
  void appliesEachPageBeforeFetchingTheNext() {
    loader.addPages(page(true), page(false));

    updater.run();

    assertEquals(
      List.of("fetch " + REQUESTOR_REF, "applied", "fetch " + REQUESTOR_REF, "applied"),
      events
    );
  }

  @Test
  void keepsTheRequestorRefWhenAllPagesAreApplied() {
    loader.addPages(page(false));
    updater.run();
    events.clear();

    loader.addPages(page(false));
    updater.run();

    assertEquals(List.of("fetch " + REQUESTOR_REF, "applied"), events);
  }

  @Test
  void skipsRemainingPagesAndResyncsWhenApplyingFails() {
    failWrites = true;
    loader.addPages(page(true), page(false));

    updater.run();

    assertEquals(List.of("fetch " + REQUESTOR_REF, "failed"), events);

    events.clear();
    failWrites = false;
    loader.clearPages();
    loader.addPages(page(false));

    updater.run();

    assertEquals(List.of("fetch " + REQUESTOR_REF + "-retry-1", "applied"), events);
  }

  @Test
  void resyncsOnlyOnceWhileTheDeliveryKeepsFailing() {
    failWrites = true;
    loader.addPages(page(false));
    updater.run();
    events.clear();

    // The resent delivery fails as well: keep the requestorRef and continue with the next page
    loader.addPages(page(true), page(false));
    updater.run();
    assertEquals(
      List.of(
        "fetch " + REQUESTOR_REF + "-retry-1",
        "failed",
        "fetch " + REQUESTOR_REF + "-retry-1",
        "failed"
      ),
      events
    );
    events.clear();

    // Once a delivery is applied, a new failure resyncs again
    failWrites = false;
    loader.addPages(page(false));
    updater.run();
    failWrites = true;
    loader.addPages(page(false));
    updater.run();
    failWrites = false;
    loader.addPages(page(false));
    updater.run();

    assertEquals(
      List.of(
        "fetch " + REQUESTOR_REF + "-retry-1",
        "applied",
        "fetch " + REQUESTOR_REF + "-retry-1",
        "failed",
        "fetch " + REQUESTOR_REF + "-retry-2",
        "applied"
      ),
      events
    );
  }

  /**
   * Runs the tasks on a separate thread and, like the real graph writer, logs and swallows task
   * errors so the returned future always completes normally.
   */
  private WriteToGraphCallback<TransitRealTimeUpdateContext> graphWriter(
    TransitRealTimeUpdateContext context
  ) {
    return task ->
      writerThread.submit(() -> {
        try {
          task.run(context);
          events.add("applied");
        } catch (RuntimeException e) {
          events.add("failed");
        }
      });
  }

  private static <T> Supplier<T> unavailable() {
    return () -> {
      throw new UnsupportedOperationException("Not available in this test");
    };
  }

  private static Siri page(boolean moreData) {
    var delivery = new ServiceDelivery();
    delivery.setResponseTimestamp(ZonedDateTime.now());
    delivery.setMoreData(moreData);
    var sxDelivery = new SituationExchangeDeliveryStructure();
    sxDelivery.setSituations(new SituationExchangeDeliveryStructure.Situations());
    delivery.getSituationExchangeDeliveries().add(sxDelivery);
    var siri = new Siri();
    siri.setServiceDelivery(delivery);
    return siri;
  }

  private class FakeSiriLoader implements SiriLoader {

    private final Deque<Siri> pages = new ArrayDeque<>();

    void addPages(Siri... siris) {
      pages.addAll(List.of(siris));
    }

    void clearPages() {
      pages.clear();
    }

    @Override
    public Optional<Siri> fetchSXFeed(String requestorRef) {
      events.add("fetch " + requestorRef);
      return Optional.ofNullable(pages.poll());
    }

    @Override
    public Optional<Siri> fetchETFeed(String requestorRef) {
      throw new UnsupportedOperationException();
    }
  }
}
