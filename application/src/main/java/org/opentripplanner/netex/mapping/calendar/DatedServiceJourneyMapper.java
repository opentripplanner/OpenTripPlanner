package org.opentripplanner.netex.mapping.calendar;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.entur.netex2.model.DatedServiceJourney;
import org.entur.netex2.model.OperatingDay;
import org.entur.netex2.model.OperatingDayRefStructure;
import org.jspecify.annotations.Nullable;
import org.opentripplanner.netex.index.api.ReadOnlyHierarchicalMapById;
import org.opentripplanner.netex.mapping.TripServiceAlterationMapper;
import org.opentripplanner.transit.model.calendar.ServiceDateSet;

/**
 * This class is responsible for indexing and mapping {@link DatedServiceJourney}.
 */
public class DatedServiceJourneyMapper {

  /**
   * Map a list of DSJs to a set of service days.
   */
  public static Collection<LocalDate> mapToServiceDates(
    Iterable<DatedServiceJourney> dsjs,
    ReadOnlyHierarchicalMapById<OperatingDay> operatingDayById
  ) {
    List<LocalDate> result = new ArrayList<>();
    for (DatedServiceJourney dsj : dsjs) {
      result.add(serviceDate(dsj, operatingDayById));
    }
    return result;
  }

  /**
   * Map a list of DSJs to the service days where all the DSJs of the day are canceled or replaced.
   */
  public static ServiceDateSet mapToCanceledOrReplacedDates(
    Iterable<DatedServiceJourney> dsjs,
    ReadOnlyHierarchicalMapById<OperatingDay> operatingDayById
  ) {
    Set<LocalDate> canceledDates = new HashSet<>();
    Set<LocalDate> runningDates = new HashSet<>();
    for (DatedServiceJourney dsj : dsjs) {
      var alteration = TripServiceAlterationMapper.mapAlteration(dsj.getServiceAlteration());
      var dates = alteration.isCanceledOrReplaced() ? canceledDates : runningDates;
      dates.add(serviceDate(dsj, operatingDayById));
    }
    canceledDates.removeAll(runningDates);
    return ServiceDateSet.of(canceledDates);
  }

  private static LocalDate serviceDate(
    DatedServiceJourney dsj,
    ReadOnlyHierarchicalMapById<OperatingDay> operatingDayById
  ) {
    OperatingDay opDay = operatingDay(dsj, operatingDayById);
    if (opDay == null) {
      // There is a validation on this, so we should never get here
      throw new NullPointerException(
        "DatedServiceJourney operating-day not found. DSJ Id: " + dsj.getId()
      );
    }
    return OperatingDayMapper.map(opDay);
  }

  @Nullable
  private static OperatingDay operatingDay(
    DatedServiceJourney dsj,
    ReadOnlyHierarchicalMapById<OperatingDay> operatingDayById
  ) {
    OperatingDayRefStructure operatingDayRef = dsj.getOperatingDayRef();
    return operatingDayRef == null ? null : operatingDayById.lookup(operatingDayRef.getRef());
  }
}
