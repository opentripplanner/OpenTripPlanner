package org.opentripplanner.updater;

import java.util.concurrent.Future;
import java.util.function.Function;
import org.opentripplanner.core.model.transaction.RepositoryHandle;
import org.opentripplanner.core.model.transaction.UpdateManager;
import org.opentripplanner.core.model.transaction.WriteContext;
import org.opentripplanner.service.realtimevehicles.RealtimeVehicleRepository;
import org.opentripplanner.service.realtimevehicles.RealtimeVehicleRepositorySnapshot;
import org.opentripplanner.service.shape.ShapeRepository;
import org.opentripplanner.service.shape.ShapeRepositorySnapshot;
import org.opentripplanner.service.transitalert.TransitAlertRepository;
import org.opentripplanner.service.transitalert.TransitAlertRepositorySnapshot;
import org.opentripplanner.street.graph.Graph;
import org.opentripplanner.transit.elevatorstatus.ElevatorStatusRepository;
import org.opentripplanner.transit.elevatorstatus.ElevatorStatusRepositorySnapshot;
import org.opentripplanner.transit.repository.TimetableRepository;
import org.opentripplanner.transit.repository.TimetableRepositorySnapshot;
import org.opentripplanner.transit.service.TransitRepository;
import org.opentripplanner.transit.transfer.regular.RegularTransferRepository;
import org.opentripplanner.updater.spi.WriteToGraphCallback;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Serialises the graph write operations of one write domain by delegating to that domain's
 * {@link UpdateManager}, which owns the single-threaded executor. Each write task receives the
 * update context of its domain: transit tasks get access to the mutable realtime-timetable
 * repository, street tasks get access to the street model.
 * <p>
 * This class will eventually be removed once all updaters submit directly to
 * {@link UpdateManager}.
 *
 * @param <C> the update context of this domain, see {@link GraphWriterRunnable}
 */
public class GraphWriterService<C> implements WriteToGraphCallback<C> {

  private static final Logger LOG = LoggerFactory.getLogger(GraphWriterService.class);

  private final UpdateManager updateManager;
  private final Function<WriteContext, C> contextFactory;

  private GraphWriterService(
    UpdateManager updateManager,
    Function<WriteContext, C> contextFactory
  ) {
    this.updateManager = updateManager;
    this.contextFactory = contextFactory;
  }

  /**
   * Create the bridge for the transit write domain. Each task checks out the mutable
   * realtime-timetable repository for the current transaction. The realtime-vehicle, elevator
   * status and regular transfer repositories are resolved lazily: only tasks that use them cause a
   * new snapshot of them to be published at commit.
   */
  public static GraphWriterService<TransitRealTimeUpdateContext> forTransitDomain(
    UpdateManager updateManager,
    RepositoryHandle<TimetableRepositorySnapshot, TimetableRepository> timetableHandle,
    RepositoryHandle<
      RealtimeVehicleRepositorySnapshot,
      RealtimeVehicleRepository
    > realtimeVehicleHandle,
    RepositoryHandle<ShapeRepositorySnapshot, ShapeRepository> shapeHandle,
    RepositoryHandle<
      ElevatorStatusRepositorySnapshot,
      ElevatorStatusRepository
    > elevatorStatusHandle,
    RepositoryHandle<?, ? extends RegularTransferRepository<?>> regularTransferHandle,
    RepositoryHandle<TransitAlertRepositorySnapshot, TransitAlertRepository> transitAlertHandle,
    TransitRepository transitRepository
  ) {
    return new GraphWriterService<>(updateManager, ctx ->
      new DefaultTransitRealTimeUpdateContext(
        transitRepository,
        ctx.repository(timetableHandle),
        () -> ctx.repository(realtimeVehicleHandle),
        () -> ctx.repository(shapeHandle),
        () -> ctx.repository(elevatorStatusHandle),
        () -> ctx.repository(regularTransferHandle),
        () -> ctx.repository(transitAlertHandle)
      )
    );
  }

  /**
   * Create the bridge for the street write domain.
   */
  public static GraphWriterService<StreetRealTimeUpdateContext> forStreetDomain(
    UpdateManager updateManager,
    Graph graph
  ) {
    var context = new DefaultStreetRealTimeUpdateContext(graph);
    return new GraphWriterService<>(updateManager, ctx -> context);
  }

  @Override
  public Future<Void> execute(GraphWriterRunnable<C> runnable) {
    return updateManager.submit(ctx -> {
      var context = contextFactory.apply(ctx);
      try {
        runnable.run(context);
      } catch (Exception e) {
        LOG.error("Error while running graph writer {}:", runnable.getClass().getName(), e);
      }
    });
  }

  public void stop() {
    updateManager.shutdown();
  }
}
