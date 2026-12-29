package org.opentripplanner.street.integration;

import static com.google.common.truth.Truth.assertThat;
import static org.opentripplanner.core.model.basic.Cost.costOfSeconds;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.opentripplanner.service.vehiclerental.GeofencingZoneService;
import org.opentripplanner.service.vehiclerental.model.TestFreeFloatingRentalVehicleBuilder;
import org.opentripplanner.service.vehiclerental.model.VehicleRentalStation;
import org.opentripplanner.service.vehiclerental.street.VehicleRentalEdge;
import org.opentripplanner.service.vehiclerental.street.VehicleRentalPlaceVertex;
import org.opentripplanner.street.api.path.StreetLeg;
import org.opentripplanner.street.api.path.StreetPath;
import org.opentripplanner.street.api.request.RentalPeriod;
import org.opentripplanner.street.api.request.StreetSearchRequest;
import org.opentripplanner.street.api.search.DirectStreetSearchRequest;
import org.opentripplanner.street.api.search.StreetVia;
import org.opentripplanner.street.model.RentalFormFactor;
import org.opentripplanner.street.model.StreetMode;
import org.opentripplanner.street.model.StreetTraversalPermission;
import org.opentripplanner.street.model.vertex.IntersectionVertex;
import org.opentripplanner.street.model.vertex.Vertex;
import org.opentripplanner.street.search.TraverseMode;
import org.opentripplanner.street.search.direct.DefaultDirectStreetSearch;
import org.opentripplanner.street.service.StreetLimitationParametersService;
import org.opentripplanner.street.service.streetdetails.NoopStreetDetailsService;

/// Rental vehicles in a [DefaultDirectStreetSearch] with via locations.
class DirectStreetSearchRentalTest extends GraphRoutingTest {

  private static final Instant TIME = Instant.parse("2026-05-12T20:30:00Z");
  private static final Duration MAX_DURATION = Duration.ofMinutes(20);

  private final DefaultDirectStreetSearch subject = new DefaultDirectStreetSearch(
    StreetLimitationParametersService.DEFAULT,
    GeofencingZoneService.EMPTY,
    () -> {}
  );

  /// The bike rented at a station which lets it be kept at the destination is ridden to the
  /// destination, if there are no via locations.
  @Test
  void rentedBikeIsKeptAtTheDestination() {
    var graph = new BikeStationGraph();

    var path = subject.findPath(bikeRentalRequest(graph.from, List.of(), graph.via)).orElseThrow();

    assertThat(path.arrivesWithRentedVehicleFromStation()).isTrue();
  }

  /// A rented bike can't be kept while visiting a via location. There is nowhere to return it
  /// before the via location, so the way there is walked instead.
  @Test
  void rentedBikeIsNotKeptAtAVia() {
    var graph = new BikeStationGraph();
    var vias = List.of(new StreetVia(Set.of(graph.via), Duration.ZERO));

    var path = subject.findPath(bikeRentalRequest(graph.from, vias, graph.to)).orElseThrow();

    var legsToTheVia = legs(path)
      .stream()
      .filter(leg -> leg.to().vertex().equals(graph.via));
    assertThat(legsToTheVia.map(StreetLeg::rentedVehicle)).containsExactly(false);
  }

  /// An arriveBy search ends the rental at the first via location, long before the destination is
  /// reached, so the vehicle only has to be available until then.
  @Test
  void rentalPeriodEndsAtTheFirstVia() {
    var graph = new FloatingCarGraph();

    var path = subject.findPath(carRentalRequest(graph)).orElseThrow();

    assertThat(rentedCarLegs(path).map(leg -> leg.to().vertex())).containsExactly(graph.via);
  }

  private static DirectStreetSearchRequest bikeRentalRequest(
    Vertex from,
    List<StreetVia> vias,
    Vertex to
  ) {
    var request = StreetSearchRequest.of()
      .withStartTime(TIME)
      .withMode(StreetMode.BIKE_RENTAL)
      .withBike(bike ->
        bike.withRental(rental ->
          rental
            .withAllowArrivingInRentedVehicleAtDestination(true)
            .withArrivingInRentalVehicleAtDestinationCost(costOfSeconds(1))
        )
      )
      .build();
    return DirectStreetSearchRequest.of()
      .withRequest(request)
      .withFrom(Set.of(from))
      .withVias(vias)
      .withTo(Set.of(to))
      .withMaxDuration(MAX_DURATION)
      .build();
  }

  /// The traveler waits at the via location for 2 hours, so the rental ends about 2 hours before
  /// the arrival at the destination. The rental period is 1 hour.
  private static DirectStreetSearchRequest carRentalRequest(FloatingCarGraph graph) {
    var request = StreetSearchRequest.of()
      .withStartTime(TIME)
      .withArriveBy(true)
      .withMode(StreetMode.CAR_RENTAL)
      .withRentalPeriod(RentalPeriod.createFromLatestArrivalTime(TIME, Duration.ofHours(1)))
      .build();
    return DirectStreetSearchRequest.of()
      .withRequest(request)
      .withFrom(Set.of(graph.from))
      .withVias(List.of(new StreetVia(Set.of(graph.via), Duration.ofHours(2))))
      .withTo(Set.of(graph.to))
      .withMaxDuration(MAX_DURATION)
      .build();
  }

  private static Stream<StreetLeg> rentedCarLegs(StreetPath path) {
    return legs(path)
      .stream()
      .filter(leg -> leg.rentedVehicle() && leg.computeMode() == TraverseMode.CAR);
  }

  private static List<StreetLeg> legs(StreetPath path) {
    return path.computeLegs(0, new NoopStreetDetailsService());
  }

  /// A bike rental station which lets the bike be kept at the destination, next to the origin.
  ///
  ///   from -> station -> via -> to
  private static class BikeStationGraph extends Builder {

    private IntersectionVertex from;
    private IntersectionVertex via;
    private IntersectionVertex to;

    private BikeStationGraph() {
      build();
    }

    @Override
    public void build() {
      from = intersection("from", 47.5000, 19.0000);
      var station = intersection("station", 47.5003, 19.0000);
      via = intersection("via", 47.5087, 19.0000);
      to = intersection("to", 47.5090, 19.0000);

      var rentalStation = vehicleRentalStation("bikes", 47.5003, 19.0001);
      rentalStation.setStation(
        ((VehicleRentalStation) rentalStation.getStation())
          .copyOf()
          .withIsArrivingInRentalVehicleAtDestinationAllowed(true)
          .build()
      );
      biLink(station, rentalStation);

      street(from, station, 50, StreetTraversalPermission.PEDESTRIAN_AND_BICYCLE);
      street(station, via, 1000, StreetTraversalPermission.PEDESTRIAN_AND_BICYCLE);
      street(via, to, 50, StreetTraversalPermission.PEDESTRIAN_AND_BICYCLE);
    }
  }

  /// A free-floating rental car at the origin, a road to the via location which is much faster to
  /// drive than to walk, and a short walk to the destination. The car is available until 1 hour
  /// before the arrival at the destination.
  ///
  ///   from (car) -> via -> to
  private static class FloatingCarGraph extends Builder {

    private IntersectionVertex from;
    private IntersectionVertex via;
    private IntersectionVertex to;

    private FloatingCarGraph() {
      build();
    }

    @Override
    public void build() {
      from = intersection("from", 59.90, 10.70);
      via = intersection("via", 59.927, 10.70);
      to = intersection("to", 59.9271, 10.70);

      var car = new VehicleRentalPlaceVertex(
        TestFreeFloatingRentalVehicleBuilder.of()
          .withLatitude(59.90)
          .withLongitude(10.7001)
          .withVehicleCar()
          .withCurrentRangeMeters(100_000.0)
          .withAvailableUntil(TIME.minus(Duration.ofHours(1)))
          .build()
      );
      VehicleRentalEdge.createVehicleRentalEdge(car, RentalFormFactor.CAR);
      biLink(from, car);

      street(from, via, 3000, StreetTraversalPermission.ALL);
      street(via, to, 10, StreetTraversalPermission.ALL);
    }
  }
}
