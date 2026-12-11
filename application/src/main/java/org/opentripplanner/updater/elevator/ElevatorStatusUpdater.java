package org.opentripplanner.updater.elevator;

import java.util.List;
import org.opentripplanner.transit.elevatorstatus.model.ElevatorStatus;
import org.opentripplanner.updater.TransitRealTimeUpdateContext;
import org.opentripplanner.updater.spi.DataSource;
import org.opentripplanner.updater.spi.PollingGraphUpdater;
import org.opentripplanner.updater.spi.PollingGraphUpdaterParameters;
import org.opentripplanner.updater.spi.WriteDomain;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Polls the status of elevators from a {@link DataSource}, and updates it with the
 * {@link ElevatorStatusUpdateService}: the update is prepared on the thread of the updater, and
 * applied in a task on the transit writer thread. An elevator that is not in a poll keeps its
 * status, so several updaters can each report their own elevators. The updater keeps no state of
 * its own.
 * <p>
 * The task does no I/O, so a failure in it is a bug. A failed task can leave the street edges, the
 * elevator status and the transfers out of step until the elevators out of service change again.
 */
public class ElevatorStatusUpdater extends PollingGraphUpdater<TransitRealTimeUpdateContext> {

  private static final Logger LOG = LoggerFactory.getLogger(ElevatorStatusUpdater.class);

  private final DataSource<ElevatorStatus> source;
  private final ElevatorStatusUpdateService elevatorStatusUpdateService;

  public ElevatorStatusUpdater(
    PollingGraphUpdaterParameters parameters,
    DataSource<ElevatorStatus> source,
    ElevatorStatusUpdateService elevatorStatusUpdateService
  ) {
    super(parameters);
    this.source = source;
    this.elevatorStatusUpdateService = elevatorStatusUpdateService;
    LOG.info("Creating elevator status updater running every {}", pollingPeriod());
  }

  @Override
  public WriteDomain<TransitRealTimeUpdateContext> writeDomain() {
    return WriteDomain.TRANSIT;
  }

  @Override
  protected void runPolling() {
    if (!source.update()) {
      return;
    }
    var update = elevatorStatusUpdateService.prepare(List.copyOf(source.getUpdates()));
    updateGraph(context -> {
      if (update.apply(context.elevatorStatusRepository(), context::regularTransferRepository)) {
        ElevatorStatusMetrics.countTransfersPreparedAgain(getConfigRef());
      }
    });
  }

  @Override
  public String toString() {
    return getClass().getSimpleName() + "{" + source + "}";
  }
}
