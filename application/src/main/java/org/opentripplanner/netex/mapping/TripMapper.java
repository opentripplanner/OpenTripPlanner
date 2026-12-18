package org.opentripplanner.netex.mapping;

import com.google.common.collect.Multimap;
import jakarta.xml.bind.JAXBElement;
import java.util.Map;
import java.util.function.Supplier;
import org.entur.netex2.model.DatedServiceJourney;
import org.entur.netex2.model.DirectionTypeEnumeration;
import org.entur.netex2.model.JourneyPattern_VersionStructure;
import org.entur.netex2.model.LineRefStructure;
import org.entur.netex2.model.OperatingDay;
import org.entur.netex2.model.Route;
import org.entur.netex2.model.ServiceJourney;
import org.jspecify.annotations.Nullable;
import org.opentripplanner.core.model.accessibility.Accessibility;
import org.opentripplanner.core.model.i18n.NonLocalizedString;
import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.graph_builder.issue.api.DataImportIssueStore;
import org.opentripplanner.netex.index.api.ReadOnlyHierarchicalMap;
import org.opentripplanner.netex.index.api.ReadOnlyHierarchicalMapById;
import org.opentripplanner.netex.mapping.calendar.DatedServiceJourneyMapper;
import org.opentripplanner.netex.mapping.support.FeedScopedIdFactory;
import org.opentripplanner.netex.mapping.support.NetexMainAndSubMode;
import org.opentripplanner.netex.support.JourneyPatternHelper;
import org.opentripplanner.transit.model.framework.DefaultEntityById;
import org.opentripplanner.transit.model.framework.EntityById;
import org.opentripplanner.transit.model.organization.Operator;
import org.opentripplanner.transit.model.timetable.Trip;
import org.opentripplanner.transit.model.timetable.VehicleAssignment;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * This maps a NeTEx ServiceJourney to an OTP Trip. A ServiceJourney can be connected to a Line (OTP
 * Route) in two ways. Either directly from the ServiceJourney or through JourneyPattern → Route.
 * The former has precedent over the latter.
 */
class TripMapper {

  private static final Logger LOG = LoggerFactory.getLogger(TripMapper.class);

  private final FeedScopedIdFactory idFactory;
  private final DataImportIssueStore issueStore;
  private final EntityById<org.opentripplanner.transit.model.network.Route> otpRouteById;
  private final ReadOnlyHierarchicalMap<String, Route> routeById;
  private final ReadOnlyHierarchicalMap<
    String,
    JourneyPattern_VersionStructure
  > journeyPatternsById;
  private final Map<String, FeedScopedId> serviceIds;
  private final Multimap<String, DatedServiceJourney> datedServiceJourneysBySJId;
  private final ReadOnlyHierarchicalMapById<OperatingDay> operatingDayById;
  private final EntityById<Operator> operatorsById;
  private final TransportModeMapper transportModeMapper = new TransportModeMapper();
  private final EntityById<Trip> mappedTrips = new DefaultEntityById<>();

  TripMapper(
    FeedScopedIdFactory idFactory,
    DataImportIssueStore issueStore,
    EntityById<Operator> operatorsById,
    EntityById<org.opentripplanner.transit.model.network.Route> otpRouteById,
    ReadOnlyHierarchicalMap<String, Route> routeById,
    ReadOnlyHierarchicalMap<String, JourneyPattern_VersionStructure> journeyPatternsById,
    Map<String, FeedScopedId> serviceIds,
    Multimap<String, DatedServiceJourney> datedServiceJourneysBySJId,
    ReadOnlyHierarchicalMapById<OperatingDay> operatingDayById
  ) {
    this.idFactory = idFactory;
    this.issueStore = issueStore;
    this.otpRouteById = otpRouteById;
    this.routeById = routeById;
    this.journeyPatternsById = journeyPatternsById;
    this.serviceIds = serviceIds;
    this.datedServiceJourneysBySJId = datedServiceJourneysBySJId;
    this.operatingDayById = operatingDayById;
    this.operatorsById = operatorsById;
  }

  /**
   * Map a service journey to a trip.
   * <p>
   *
   * @return valid trip or {@code null} if unable to map to a valid trip.
   */
  @Nullable
  Trip mapServiceJourney(ServiceJourney serviceJourney, Supplier<String> headsign) {
    FeedScopedId serviceId = serviceIds.get(serviceJourney.getId());

    if (serviceId == null) {
      LOG.warn("Unable to map ServiceJourney, missing Route. SJ id: {}", serviceJourney.getId());
      return null;
    }

    org.opentripplanner.transit.model.network.Route route = resolveRoute(serviceJourney);

    if (route == null) {
      return null;
    }

    FeedScopedId id = idFactory.createId(serviceJourney.getId());

    if (mappedTrips.containsKey(id)) {
      return mappedTrips.get(id);
    }

    var wheelChairBoarding = WheelChairMapper.wheelchairAccessibility(
      serviceJourney.getAccessibilityAssessment(),
      Accessibility.NO_INFORMATION
    );

    var builder = Trip.of(id);
    builder.withRoute(route);
    builder.withServiceId(serviceId);
    builder.withWheelchairBoarding(wheelChairBoarding);

    if (serviceJourney.getPrivateCode() != null) {
      builder.withNetexInternalPlanningCode(serviceJourney.getPrivateCode().getValue());
    }

    builder.withShortName(
      serviceJourney.getPublicCode() != null ? serviceJourney.getPublicCode().getValue() : null
    );
    builder.withOperator(findOperator(serviceJourney));
    builder.withVehicleAssignment(
      VehicleAssignment.ofNullable(
        null,
        VehicleTypeRefMapper.mapVehicleTypeRef(serviceJourney.getVehicleTypeRef())
      )
    );

    if (serviceJourney.getTransportMode() != null) {
      NetexMainAndSubMode transitMode = null;
      try {
        transitMode = transportModeMapper.map(
          serviceJourney.getTransportMode(),
          serviceJourney.getTransportSubmode()
        );
      } catch (TransportModeMapper.UnsupportedModeException e) {
        issueStore.add(
          "UnsupportedModeInServiceJourney",
          "Unsupported mode in ServiceJourney. Mode: %s, sj: %s",
          e.mode,
          serviceJourney.getId()
        );
        return null;
      }
      builder.withMode(transitMode.mainMode());
      builder.withNetexSubmode(transitMode.subMode());
      builder.withCarsAllowed(
        transportModeMapper.mapCarsAllowed(serviceJourney.getTransportSubmode())
      );
    } else {
      builder.withCarsAllowed(transportModeMapper.mapCarsAllowed(route.getNetexSubmode()));
    }

    builder.withDirection(DirectionMapper.map(resolveDirectionType(serviceJourney)));

    builder.withNetexAlteration(
      TripServiceAlterationMapper.mapAlteration(serviceJourney.getServiceAlteration())
    );
    builder.withNetexCanceledOrReplacedDates(
      DatedServiceJourneyMapper.mapToCanceledOrReplacedDates(
        datedServiceJourneysBySJId.get(serviceJourney.getId()),
        operatingDayById
      )
    );

    // TODO RTM - Instead of getting the first headsign from the StopTime this could be the
    //          - default behaviour of the TransitRepository - So, in the NeTEx mapper we would just
    //          - ignore setting the headsign on the Trip.
    builder.withHeadsign(new NonLocalizedString(headsign.get()));

    return builder.build();
  }

  private DirectionTypeEnumeration resolveDirectionType(ServiceJourney serviceJourney) {
    if (serviceJourney.getDirectionType() != null) {
      return serviceJourney.getDirectionType();
    }
    var pattern = findJourneyPattern(serviceJourney);
    if (pattern != null && pattern.getDirectionType() != null) {
      return pattern.getDirectionType();
    }
    var netexRoute = lookUpNetexRoute(serviceJourney);
    if (netexRoute != null && netexRoute.getDirectionType() != null) {
      return netexRoute.getDirectionType();
    } else {
      return null;
    }
  }

  private Route lookUpNetexRoute(ServiceJourney serviceJourney) {
    if (serviceJourney.getJourneyPatternRef() != null) {
      var journeyPattern = findJourneyPattern(serviceJourney);
      if (journeyPattern != null && journeyPattern.getRouteRef() != null) {
        String routeRef = journeyPattern.getRouteRef().getRef();
        return routeById.lookup(routeRef);
      }
    }
    return null;
  }

  private JourneyPattern_VersionStructure findJourneyPattern(ServiceJourney serviceJourney) {
    return journeyPatternsById.lookup(serviceJourney.getJourneyPatternRef().getValue().getRef());
  }

  private org.opentripplanner.transit.model.network.@Nullable Route resolveRoute(
    ServiceJourney serviceJourney
  ) {
    String lineRef = null;
    // Check for direct connection to Line
    JAXBElement<? extends LineRefStructure> lineRefStruct = serviceJourney.getLineRef();

    if (lineRefStruct != null) {
      // Connect to Line referenced directly from ServiceJourney
      lineRef = lineRefStruct.getValue().getRef();
    } else if (serviceJourney.getJourneyPatternRef() != null) {
      // Connect to Line referenced through JourneyPattern->Route
      var journeyPattern = findJourneyPattern(serviceJourney);
      lineRef = JourneyPatternHelper.getLineFromRoute(routeById, journeyPattern);
    }
    org.opentripplanner.transit.model.network.Route route = otpRouteById.get(
      idFactory.createId(lineRef)
    );

    if (route == null) {
      issueStore.add(
        "InvalidLineRef",
        "Unable to map ServiceJourney. SJ id: %s, LineRef: %s",
        serviceJourney.getId(),
        lineRef
      );
    }
    return route;
  }

  @Nullable
  private Operator findOperator(ServiceJourney serviceJourney) {
    var opeRef = serviceJourney.getOperatorRef();
    if (opeRef == null) {
      return null;
    }
    return operatorsById.get(idFactory.createId(opeRef.getRef()));
  }
}
