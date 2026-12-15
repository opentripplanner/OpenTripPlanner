package org.opentripplanner.apis.gtfs.model;

import org.opentripplanner.transit.model.timetable.TripOnServiceDate;
import org.opentripplanner.transit.model.timetable.TripTimeOnDate;

/**
 * A canceled stop call together with the {@link TripOnServiceDate} it belongs to.
 */
public record StopCallOnTripOnServiceDate(
  TripOnServiceDate tripOnServiceDate,
  TripTimeOnDate stopCall
) {}
