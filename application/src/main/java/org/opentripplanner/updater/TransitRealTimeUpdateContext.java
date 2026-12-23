package org.opentripplanner.updater;

import org.opentripplanner.service.realtimevehicles.RealtimeVehicleRepository;
import org.opentripplanner.service.shape.ShapeRepository;
import org.opentripplanner.service.transitalert.TransitAlertRepository;
import org.opentripplanner.transit.elevatorstatus.ElevatorStatusRepository;
import org.opentripplanner.transit.repository.TimetableRepository;
import org.opentripplanner.transit.service.TransitRepository;
import org.opentripplanner.transit.transfer.regular.RegularTransferRepository;
import org.opentripplanner.updater.trip.gtfs.GtfsRealtimeFuzzyTripMatcher;
import org.opentripplanner.updater.trip.siri.EntityResolver;

/**
 * Give access to the transit data in the context of a real-time update task in the transit write
 * domain. The services exposed must be used only from the transit domain's writer thread.
 */
public interface TransitRealTimeUpdateContext {
  /**
   * Return the mutable realtime-timetable repository (write buffer) for this update task. Callers
   * must only use this from the single writer thread. Entity lookups (trips, routes, patterns)
   * on this repository already fall back to scheduled data, so this is also the way to resolve
   * entities that see all in-progress real-time additions not yet committed to a published
   * snapshot.
   */
  TimetableRepository timetableRepository();

  /**
   * Return the scheduled (non-realtime) transit repository. Use this only for lookups that have
   * no realtime concept (agencies, operators, stops, time zone); for entity lookups that should
   * see realtime data, use {@link #timetableRepository()} instead.
   */
  TransitRepository transitRepository();

  /**
   * Return the mutable realtime-vehicle repository for this update task. Callers must only use
   * this from the single writer thread. Accessing it causes the current transaction to publish a
   * new vehicle snapshot at commit — even if nothing was written — so only call it when there are
   * vehicle updates to apply.
   */
  RealtimeVehicleRepository realtimeVehicleRepository();

  /**
   * Return the mutable shape repository for this update task. Callers must only use this from the
   * single writer thread. Accessing it causes the current transaction to publish a new shape
   * snapshot at commit — even if nothing was written — so only call it when a shape is to be
   * written.
   */
  ShapeRepository shapeRepository();

  /** Return the mutable transit-alert repository for this update task. */
  TransitAlertRepository transitAlertRepository();

  /**
   * Return a GTFS-RT fuzzy trip matcher that can look up both scheduled and real-time data.
   * The GTFS-RT fuzzy trip matcher has access to all real-time updates applied so far,
   * including those not yet committed in a published snapshot.
   */
  GtfsRealtimeFuzzyTripMatcher gtfsRealtimeFuzzyTripMatcher();

  /**
   * Return an entity resolver that can look up both scheduled and real-time data. The entity
   * resolver has access to all real-time updates applied so far, including those not yet committed
   * in a published snapshot.
   */
  EntityResolver entityResolver(String feedId);

  /**
   * Return the mutable elevator status repository for this update task. It must only be used on
   * the single writer thread. Accessing it causes the current transaction to publish a new elevator
   * status snapshot at commit, even if nothing was written.
   */
  ElevatorStatusRepository elevatorStatusRepository();

  /**
   * Return the mutable regular transfer repository for this update task. It must only be used on
   * the single writer thread. Accessing it causes the current transaction to publish a new snapshot
   * of the regular transfers at commit, even if nothing was written.
   */
  RegularTransferRepository<?> regularTransferRepository();
}
