package org.opentripplanner.updater.elevator;

import java.util.HashSet;
import java.util.List;
import org.opentripplanner.service.elevatorstatus.ElevatorStatusRepository;
import org.opentripplanner.service.elevatorstatus.model.ElevatorStatus;
import org.opentripplanner.street.elevator.ElevatorEdgeIndex;
import org.opentripplanner.updater.TransitRealTimeUpdateContext;
import org.opentripplanner.updater.spi.DataSource;
import org.opentripplanner.updater.spi.PollingGraphUpdater;
import org.opentripplanner.updater.spi.PollingGraphUpdaterParameters;
import org.opentripplanner.updater.spi.WriteDomain;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Polls the status of elevators from a {@link DataSource} and applies it. The status of an
 * elevator is kept in the {@link ElevatorStatusRepository} until a source reports it again, so an
 * elevator that is not in a poll keeps its status. Several updaters can each report their own
 * elevators. The updater keeps no state of its own.
 * <p>
 * The updater belongs to the transit write domain. Each poll is applied in one task on the
 * transit writer thread. The statuses are written to the repository, and if the elevators out of
 * service changed:
 * <ol>
 *   <li>The elevators are set in or out of service on the street edges, see
 *   {@link ElevatorEdgeIndex#setOutOfService}. Street searches see the change at once.</li>
 *   <li>An {@link ElevatorStatusChanged} event with all the elevators out of service is published.
 *   The data the handlers derive from it changes when the transaction commits.</li>
 * </ol>
 * The order matters when an elevator comes back into service: a handler may derive data from the
 * street edges, so the elevator must be in service on the street before the event is handled.
 * <p>
 * A failed task is not retried. What it wrote before it failed is committed, so the repository
 * already holds the new statuses, and the next poll with the same statuses changes nothing. The
 * edges and the derived data may then be out of step until the elevators out of service change
 * again.
 */
public class ElevatorStatusUpdater extends PollingGraphUpdater<TransitRealTimeUpdateContext> {

  private static final Logger LOG = LoggerFactory.getLogger(ElevatorStatusUpdater.class);

  private final DataSource<ElevatorStatus> source;
  private final ElevatorEdgeIndex elevatorEdgeIndex;

  public ElevatorStatusUpdater(
    PollingGraphUpdaterParameters parameters,
    DataSource<ElevatorStatus> source,
    ElevatorEdgeIndex elevatorEdgeIndex
  ) {
    super(parameters);
    this.source = source;
    this.elevatorEdgeIndex = elevatorEdgeIndex;
    LOG.info(
      "Creating elevator status updater running every {}: {} elevators with an id in the graph",
      pollingPeriod(),
      elevatorEdgeIndex.elevatorIds().size()
    );
  }

  @Override
  public WriteDomain<TransitRealTimeUpdateContext> writeDomain() {
    return WriteDomain.TRANSIT;
  }

  @Override
  protected void runPolling() {
    if (source.update()) {
      var statuses = List.copyOf(source.getUpdates());
      updateGraph(context -> update(context, statuses));
    }
  }

  private void update(TransitRealTimeUpdateContext context, List<ElevatorStatus> statuses) {
    var repository = context.elevatorStatusRepository();
    if (!repository.update(statuses)) {
      return;
    }
    var outOfServiceIds = repository.outOfServiceIds();
    var unknownIds = new HashSet<String>();
    for (var id : outOfServiceIds) {
      if (!elevatorEdgeIndex.setOutOfService(id, true)) {
        unknownIds.add(id);
      }
    }
    for (var id : elevatorEdgeIndex.elevatorIds()) {
      if (!outOfServiceIds.contains(id)) {
        elevatorEdgeIndex.setOutOfService(id, false);
      }
    }
    LOG.info("{} elevators are out of service", outOfServiceIds.size());
    if (!unknownIds.isEmpty()) {
      LOG.warn("Elevators out of service that are not in the street graph: {}", unknownIds);
    }
    context.publish(new ElevatorStatusChanged(outOfServiceIds));
  }

  @Override
  public String toString() {
    return getClass().getSimpleName() + "{" + source + "}";
  }
}
