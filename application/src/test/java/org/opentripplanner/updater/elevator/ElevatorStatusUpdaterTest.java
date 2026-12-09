package org.opentripplanner.updater.elevator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.opentripplanner.transit.elevatorstatus.model.ElevatorStatusTestFactory.outOfService;

import io.micrometer.core.instrument.Metrics;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;
import org.opentripplanner.framework.application.OTPFeature;
import org.opentripplanner.transit.elevatorstatus.ElevatorStatusRepository;
import org.opentripplanner.transit.elevatorstatus.internal.DefaultElevatorStatusRepository;
import org.opentripplanner.transit.elevatorstatus.model.ElevatorStatus;
import org.opentripplanner.updater.DefaultTransitRealTimeUpdateContext;
import org.opentripplanner.updater.spi.DataSource;
import org.opentripplanner.updater.spi.PollingGraphUpdaterParameters;

class ElevatorStatusUpdaterTest {

  private final ElevatorStatusRepository elevatorStatus = new DefaultElevatorStatusRepository();
  private int transferRepositoryLookups = 0;
  private final FakeDataSource source = new FakeDataSource();
  private final RecordingService service = new RecordingService();
  private final ElevatorStatusUpdater subject = new ElevatorStatusUpdater(
    new Parameters(),
    source,
    service
  );

  ElevatorStatusUpdaterTest() {
    subject.setup(task -> {
      task.run(
        new DefaultTransitRealTimeUpdateContext(
          null,
          null,
          () -> null,
          () -> null,
          () -> elevatorStatus,
          () -> {
            transferRepositoryLookups++;
            return null;
          }
        )
      );
      return CompletableFuture.completedFuture(null);
    });
  }

  @Test
  void theStatusesOfThePollAreAppliedToTheRepositoriesOfTheContext() throws Exception {
    source.statuses = List.of(outOfService("A"));

    subject.run();

    assertEquals(List.of(List.of(outOfService("A"))), service.prepared);
    assertEquals(1, service.appliedTo.size());
    assertSame(elevatorStatus, service.appliedTo.getFirst());
    assertEquals(1, transferRepositoryLookups);
  }

  @Test
  void theUpdatesWhoseTransfersArePreparedAgainAreCounted() throws Exception {
    var registry = new SimpleMeterRegistry();
    Metrics.globalRegistry.add(registry);
    try {
      source.statuses = List.of(outOfService("A"));
      OTPFeature.ActuatorAPI.testOn(() -> {
        service.transfersPreparedAgain = false;
        subject.run();
        service.transfersPreparedAgain = true;
        subject.run();
        subject.run();
      });

      var counter = registry
        .get(ElevatorStatusMetrics.TRANSFERS_PREPARED_AGAIN)
        .tag("configRef", "elevator-test")
        .counter();
      assertEquals(2.0, counter.count());
    } finally {
      Metrics.globalRegistry.remove(registry);
    }
  }

  @Test
  void nothingIsPreparedWithoutAnUpdateOfTheSource() throws Exception {
    source.updated = false;

    subject.run();

    assertEquals(List.of(), service.prepared);
    assertEquals(List.of(), service.appliedTo);
  }

  private static class RecordingService implements ElevatorStatusUpdateService {

    private final List<List<ElevatorStatus>> prepared = new ArrayList<>();
    private final List<ElevatorStatusRepository> appliedTo = new ArrayList<>();
    private boolean transfersPreparedAgain = false;

    @Override
    public PreparedElevatorStatusUpdate prepare(Collection<ElevatorStatus> statuses) {
      prepared.add(List.copyOf(statuses));
      return (elevatorStatus, transfers) -> {
        appliedTo.add(elevatorStatus);
        transfers.get();
        return transfersPreparedAgain;
      };
    }
  }

  private static class FakeDataSource implements DataSource<ElevatorStatus> {

    private boolean updated = true;
    private List<ElevatorStatus> statuses = List.of();

    @Override
    public boolean update() {
      return updated;
    }

    @Override
    public List<ElevatorStatus> getUpdates() {
      return statuses;
    }
  }

  private record Parameters() implements PollingGraphUpdaterParameters {
    @Override
    public Duration frequency() {
      return Duration.ZERO;
    }

    @Override
    public String configRef() {
      return "elevator-test";
    }
  }
}
