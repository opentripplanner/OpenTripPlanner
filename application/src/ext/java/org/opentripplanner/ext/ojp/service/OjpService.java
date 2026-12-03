package org.opentripplanner.ext.ojp.service;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Optional;
import org.opentripplanner.api.model.transit.FeedScopedIdMapper;
import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.ext.ojp.mapping.RouteRequestMapper;
import org.opentripplanner.ext.ojp.mapping.StopEventParamsMapper;
import org.opentripplanner.ext.ojp.mapping.StopEventResponseMapper;
import org.opentripplanner.ext.ojp.mapping.TripResponseMapper;
import org.opentripplanner.ojp.schema.ojp.OJP;
import org.opentripplanner.ojp.schema.ojp.OJPStopEventRequestStructure;
import org.opentripplanner.ojp.schema.ojp.OJPTripRequestStructure;
import org.opentripplanner.ojp.schema.ojp.PlaceContextStructure;
import org.opentripplanner.ojp.schema.ojp.PlaceRefStructure;
import org.opentripplanner.ojp.schema.ojp.StopPlaceRefStructure;
import org.opentripplanner.ojp.schema.siri.StopPointRefStructure;
import org.opentripplanner.routing.api.RoutingService;
import org.opentripplanner.routing.api.request.RouteRequest;
import org.opentripplanner.street.geometry.WgsCoordinate;

/**
 * Takes raw OJP requests, extracts information and forwards it to the underlying services.
 */
public class OjpService {

  private final CallAtStopService callAtStopService;
  private final RoutingService routingService;
  private final FeedScopedIdMapper idMapper;
  private final ZoneId zoneId;

  public OjpService(
    CallAtStopService callAtStopService,
    RoutingService routingService,
    FeedScopedIdMapper idMapper,
    ZoneId zoneId
  ) {
    this.callAtStopService = callAtStopService;
    this.routingService = routingService;
    this.idMapper = idMapper;
    this.zoneId = zoneId;
  }

  public OJP handleStopEventRequest(OJPStopEventRequestStructure ser) {
    var stopId = stopRef(ser);
    var coordinate = coordinate(ser);

    var seMapper = new StopEventParamsMapper(zoneId, idMapper);
    var params = seMapper.extractStopEventParams(ser);

    List<CallAtStop> callsAtStop = List.of();
    if (stopId.isPresent()) {
      callsAtStop = callAtStopService.findCallsAtStop(stopId.get(), params);
    } else if (coordinate.isPresent()) {
      callsAtStop = callAtStopService.findCallsAtStop(coordinate.get(), params);
    }

    var mapper = new StopEventResponseMapper(
      params.optionalFeatures(),
      zoneId,
      idMapper,
      callAtStopService::resolveLanguage
    );
    return mapper.mapCalls(callsAtStop, ZonedDateTime.now());
  }

  public OJP handleTripRequest(OJPTripRequestStructure tr, RouteRequest routeRequest) {
    var optionalFeatures = RouteRequestMapper.optionalFeatures(tr);
    var rr = new RouteRequestMapper(idMapper, routeRequest).map(tr);
    var tripPlan = routingService.route(rr);
    var mapper = new TripResponseMapper(idMapper, optionalFeatures);
    return mapper.mapTripPlan(tripPlan, ZonedDateTime.now());
  }

  private Optional<FeedScopedId> stopRef(OJPStopEventRequestStructure ser) {
    return stopPointRef(ser)
      .or(() -> stopPlaceRef(ser))
      .flatMap(idMapper::parse);
  }

  private static Optional<String> stopPointRef(OJPStopEventRequestStructure ser) {
    return placeRefStructure(ser)
      .map(PlaceRefStructure::getStopPointRef)
      .map(StopPointRefStructure::getValue);
  }

  private static Optional<String> stopPlaceRef(OJPStopEventRequestStructure ser) {
    return placeRefStructure(ser)
      .map(PlaceRefStructure::getStopPlaceRef)
      .map(StopPlaceRefStructure::getValue);
  }

  private Optional<WgsCoordinate> coordinate(OJPStopEventRequestStructure ser) {
    return placeRefStructure(ser)
      .map(PlaceRefStructure::getGeoPosition)
      .map(c -> new WgsCoordinate(c.getLatitude(), c.getLongitude()));
  }

  private static Optional<PlaceRefStructure> placeRefStructure(OJPStopEventRequestStructure ser) {
    return Optional.ofNullable(ser.getLocation()).map(PlaceContextStructure::getPlaceRef);
  }
}
