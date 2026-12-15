package org.opentripplanner.routing.via.service;

import jakarta.inject.Inject;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.opentripplanner.place.NearbyStopFinder;
import org.opentripplanner.place.api.NearbyStop;
import org.opentripplanner.place.nearbystopfinder.StraightLineNearbyStopFinder;
import org.opentripplanner.place.nearbystopfinder.StreetNearbyStopFinder;
import org.opentripplanner.routing.api.request.RouteRequest;
import org.opentripplanner.routing.via.ViaCoordinateTransferFactory;
import org.opentripplanner.routing.via.model.ViaCoordinateTransfer;
import org.opentripplanner.street.geometry.WgsCoordinate;
import org.opentripplanner.street.graph.Graph;
import org.opentripplanner.street.model.vertex.Vertex;
import org.opentripplanner.transit.service.TransitService;

public class DefaultViaCoordinateTransferFactory implements ViaCoordinateTransferFactory {

  private final Graph graph;
  private final TransitService transitService;
  private final Duration radiusAsDuration;

  @Inject
  public DefaultViaCoordinateTransferFactory(
    Graph graph,
    TransitService transitService,
    Duration radiusAsDuration
  ) {
    this.graph = graph;
    this.transitService = transitService;

    // We divide the regular transfer radius by two, since we have two "transfers" after each
    // other here. This reduces the number of possible transfers to one fourth. The radius should
    // probably have its own configuration setting. There are no algorithmic reasons for using
    // the transfer radius here, any value can be used.
    this.radiusAsDuration = radiusAsDuration.dividedBy(2);
  }

  @Override
  public List<ViaCoordinateTransfer> createViaTransfers(
    RouteRequest request,
    Vertex location,
    WgsCoordinate coordinate
  ) {
    var nearbyStopFinder = createNearbyStopFinder();

    var toStops = findNearbyStops(nearbyStopFinder, location, request, false);
    var fromStops = findNearbyStops(nearbyStopFinder, location, request, true);

    var transfers = new ArrayList<ViaCoordinateTransfer>();

    for (NearbyStop from : fromStops) {
      for (NearbyStop to : toStops) {
        transfers.add(
          new ViaCoordinateTransfer(
            coordinate,
            transitService.getStopLocation(from.stopId()).getIndex(),
            transitService.getStopLocation(to.stopId()).getIndex(),
            from.toSerializablePath(),
            to.toSerializablePath(),
            (int) (from.duration().toSeconds() + to.duration().toSeconds()),
            from.arrival().generalizedCost().plus(to.arrival().generalizedCost()).toCentiSeconds() /
              100.0
          )
        );
      }
    }
    return transfers;
  }

  /**
   * Factory method for creating a NearbyStopFinder. The linker will use streets if they are
   * available, or straight-line distance otherwise.
   */
  private NearbyStopFinder createNearbyStopFinder() {
    if (!graph.hasStreets) {
      return new StraightLineNearbyStopFinder(transitService::findRegularStopsByBoundingBox);
    } else {
      return StreetNearbyStopFinder.of(null).build();
    }
  }

  /**
   * Find the nearest stops allowed for transfers.
   */
  private List<NearbyStop> findNearbyStops(
    NearbyStopFinder finder,
    Vertex viaVertex,
    RouteRequest request,
    boolean reverseDirection
  ) {
    var transferMode = request.journey().transfer().mode();
    var r = finder.findNearbyStops(
      viaVertex,
      request,
      transferMode,
      reverseDirection,
      radiusAsDuration,
      0
    );
    return r
      .stream()
      .filter(it -> !transitService.getStopLocation(it.stopId()).transfersNotAllowed())
      .toList();
  }
}
