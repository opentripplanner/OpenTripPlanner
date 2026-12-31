package org.opentripplanner.service.vehiclerental.street.geofencing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.opentripplanner.street.model.StreetModelFactory.intersectionVertex;
import static org.opentripplanner.street.model.StreetModelFactory.streetEdge;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.locationtech.jts.geom.Geometry;
import org.opentripplanner.service.vehiclerental.internal.DefaultVehicleRentalRepository;
import org.opentripplanner.service.vehiclerental.model.GeofencingZone;
import org.opentripplanner.service.vehiclerental.model.RentalVehicleType.PropulsionType;
import org.opentripplanner.service.vehiclerental.model.TestFreeFloatingRentalVehicleBuilder;
import org.opentripplanner.service.vehiclerental.model.TestGeofencingZoneBuilder;
import org.opentripplanner.service.vehiclerental.street.VehicleRentalPlaceVertex;
import org.opentripplanner.street.api.request.StreetSearchRequest;
import org.opentripplanner.street.geometry.GeometryUtils;
import org.opentripplanner.street.graph.Graph;
import org.opentripplanner.street.model.RentalFormFactor;
import org.opentripplanner.street.model.StreetMode;
import org.opentripplanner.street.model.edge.Edge;
import org.opentripplanner.street.search.state.StateEditor;

class MarkerlessPickupTest {

  private static final String NETWORK = TestFreeFloatingRentalVehicleBuilder.NETWORK_1;

  private final VehicleRentalPlaceVertex pickup = new VehicleRentalPlaceVertex(
    TestFreeFloatingRentalVehicleBuilder.of()
      .withVehicleScooter()
      .withLatitude(59.924)
      .withLongitude(10.704)
      .build()
  );
  private final Geometry rack = GeometryUtils.getGeometryFactory()
    .createPoint(pickup.getCoordinate())
    .buffer(0.00005, 1);
  private final GeofencingZone park = TestGeofencingZoneBuilder.of(NETWORK, "park")
    .withGeometry(
      GeometryUtils.getGeometryFactory().createPoint(pickup.getCoordinate()).buffer(0.002)
    )
    .asBusinessArea()
    .withPriority(2)
    .build();

  @Test
  void markerlessPickupCannotOverrideBansInsideThePark() {
    var slow = TestGeofencingZoneBuilder.of(NETWORK, "slow")
      .withGeometry(rack)
      .asBusinessArea()
      .withMaximumSpeedKph(5)
      .withPriority(0)
      .build();
    var mixed = TestGeofencingZoneBuilder.of(NETWORK, "mixed")
      .withGeometry(rack)
      .noDropOff()
      .withPriority(0)
      .build();

    checkRide(slow);
    checkRide(mixed);
  }

  private void checkRide(GeofencingZone starter) {
    var start = intersectionVertex(59.925, 10.704);
    var inside = intersectionVertex(59.9235, 10.704);
    var end = intersectionVertex(59.9234, 10.704);
    var entry = streetEdge(start, inside);
    var next = streetEdge(inside, end);
    // This separate edge marks the park boundary. The ride stays inside the park.
    var exit = streetEdge(intersectionVertex(59.9255, 10.704), intersectionVertex(59.927, 10.704));
    Set<Edge> edges = Set.of(entry, next, exit);
    var applier = new GeofencingZoneApplier(ignored -> edges, ignored -> edges, true);
    var restricted = TestGeofencingZoneBuilder.of(NETWORK, "restricted")
      .withGeometry(
        GeometryUtils.getGeometryFactory().createPoint(inside.getCoordinate()).buffer(0.0003)
      )
      .withDropOffBanned(true)
      .withTraversalBanned(true)
      .withPriority(1)
      .build();
    var zones = List.of(starter, restricted, park);
    var result = applier.applyGeofencingZones(zones);
    var indexed = result.zones();
    var graph = new Graph();
    graph.addVertex(start);
    graph.addVertex(inside);
    graph.addVertex(end);
    graph.setVehicleRentalGeofencingZones(NETWORK, indexed);
    var repository = new DefaultVehicleRentalRepository(graph);
    assertTrue(park.geometry().covers(restricted.geometry()));
    assertEquals(1, start.listGeofencingBoundaries().size());
    assertEquals(1, inside.listGeofencingBoundaries().size());
    var locations = repository.findZonesContaining(pickup.getCoordinate(), NETWORK);
    assertEquals(Set.of(park, starter), locations);
    assertTrue(locations.stream().anyMatch(starter::isEquivalentTo));

    GeofencingZoneApplier.preResolveVertexZones(List.of(pickup), repository, true);
    var initial = pickup.getInitialGeofencingZones();
    var request = StreetSearchRequest.of().withMode(StreetMode.SCOOTER_RENTAL).build();
    var editor = new StateEditor(start, request);
    editor.beginFloatingVehicleRenting(
      RentalFormFactor.SCOOTER,
      PropulsionType.ELECTRIC,
      NETWORK,
      false
    );
    editor.initializeGeofencingZones(initial);
    var entered = entry.traverse(editor.makeState());
    assertEquals(1, entered.length);
    assertTrue(entered[0].isRentingVehicle());
    assertTrue(
      entered[0].isTraversalBannedByCurrentZones(),
      "The markerless pickup zone masked the traversal ban inside the park"
    );
    assertTrue(entered[0].isDropOffBannedByCurrentZones());
    assertEquals(0, next.traverse(entered[0]).length);
    assertTrue(initial.contains(park));
    assertEquals(starter.hasRestriction(), initial.contains(starter));
    assertEquals(
      starter.hasRestriction(),
      GeofencingZone.resolveField(initial, NETWORK, GeofencingZone::dropOffBanned)
    );
  }

  @Test
  void updaterKeepsMarkerlessRestrictionsWhenBusinessAreaEnforcementIsDisabled() {
    var noDropOff = TestGeofencingZoneBuilder.of(NETWORK, "no-drop-off")
      .withGeometry(rack)
      .noDropOff()
      .build();
    var start = intersectionVertex(59.925, 10.704);
    Set<Edge> edges = Set.of(streetEdge(start, intersectionVertex(59.921, 10.704)));
    var applier = new GeofencingZoneApplier(ignored -> edges, ignored -> edges, false);
    var zones = List.of(noDropOff, park);
    var result = applier.applyGeofencingZones(zones);
    var indexed = result.zones();
    assertTrue(start.listGeofencingBoundaries().isEmpty());
    var repository = new DefaultVehicleRentalRepository();
    repository.setGeofencingZones(NETWORK, indexed);
    assertEquals(2, repository.findZonesContaining(pickup.getCoordinate(), NETWORK).size());
    GeofencingZoneApplier.preResolveVertexZones(List.of(pickup), repository, false);
    assertEquals(Set.of(noDropOff), pickup.getInitialGeofencingZones());
    assertFalse(
      GeofencingZone.resolveField(
        pickup.getInitialGeofencingZones(),
        NETWORK,
        GeofencingZone::traversalBanned
      )
    );
  }
}
