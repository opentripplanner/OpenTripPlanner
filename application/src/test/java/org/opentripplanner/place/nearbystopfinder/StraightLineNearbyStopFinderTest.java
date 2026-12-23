package org.opentripplanner.place.nearbystopfinder;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.locationtech.jts.geom.Coordinate;
import org.opentripplanner.TestOtpModel;
import org.opentripplanner.core.model.basic.Cost;
import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.model.GenericLocation;
import org.opentripplanner.place.api.NearbyStop;
import org.opentripplanner.routing.algorithm.GraphRoutingTest;
import org.opentripplanner.routing.api.request.RouteRequest;
import org.opentripplanner.street.api.path.SerializableStreetPath;
import org.opentripplanner.street.api.path.VertexArrival;
import org.opentripplanner.street.model.StreetMode;
import org.opentripplanner.street.model.vertex.TransitStopVertex;
import org.opentripplanner.transit.service.SiteRepository;

class StraightLineNearbyStopFinderTest extends GraphRoutingTest {

  private static final Instant TIME = Instant.parse("2026-12-23T12:00:00Z");

  private SiteRepository siteRepository;

  private TransitStopVertex S1;
  private TransitStopVertex S2;
  private TransitStopVertex S3;

  @BeforeEach
  protected void setUp() throws Exception {
    TestOtpModel model = modelOf(
      new Builder() {
        @Override
        public void build() {
          S1 = stop("S1", 47.500, 19);
          S2 = stop("S2", 47.510, 19);
          S3 = stop("S3", 47.520, 19);
        }
      }
    );
    siteRepository = model.transitRepository().getSiteRepository();
  }

  @Test
  void findNearbyStops() {
    var subject = new StraightLineNearbyStopFinder(siteRepository::findRegularStops);
    var coordinate = new Coordinate(19.000, 47.500);
    assertEquals(List.of(S1.getId()), stopIds(subject.findNearbyStops(coordinate, 100)));

    var stops = subject.findNearbyStops(coordinate, 2000);
    assertEquals(List.of(S1.getId(), S2.getId()), stopIds(stops));
    assertEquals(0, stops.getFirst().distance());
    assertEquals(1112, stops.getLast().distance());
  }

  @Test
  void arrivalStartsAtTheOriginAtTheTimeOfTheRequest() {
    var arrival = arrivalAtS2(false);

    // 1112 m at 1.35 m/s
    assertEquals(Duration.ofSeconds(824), arrival.duration());
    assertEquals(Cost.costOfSeconds((1112 / 1.35) * 2.0), arrival.generalizedCost());
    assertEquals(1112, arrival.traversalDistance());
    assertEquals(TIME, arrival.startTime());
    assertEquals(SerializableStreetPath.straightLine(1112), arrival.toSerializable());
    assertEquals(
      List.of(S1.getCoordinate(), S2.getCoordinate()),
      List.of(arrival.toPath().geometry().getCoordinates())
    );
  }

  @Test
  void arrivalEndsAtTheOriginAtTheTimeOfTheRequestInReverseDirection() {
    var arrival = arrivalAtS2(true);

    assertEquals(TIME, arrival.endTime());
    assertEquals(TIME.minusSeconds(824), arrival.startTime());
    assertEquals(
      List.of(S2.getCoordinate(), S1.getCoordinate()),
      List.of(arrival.toPath().geometry().getCoordinates())
    );
  }

  @Test
  void findNearbyStopsWithMaxStopCount() {
    var subject = new StraightLineNearbyStopFinder(siteRepository::findRegularStops);

    var limitedStops = subject.findNearbyStops(
      S1,
      RouteRequest.defaultValue(),
      StreetMode.WALK,
      false,
      Duration.ofSeconds(3000),
      2
    );
    assertEquals(List.of(S1.getId(), S2.getId()), stopIds(limitedStops));

    var unlimitedStops = subject.findNearbyStops(
      S1,
      RouteRequest.defaultValue(),
      StreetMode.WALK,
      false,
      Duration.ofSeconds(3000),
      0
    );
    assertEquals(3, unlimitedStops.size());
  }

  private VertexArrival arrivalAtS2(boolean reverseDirection) {
    var request = RouteRequest.of()
      .withFrom(GenericLocation.fromCoordinate(47.5, 19))
      .withTo(GenericLocation.fromCoordinate(47.52, 19))
      .withDateTime(TIME)
      .buildRequest();
    return new StraightLineNearbyStopFinder(siteRepository::findRegularStops)
      .findNearbyStops(S1, request, StreetMode.WALK, reverseDirection, Duration.ofSeconds(3000), 2)
      .getLast()
      .arrival();
  }

  private static List<FeedScopedId> stopIds(List<NearbyStop> stops) {
    return stops.stream().map(NearbyStop::stopId).toList();
  }
}
