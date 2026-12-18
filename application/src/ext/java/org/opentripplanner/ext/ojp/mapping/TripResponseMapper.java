package org.opentripplanner.ext.ojp.mapping;

import static org.opentripplanner.ext.ojp.mapping.JaxbElementMapper.jaxbElement;
import static org.opentripplanner.ext.ojp.mapping.TextMapper.internationalText;
import static org.opentripplanner.ext.ojp.mapping.TripResponseMapper.OptionalFeature.LEG_PROJECTIONS;

import jakarta.xml.bind.JAXBElement;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.locationtech.jts.geom.LineString;
import org.opentripplanner.api.model.transit.FeedScopedIdMapper;
import org.opentripplanner.model.plan.Itinerary;
import org.opentripplanner.model.plan.Leg;
import org.opentripplanner.model.plan.Place;
import org.opentripplanner.model.plan.leg.LegCallTime;
import org.opentripplanner.model.plan.leg.ScheduledTransitLeg;
import org.opentripplanner.model.plan.leg.StopArrival;
import org.opentripplanner.model.plan.leg.StreetLeg;
import org.opentripplanner.ojp.schema.ojp.ContinuousLegStructure;
import org.opentripplanner.ojp.schema.ojp.ContinuousServiceStructure;
import org.opentripplanner.ojp.schema.ojp.LegAlightStructure;
import org.opentripplanner.ojp.schema.ojp.LegBoardStructure;
import org.opentripplanner.ojp.schema.ojp.LegIntermediateStructure;
import org.opentripplanner.ojp.schema.ojp.LegStructure;
import org.opentripplanner.ojp.schema.ojp.LegTrackStructure;
import org.opentripplanner.ojp.schema.ojp.LinearShapeStructure;
import org.opentripplanner.ojp.schema.ojp.OJP;
import org.opentripplanner.ojp.schema.ojp.OJPResponseStructure;
import org.opentripplanner.ojp.schema.ojp.OJPTripDeliveryStructure;
import org.opentripplanner.ojp.schema.ojp.PersonalModesOfOperationEnumeration;
import org.opentripplanner.ojp.schema.ojp.PlaceRefStructure;
import org.opentripplanner.ojp.schema.ojp.ServiceArrivalStructure;
import org.opentripplanner.ojp.schema.ojp.ServiceDepartureStructure;
import org.opentripplanner.ojp.schema.ojp.TimedLegStructure;
import org.opentripplanner.ojp.schema.ojp.TrackSectionStructure;
import org.opentripplanner.ojp.schema.ojp.TripResultStructure;
import org.opentripplanner.ojp.schema.ojp.TripStructure;
import org.opentripplanner.ojp.schema.siri.LocationStructure;
import org.opentripplanner.ojp.time.XmlDateTime;
import org.opentripplanner.routing.api.response.RoutingResponse;

public class TripResponseMapper {

  public static final String TRIP_RESPONSE_CONTEXT = "TripResponseContext";

  public enum OptionalFeature {
    INTERMEDIATE_STOPS,
    LEG_PROJECTIONS,
    TURN_RESTRICTIONS,
  }

  private final StopRefMapper stopPointRefMapper;
  private final Set<OptionalFeature> optionalFeatures;
  private final TripResponseContextMapper contextMapper;
  private final DatedJourneyMapper journeyMapper;

  public TripResponseMapper(FeedScopedIdMapper idMapper, Set<OptionalFeature> optionalFeatures) {
    this.stopPointRefMapper = new StopRefMapper(idMapper);
    this.optionalFeatures = optionalFeatures;
    this.contextMapper = new TripResponseContextMapper(
      stopPointRefMapper,
      new OperatorMapper(idMapper)
    );
    this.journeyMapper = new DatedJourneyMapper(idMapper);
  }

  public OJP mapTripPlan(RoutingResponse otpResponse, ZonedDateTime timestamp) {
    List<JAXBElement<?>> tripResults = otpResponse
      .getTripPlan()
      .itineraries.stream()
      .map(this::mapItinerary)
      .map(JaxbElementMapper::jaxbElement)
      .collect(Collectors.toList());

    var context = jaxbElement(contextMapper.map(otpResponse.getTripPlan()), TRIP_RESPONSE_CONTEXT);
    var tripDelivery = new OJPTripDeliveryStructure()
      .withResponseTimestamp(XmlDateTime.truncatedToMillis(timestamp))
      .withRest(context)
      .withRest(tripResults);

    var serviceDelivery = ServiceDeliveryMapper.serviceDelivery(
      timestamp
    ).withAbstractFunctionalServiceDelivery(jaxbElement(tripDelivery));

    return new OJP()
      .withVersion("2.0")
      .withOJPResponse(new OJPResponseStructure().withServiceDelivery(serviceDelivery));
  }

  private TripResultStructure mapItinerary(Itinerary itinerary) {
    return new TripResultStructure()
      .withId(tripId(itinerary))
      .withTrip(
        new TripStructure()
          .withId(tripId(itinerary))
          .withDuration(Duration.between(itinerary.startTime(), itinerary.endTime()))
          .withTransfers(itinerary.numberOfTransfers())
          .withStartTime(new XmlDateTime(itinerary.startTime()))
          .withEndTime(new XmlDateTime(itinerary.endTime()))
          .withLeg(mapLegs(itinerary))
      );
  }

  private List<LegStructure> mapLegs(Itinerary itinerary) {
    var legs = new ArrayList<LegStructure>();
    for (int i = 0; i < itinerary.legs().size(); i++) {
      var leg = itinerary.legs().get(i);
      legs.add(mapLeg(i, leg));
    }
    return legs;
  }

  private LegStructure mapLeg(int index, Leg leg) {
    return switch (leg) {
      case ScheduledTransitLeg tl -> mapTransitLeg(index, tl);
      case StreetLeg sl -> mapStreetLeg(index, sl);
      default -> throw new IllegalStateException(
        "Unexpected leg type : " + leg.getClass().getSimpleName()
      );
    };
  }

  private LegStructure mapStreetLeg(int index, StreetLeg sl) {
    var cl = new ContinuousLegStructure()
      .withLegStart(placeRef(sl.from()))
      .withLegEnd(placeRef(sl.to()))
      .withTimeWindowStart(new XmlDateTime(sl.startTime()))
      .withTimeWindowEnd(new XmlDateTime(sl.endTime()))
      .withDuration(sl.duration())
      .withLength((int) sl.distanceMeters())
      .withService(mapContinuousService(sl));

    if (optionalFeatures.contains(OptionalFeature.TURN_RESTRICTIONS)) {
      cl.withPathGuidance(PathGuidanceMapper.map(sl));
    }

    if (optionalFeatures.contains(LEG_PROJECTIONS)) {
      cl.withLegTrack(mapLegTrack(sl));
    }
    return baseLeg(index, sl).withContinuousLeg(cl);
  }

  private static ContinuousServiceStructure mapContinuousService(StreetLeg sl) {
    return new ContinuousServiceStructure()
      .withPersonalModeOfOperation(PersonalModesOfOperationEnumeration.OWN)
      .withPersonalMode(PersonalModeMapper.mapToOjp(sl.getMode()));
  }

  private LegStructure mapTransitLeg(int index, ScheduledTransitLeg tl) {
    var scheduledDeparture = new XmlDateTime(tl.start().scheduledTime());
    var realtimeDeparture = estimatedTime(tl.start());
    var scheduledArrival = new XmlDateTime(tl.end().scheduledTime());
    var realtimeArrival = estimatedTime(tl.end());

    var timedLeg = new TimedLegStructure()
      .withLegBoard(
        new LegBoardStructure()
          .withStopPointRef(stopPointRefMapper.stopPointRef(tl.from().stop))
          .withStopPointName(internationalText(tl.from().stop.getName()))
          .withServiceDeparture(
            new ServiceDepartureStructure()
              .withTimetabledTime(scheduledDeparture)
              .withEstimatedTime(realtimeDeparture)
          )
      )
      .withLegAlight(
        new LegAlightStructure()
          .withStopPointRef(stopPointRefMapper.stopPointRef(tl.to().stop))
          .withStopPointName(internationalText(tl.to().stop.getName()))
          .withServiceArrival(
            new ServiceArrivalStructure()
              .withTimetabledTime(scheduledArrival)
              .withEstimatedTime(realtimeArrival)
          )
      )
      .withService(journeyMapper.datedJourney(tl.trip(), tl.tripPattern(), tl.serviceDate()));
    if (optionalFeatures.contains(OptionalFeature.INTERMEDIATE_STOPS)) {
      timedLeg.withLegIntermediate(mapIntermediateStops(tl.listIntermediateStops()));
    }
    if (optionalFeatures.contains(LEG_PROJECTIONS)) {
      timedLeg.withLegTrack(mapLegTrack(tl));
    }
    return baseLeg(index, tl).withTimedLeg(timedLeg);
  }

  @Nullable
  private LegTrackStructure mapLegTrack(Leg tl) {
    var geometry = tl.legGeometry();
    if (geometry == null) {
      return null;
    }
    final var shape = mapShape(geometry);
    return new LegTrackStructure().withTrackSection(
      new TrackSectionStructure().withDuration(tl.duration()).withLinkProjection(shape)
    );
  }

  private static LinearShapeStructure mapShape(LineString lineString) {
    var shape = new LinearShapeStructure();
    var seq = lineString.getCoordinateSequence();
    for (int index = 0; index < seq.size(); index++) {
      shape
        .getPosition()
        .add(new LocationStructure().withLatitude(seq.getY(index)).withLongitude(seq.getX(index)));
    }
    return shape;
  }

  private List<LegIntermediateStructure> mapIntermediateStops(List<StopArrival> sas) {
    return sas
      .stream()
      .map(sa ->
        new LegIntermediateStructure()
          .withStopPointRef(stopPointRefMapper.stopPointRef(sa.place.stop))
          .withStopPointName(internationalText(sa.place.stop.getName()))
          .withServiceArrival(
            new ServiceArrivalStructure().withTimetabledTime(
              new XmlDateTime(sa.arrival.scheduledTime())
            )
          )
          .withServiceDeparture(
            new ServiceDepartureStructure().withTimetabledTime(
              new XmlDateTime(sa.departure.scheduledTime())
            )
          )
      )
      .toList();
  }

  private PlaceRefStructure placeRef(Place place) {
    var ref = new PlaceRefStructure().withName(internationalText(place.name));
    if (place.stop != null) {
      return ref.withStopPointRef(stopPointRefMapper.stopPointRef(place.stop));
    } else {
      return ref.withGeoPosition(LocationMapper.map(place.coordinate));
    }
  }

  @Nullable
  private static XmlDateTime estimatedTime(@Nullable LegCallTime time) {
    if (time.estimated() == null) {
      return null;
    } else {
      return new XmlDateTime(time.estimated().time());
    }
  }

  private static String tripId(Itinerary itinerary) {
    String buf = itinerary.startTime().toString() + itinerary.endTime().toString();
    return UUID.nameUUIDFromBytes(buf.getBytes(StandardCharsets.UTF_8)).toString();
  }

  private static LegStructure baseLeg(int index, Leg leg) {
    return new LegStructure().withDuration(leg.duration()).withId(String.valueOf(index));
  }
}
