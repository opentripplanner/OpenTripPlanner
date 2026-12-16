package org.opentripplanner.updater;

import java.util.function.Supplier;
import org.opentripplanner.service.realtimevehicles.RealtimeVehicleRepository;
import org.opentripplanner.service.shape.ShapeRepository;
import org.opentripplanner.service.transitalert.TransitAlertRepository;
import org.opentripplanner.transit.elevatorstatus.ElevatorStatusRepository;
import org.opentripplanner.transit.repository.TimetableRepository;
import org.opentripplanner.transit.service.TransitRepository;
import org.opentripplanner.transit.transfer.regular.RegularTransferRepository;
import org.opentripplanner.updater.trip.gtfs.GtfsRealtimeFuzzyTripMatcher;
import org.opentripplanner.updater.trip.siri.EntityResolver;

public class DefaultTransitRealTimeUpdateContext implements TransitRealTimeUpdateContext {

  private final TransitRepository transitRepository;
  private final TimetableRepository timetableRepository;

  /**
   * Resolved lazily so that tasks that never touch the realtime vehicles do not cause a needless
   * vehicle snapshot to be created and published at commit.
   */
  private final Supplier<RealtimeVehicleRepository> realtimeVehicleRepository;

  /**
   * Resolved lazily for the same reason as the realtime vehicle repository.
   */
  private final Supplier<ShapeRepository> shapeRepository;
  private final Supplier<TransitAlertRepository> transitAlertRepository;

  /** Resolved lazily, like the realtime vehicles. */
  private final Supplier<ElevatorStatusRepository> elevatorStatusRepository;

  /** Resolved lazily, like the realtime vehicles. */
  private final Supplier<RegularTransferRepository<?>> regularTransferRepository;

  public DefaultTransitRealTimeUpdateContext(
    TransitRepository transitRepository,
    TimetableRepository timetableRepository,
    Supplier<RealtimeVehicleRepository> realtimeVehicleRepository,
    Supplier<ShapeRepository> shapeRepository,
    Supplier<ElevatorStatusRepository> elevatorStatusRepository,
    Supplier<RegularTransferRepository<?>> regularTransferRepository,
    Supplier<TransitAlertRepository> transitAlertRepository
  ) {
    this.transitRepository = transitRepository;
    this.timetableRepository = timetableRepository;
    this.realtimeVehicleRepository = realtimeVehicleRepository;
    this.shapeRepository = shapeRepository;
    this.elevatorStatusRepository = elevatorStatusRepository;
    this.regularTransferRepository = regularTransferRepository;
    this.transitAlertRepository = transitAlertRepository;
  }

  @Override
  public TimetableRepository timetableRepository() {
    return timetableRepository;
  }

  @Override
  public TransitRepository transitRepository() {
    return transitRepository;
  }

  @Override
  public RealtimeVehicleRepository realtimeVehicleRepository() {
    return realtimeVehicleRepository.get();
  }

  @Override
  public ShapeRepository shapeRepository() {
    return shapeRepository.get();
  }

  @Override
  public TransitAlertRepository transitAlertRepository() {
    return transitAlertRepository.get();
  }

  @Override
  public GtfsRealtimeFuzzyTripMatcher gtfsRealtimeFuzzyTripMatcher() {
    return new GtfsRealtimeFuzzyTripMatcher(timetableRepository);
  }

  @Override
  public EntityResolver entityResolver(String feedId) {
    return new EntityResolver(timetableRepository, transitRepository, feedId);
  }

  @Override
  public ElevatorStatusRepository elevatorStatusRepository() {
    return elevatorStatusRepository.get();
  }

  @Override
  public RegularTransferRepository<?> regularTransferRepository() {
    return regularTransferRepository.get();
  }
}
