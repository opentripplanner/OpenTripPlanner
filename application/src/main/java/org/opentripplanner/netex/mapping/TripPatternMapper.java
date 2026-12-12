package org.opentripplanner.netex.mapping;

import com.google.common.collect.ArrayListMultimap;
import com.google.common.collect.Multimap;
import jakarta.xml.bind.JAXBElement;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;
import org.entur.netex2.model.DatedServiceJourney;
import org.entur.netex2.model.DestinationDisplay;
import org.entur.netex2.model.FlexibleLine;
import org.entur.netex2.model.JourneyPattern_VersionStructure;
import org.entur.netex2.model.OperatingDay;
import org.entur.netex2.model.Route;
import org.entur.netex2.model.RouteView;
import org.entur.netex2.model.ServiceJourney;
import org.entur.netex2.model.ServiceLink;
import org.entur.netex2.model.VehicleJourneyRefStructure;
import org.opentripplanner.core.model.deduplicator.DeduplicatorService;
import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.graph_builder.issue.api.DataImportIssueStore;
import org.opentripplanner.model.StopTime;
import org.opentripplanner.netex.index.api.ReadOnlyHierarchicalMap;
import org.opentripplanner.netex.index.api.ReadOnlyHierarchicalMapById;
import org.opentripplanner.netex.mapping.support.FeedScopedIdFactory;
import org.opentripplanner.service.shape.model.TripShapeFactory;
import org.opentripplanner.transit.model.basic.SubMode;
import org.opentripplanner.transit.model.basic.TransitMode;
import org.opentripplanner.transit.model.framework.DataValidationException;
import org.opentripplanner.transit.model.framework.EntityById;
import org.opentripplanner.transit.model.framework.ImmutableEntityById;
import org.opentripplanner.transit.model.network.StopPattern;
import org.opentripplanner.transit.model.network.TripPattern;
import org.opentripplanner.transit.model.organization.Operator;
import org.opentripplanner.transit.model.site.AreaStop;
import org.opentripplanner.transit.model.site.GroupStop;
import org.opentripplanner.transit.model.site.RegularStop;
import org.opentripplanner.transit.model.site.Station;
import org.opentripplanner.transit.model.timetable.Trip;
import org.opentripplanner.transit.model.timetable.TripOnServiceDate;
import org.opentripplanner.transit.model.timetable.TripTimes;
import org.opentripplanner.transit.model.timetable.TripTimesFactory;
import org.opentripplanner.transit.model.timetable.VehicleAssignment;

/**
 * Maps NeTEx JourneyPattern to OTP TripPattern. All ServiceJourneys in the same JourneyPattern
 * contain the same sequence of stops. This means that they can all use the same StopPattern. Each
 * ServiceJourney contains TimeTabledPassingTimes that are mapped to StopTimes.
 * <p>
 * Headsigns in NeTEx are only specified once and then valid for each subsequent
 * TimeTabledPassingTime until a new headsign is specified. This is accounted for in the mapper.
 * <p>
 * THIS CLASS IS NOT THREADSAFE! This mapper store its intermediate results as part of its state.
 */
class TripPatternMapper {

  public static final String HEADSIGN_EMPTY = "";

  private final DataImportIssueStore issueStore;

  private final FeedScopedIdFactory idFactory;

  private final EntityById<org.opentripplanner.transit.model.network.Route> otpRouteById;

  private final ReadOnlyHierarchicalMap<String, Route> routeById;

  private final Multimap<String, ServiceJourney> serviceJourneysByPatternId =
    ArrayListMultimap.create();

  private final ReadOnlyHierarchicalMapById<OperatingDay> operatingDayById;

  private final Multimap<String, DatedServiceJourney> datedServiceJourneysBySJId;

  private final ReadOnlyHierarchicalMapById<DatedServiceJourney> datedServiceJourneyById;

  private final ReadOnlyHierarchicalMap<String, ServiceJourney> serviceJourneyById;

  private final TripMapper tripMapper;

  private final StopTimesMapper stopTimesMapper;

  private final ServiceLinkMapper serviceLinkMapper;

  private final DeduplicatorService deduplicator;

  TripPatternMapper(
    DataImportIssueStore issueStore,
    FeedScopedIdFactory idFactory,
    EntityById<Operator> operatorById,
    ImmutableEntityById<RegularStop> stopById,
    ImmutableEntityById<Station> stationsById,
    ImmutableEntityById<AreaStop> areaStopById,
    ImmutableEntityById<GroupStop> groupStopById,
    EntityById<org.opentripplanner.transit.model.network.Route> otpRouteById,
    ReadOnlyHierarchicalMap<String, Route> routeById,
    ReadOnlyHierarchicalMap<String, JourneyPattern_VersionStructure> journeyPatternById,
    ReadOnlyHierarchicalMap<String, String> stopPlaceByStopPointRef,
    ReadOnlyHierarchicalMap<String, String> quayIdByStopPointRef,
    ReadOnlyHierarchicalMap<String, String> flexibleStopPlaceIdByStopPointRef,
    ReadOnlyHierarchicalMap<String, DestinationDisplay> destinationDisplayById,
    ReadOnlyHierarchicalMap<String, ServiceJourney> serviceJourneyById,
    ReadOnlyHierarchicalMapById<ServiceLink> serviceLinkById,
    ReadOnlyHierarchicalMapById<FlexibleLine> flexibleLineById,
    ReadOnlyHierarchicalMapById<OperatingDay> operatingDayById,
    ReadOnlyHierarchicalMapById<DatedServiceJourney> datedServiceJourneyById,
    Multimap<String, DatedServiceJourney> datedServiceJourneysBySJId,
    Map<String, FeedScopedId> serviceIds,
    DeduplicatorService deduplicator,
    double maxStopToShapeSnapDistance,
    double transitShapeSimplificationToleranceMeters
  ) {
    this.issueStore = issueStore;
    this.idFactory = idFactory;
    this.routeById = routeById;
    this.otpRouteById = otpRouteById;
    this.operatingDayById = operatingDayById;
    this.datedServiceJourneysBySJId = datedServiceJourneysBySJId;
    this.tripMapper = new TripMapper(
      idFactory,
      issueStore,
      operatorById,
      otpRouteById,
      routeById,
      journeyPatternById,
      serviceIds,
      datedServiceJourneysBySJId,
      operatingDayById
    );
    this.stopTimesMapper = new StopTimesMapper(
      issueStore,
      idFactory,
      stopById,
      stationsById,
      areaStopById,
      groupStopById,
      destinationDisplayById,
      stopPlaceByStopPointRef,
      quayIdByStopPointRef,
      flexibleStopPlaceIdByStopPointRef,
      flexibleLineById,
      routeById
    );
    this.serviceLinkMapper = new ServiceLinkMapper(
      idFactory,
      serviceLinkById,
      quayIdByStopPointRef,
      stopById,
      issueStore,
      maxStopToShapeSnapDistance,
      transitShapeSimplificationToleranceMeters
    );
    this.deduplicator = deduplicator;

    this.datedServiceJourneyById = datedServiceJourneyById;
    this.serviceJourneyById = serviceJourneyById;
    // Index service journey by pattern id
    for (ServiceJourney sj : serviceJourneyById.localValues()) {
      this.serviceJourneysByPatternId.put(sj.getJourneyPatternRef().getValue().getRef(), sj);
    }
  }

  Optional<TripPatternMapperResult> mapTripPattern(JourneyPattern_VersionStructure journeyPattern) {
    Collection<ServiceJourney> serviceJourneys = serviceJourneysByPatternId.get(
      journeyPattern.getId()
    );

    if (serviceJourneys.isEmpty()) {
      issueStore.add(
        "ServiceJourneyPatternIsEmpty",
        "ServiceJourneyPattern %s does not contain any serviceJourneys.",
        journeyPattern.getId()
      );
      return Optional.empty();
    }

    List<Trip> trips = new ArrayList<>(serviceJourneys.size());
    ArrayListMultimap<String, String> scheduledStopPointsIndex = ArrayListMultimap.create();
    HashMap<Trip, List<StopTime>> tripStopTimes = HashMap.newHashMap(serviceJourneys.size());
    Map<String, StopTime> stopTimeByNetexId = new HashMap<>();
    ArrayList<TripOnServiceDate> tripOnServiceDates = new ArrayList<>(serviceJourneys.size());

    for (ServiceJourney serviceJourney : serviceJourneys) {
      Trip trip = mapTrip(journeyPattern, serviceJourney);

      // Unable to map ServiceJourney, problem logged by the mapper above
      if (trip == null) {
        continue;
      }

      // Add the dated service journey to the model for this trip [if it exists]
      tripOnServiceDates.addAll(mapDatedServiceJourney(journeyPattern, serviceJourney, trip));

      StopTimesMapperResult stopTimes = stopTimesMapper.mapToStopTimes(
        journeyPattern,
        trip,
        serviceJourney.getPassingTimes().getTimetabledPassingTime(),
        serviceJourney
      );

      // Unable to map StopTimes, problem logged by the mapper above
      if (stopTimes == null) {
        continue;
      }

      scheduledStopPointsIndex.putAll(serviceJourney.getId(), stopTimes.scheduledStopPointIds);
      tripStopTimes.put(trip, stopTimes.stopTimes);
      stopTimeByNetexId.putAll(stopTimes.stopTimeByNetexId);

      trips.add(trip);
    }

    // No trips successfully mapped
    if (trips.isEmpty()) {
      return Optional.empty();
    }

    // Create StopPattern from any trip (since they are part of the same JourneyPattern)
    StopPattern stopPattern = deduplicator.deduplicateObject(
      StopPattern.class,
      new StopPattern(tripStopTimes.get(trips.get(0)))
    );

    var tripPatternModes = new HashSet<TransitMode>();
    var tripPatternSubmodes = new HashSet<SubMode>();
    for (Trip trip : trips) {
      tripPatternModes.add(trip.getMode());
      tripPatternSubmodes.add(trip.getNetexSubMode());
    }

    boolean hasMultipleModes = tripPatternModes.size() > 1;
    if (hasMultipleModes) {
      issueStore.add(
        "ServiceJourneyPatternHasMultipleModes",
        "ServiceJourneyPattern %s contains multiple modes: %s",
        journeyPattern.getId(),
        tripPatternModes.stream().map(Enum::name).collect(Collectors.joining(", "))
      );
    }

    boolean hasMultipleSubmodes = tripPatternSubmodes.size() > 1;
    if (hasMultipleSubmodes) {
      issueStore.add(
        "ServiceJourneyPatternHasMultipleSubModes",
        "ServiceJourneyPattern %s contains multiple sub-modes: %s",
        journeyPattern.getId(),
        tripPatternSubmodes.stream().map(SubMode::name).collect(Collectors.joining(", "))
      );
    }

    var tripPattern = TripPattern.of(idFactory.createId(journeyPattern.getId()))
      .withRoute(lookupRoute(journeyPattern))
      .withStopPattern(stopPattern)
      .withMode(trips.get(0).getMode())
      .withNetexSubmode(trips.get(0).getNetexSubMode())
      .withContainsMultipleModes(hasMultipleModes || hasMultipleSubmodes)
      .withName(
        journeyPattern.getName() == null
          ? ""
          : MultilingualStringMapper.getStringValue(journeyPattern.getName())
      )
      .withScheduledTimeTableBuilder(builder ->
        builder.addAllTripTimes(createTripTimes(trips, tripStopTimes))
      )
      .build();

    var tripPatternShape = TripShapeFactory.fromLineStrings(
      serviceLinkMapper.getGeometriesByJourneyPattern(journeyPattern, stopPattern),
      deduplicator
    );

    return Optional.of(
      new TripPatternMapperResult(
        tripPattern,
        tripPatternShape,
        scheduledStopPointsIndex,
        tripStopTimes,
        stopTimeByNetexId,
        tripOnServiceDates
      )
    );
  }

  private ArrayList<TripOnServiceDate> mapDatedServiceJourney(
    JourneyPattern_VersionStructure journeyPattern,
    ServiceJourney serviceJourney,
    Trip trip
  ) {
    var tripsOnServiceDates = new ArrayList<TripOnServiceDate>();
    if (datedServiceJourneysBySJId.containsKey(serviceJourney.getId())) {
      for (DatedServiceJourney datedServiceJourney : datedServiceJourneysBySJId.get(
        serviceJourney.getId()
      )) {
        tripsOnServiceDates.add(mapDatedServiceJourney(journeyPattern, trip, datedServiceJourney));
      }
    }
    return tripsOnServiceDates;
  }

  private TripOnServiceDate mapDatedServiceJourney(
    JourneyPattern_VersionStructure journeyPattern,
    Trip trip,
    DatedServiceJourney datedServiceJourney
  ) {
    var opDay = operatingDayById.lookup(datedServiceJourney.getOperatingDayRef().getRef());

    if (opDay == null) {
      return null;
    }

    var serviceDate = opDay.getCalendarDate();
    var id = idFactory.createId(datedServiceJourney.getId());
    var alteration = TripServiceAlterationMapper.mapAlteration(
      datedServiceJourney.getServiceAlteration()
    );

    List<TripOnServiceDate> replacementFor;
    if (datedServiceJourney.getReplacedJourneys() != null) {
      replacementFor = datedServiceJourney
        .getReplacedJourneys()
        .getDatedVehicleJourneyRefOrNormalDatedVehicleJourneyRef()
        .stream()
        .map(JAXBElement::getValue)
        .map(VehicleJourneyRefStructure::getRef)
        .map(datedServiceJourneyById::lookup)
        .filter(Objects::nonNull)
        .map(replacement -> {
          if (datedServiceJourney.equals(replacement)) {
            issueStore.add(
              "InvalidDatedServiceJourneyRef",
              "DatedServiceJourney %s has reference to itself, skipping",
              datedServiceJourney.getId()
            );
            return null;
          }
          String serviceJourneyRef = replacement.getJourneyRef().getValue().getRef();
          ServiceJourney serviceJourney = serviceJourneyById.lookup(serviceJourneyRef);
          if (serviceJourney == null) {
            issueStore.add(
              "InvalidDatedServiceJourneyRef",
              "DatedServiceJourney %s has reference to %s, which is not found, skipping",
              datedServiceJourney.getId(),
              serviceJourneyRef
            );
            return null;
          }
          return mapDatedServiceJourney(
            journeyPattern,
            mapTrip(journeyPattern, serviceJourney),
            replacement
          );
        })
        .filter(Objects::nonNull)
        .toList();
    } else {
      replacementFor = List.of();
    }

    var vehicleAssignment = VehicleAssignment.ofNullable(
      null,
      VehicleTypeRefMapper.mapVehicleTypeRef(datedServiceJourney.getVehicleTypeRef())
    );

    return TripOnServiceDate.of(id)
      .withTrip(trip)
      .withServiceDate(serviceDate)
      .withTripAlteration(alteration)
      .withReplacementFor(replacementFor)
      .withVehicleAssignment(vehicleAssignment)
      .build();
  }

  private org.opentripplanner.transit.model.network.Route lookupRoute(
    JourneyPattern_VersionStructure journeyPattern
  ) {
    String lineId = null;
    if (journeyPattern.getRouteRef() != null) {
      Route route = routeById.lookup(journeyPattern.getRouteRef().getRef());
      lineId = route.getLineRef().getValue().getRef();
    } else {
      RouteView routeView = journeyPattern.getRouteView();
      lineId = routeView.getLineRef().getValue().getRef();
    }
    return otpRouteById.get(idFactory.createId(lineId));
  }

  private List<TripTimes<?>> createTripTimes(
    List<Trip> trips,
    Map<Trip, List<StopTime>> tripStopTimes
  ) {
    var tripTimesResult = new ArrayList<TripTimes<?>>();
    for (Trip trip : trips) {
      List<StopTime> stopTimes = tripStopTimes.get(trip);
      if (stopTimes.isEmpty()) {
        issueStore.add(
          "TripWithoutTripTimes",
          "Trip %s does not contain any trip times.",
          trip.getId()
        );
      } else {
        try {
          var tripTimes = TripTimesFactory.tripTimes(trip, stopTimes, deduplicator);
          tripTimesResult.add(tripTimes);
        } catch (DataValidationException e) {
          issueStore.add(e.error());
        }
      }
    }
    return tripTimesResult;
  }

  private Trip mapTrip(
    JourneyPattern_VersionStructure journeyPattern,
    ServiceJourney serviceJourney
  ) {
    return deduplicator.deduplicateObject(
      Trip.class,
      tripMapper.mapServiceJourney(serviceJourney, () ->
        findTripHeadsign(journeyPattern, serviceJourney)
      )
    );
  }

  private String findTripHeadsign(
    JourneyPattern_VersionStructure journeyPattern,
    ServiceJourney serviceJourney
  ) {
    var times = serviceJourney.getPassingTimes().getTimetabledPassingTime();
    if (times == null || times.isEmpty()) {
      return HEADSIGN_EMPTY;
    }
    String headsign = stopTimesMapper.findTripHeadsign(journeyPattern, times.get(0));
    return headsign == null ? HEADSIGN_EMPTY : headsign;
  }
}
