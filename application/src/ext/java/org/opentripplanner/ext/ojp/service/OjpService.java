package org.opentripplanner.ext.ojp.service;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import org.opentripplanner.api.model.transit.FeedScopedIdMapper;
import org.opentripplanner.ext.ojp.mapping.RouteRequestMapper;
import org.opentripplanner.ext.ojp.mapping.StopEventLocationMapper;
import org.opentripplanner.ext.ojp.mapping.StopEventParamsMapper;
import org.opentripplanner.ext.ojp.mapping.StopEventResponseMapper;
import org.opentripplanner.ext.ojp.mapping.TripResponseMapper;
import org.opentripplanner.ojp.schema.ojp.OJP;
import org.opentripplanner.ojp.schema.ojp.OJPStopEventRequestStructure;
import org.opentripplanner.ojp.schema.ojp.OJPTripRequestStructure;
import org.opentripplanner.routing.api.RoutingService;
import org.opentripplanner.routing.api.request.RouteRequest;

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
    var locationMapper = new StopEventLocationMapper(idMapper);
    var stopId = locationMapper.stopId(ser);
    var coordinate = locationMapper.coordinate(ser);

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
}
