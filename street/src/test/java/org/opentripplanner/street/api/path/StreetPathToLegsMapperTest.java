package org.opentripplanner.street.api.path;

import static com.google.common.truth.Truth.assertThat;

import org.junit.jupiter.api.Test;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.LineString;
import org.locationtech.jts.geom.impl.PackedCoordinateSequence;
import org.opentripplanner.core.model.i18n.I18NString;
import org.opentripplanner.street.geometry.GeometryUtils;
import org.opentripplanner.street.model.StreetModelFactory;
import org.opentripplanner.street.model.edge.Edge;
import org.opentripplanner.street.model.edge.ExternalLegEdge;
import org.opentripplanner.street.model.edge.StreetElevationExtensionBuilder;
import org.opentripplanner.street.model.vertex.StreetVertex;
import org.opentripplanner.street.model.vertex.Vertex;
import org.opentripplanner.street.search.TraverseMode;
import org.opentripplanner.street.search.state.State;
import org.opentripplanner.street.search.state.TestStateBuilder;
import org.opentripplanner.street.service.streetdetails.NoopStreetDetailsService;
import org.opentripplanner.street.service.streetdetails.StreetDetailsService;

class StreetPathToLegsMapperTest {

  private static final StreetDetailsService STREET_DETAILS = new NoopStreetDetailsService();

  @Test
  void singleLeg() {
    var state = TestStateBuilder.ofWalking().streetEdge().streetEdge().build();

    var legs = new DefaultStreetPath(state).computeLegs(0, STREET_DETAILS);

    assertThat(legs).hasSize(1);
    var leg = legs.getFirst();
    assertThat(leg.computeMode()).isEqualTo(TraverseMode.WALK);
    assertThat(leg.steps()).hasSize(2);
    assertThat(leg.distanceMeters()).isEqualTo(200);
    assertThat(leg.rentedVehicle()).isFalse();
  }

  @Test
  void noMaxSlopeWithoutElevation() {
    var state = TestStateBuilder.ofWalking().streetEdge().build();

    var leg = new DefaultStreetPath(state).computeLegs(0, STREET_DETAILS).getFirst();

    assertThat(leg.maxSlope()).isEmpty();
  }

  @Test
  void maxSlope() {
    var start = TestStateBuilder.ofWalking().streetEdge().build();
    var hillyEdge = StreetModelFactory.streetEdge(
      (StreetVertex) start.getVertex(),
      StreetModelFactory.intersectionVertex(1, 1)
    );
    var length = hillyEdge.getDistanceMeters();
    // 10% slope up and down
    var profile = new PackedCoordinateSequence.Double(new Coordinate[] {
      new Coordinate(0, 0),
      new Coordinate(length / 2, length / 20),
      new Coordinate(length, 0),
    });
    StreetElevationExtensionBuilder.of(hillyEdge)
      .withElevationProfile(profile)
      .withComputed(false)
      .build()
      .ifPresent(hillyEdge::setElevationExtension);
    var state = hillyEdge.traverse(start)[0];

    var leg = new DefaultStreetPath(state).computeLegs(0, STREET_DETAILS).getFirst();

    assertThat(hillyEdge.getMaxSlope()).isGreaterThan(0d);
    assertThat(leg.maxSlope()).hasValue(hillyEdge.getMaxSlope());
  }

  @Test
  void wheelchairAccessible() {
    var state = TestStateBuilder.ofWalking().streetEdge().streetEdge().build();

    var leg = new DefaultStreetPath(state).computeLegs(0, STREET_DETAILS).getFirst();

    assertThat(leg.isWheelchairAccessible()).isTrue();
  }

  @Test
  void notWheelchairAccessible() {
    var state = TestStateBuilder.ofWalking()
      .streetEdge()
      .streetEdge(b -> b.withWheelchairAccessible(false))
      .streetEdge()
      .build();

    var leg = new DefaultStreetPath(state).computeLegs(0, STREET_DETAILS).getFirst();

    assertThat(leg.isWheelchairAccessible()).isFalse();
  }

  @Test
  void carRentalPickUp() {
    var state = TestStateBuilder.ofCarRental().streetEdge().pickUpCarFromStation().build();

    var legs = new DefaultStreetPath(state).computeLegs(0, STREET_DETAILS);

    assertThat(legs).hasSize(2);
    var walk = legs.get(0);
    var car = legs.get(1);
    assertThat(walk.computeMode()).isEqualTo(TraverseMode.WALK);
    assertThat(car.computeMode()).isEqualTo(TraverseMode.CAR);
    assertThat(car.rentedVehicle()).isTrue();
    assertThat(walk.endTime()).isEqualTo(car.startTime());
  }

  @Test
  void externalEdge() {
    var walk = TestStateBuilder.ofWalking().streetEdge().build();
    var edge = new ExternalTestEdge(walk.getVertex(), StreetModelFactory.V3);
    var state = edge.traverse(walk)[0];

    var legs = new DefaultStreetPath(state).computeLegs(0, STREET_DETAILS);

    assertThat(legs).hasSize(2);
    assertThat(legs.get(0)).isInstanceOf(DefaultStreetLeg.class);
    var external = (ExternalEdgeLeg) legs.get(1);
    assertThat(external.edge()).isSameInstanceAs(edge);
    assertThat(external.computeMode()).isEqualTo(TraverseMode.FLEX);
    assertThat(external.from().vertex()).isEqualTo(walk.getVertex());
    assertThat(external.to().vertex()).isEqualTo(StreetModelFactory.V3);
    assertThat(external.startTime()).isEqualTo(walk.getTime());
    assertThat(external.endTime()).isEqualTo(walk.getTime().plusSeconds(600));
    assertThat(external.generalizedCost()).isEqualTo(700);
    assertThat(external.distance_m()).isEqualTo(5000);
    assertThat(external.geometrySupplier().get()).isEqualTo(edge.getGeometry());
    assertThat(external.rentedVehicle()).isFalse();
    assertThat(external.arrivesWithRentedVehicleFromStation()).isFalse();
    assertThat(external.vehicleRentalNetwork()).isNull();
    assertThat(external.elevationProfile()).isNull();
    assertThat(external.elevationChange()).isEqualTo(ElevationChange.ZERO);
    assertThat(external.steps()).isEmpty();
  }

  @Test
  void noLegsForEmptyPath() {
    var state = TestStateBuilder.ofWalking().build();

    assertThat(new DefaultStreetPath(state).computeLegs(0, STREET_DETAILS)).isEmpty();
  }

  /**
   * An edge which is not part of the street network, like a ride on a flexible transit trip.
   */
  private static class ExternalTestEdge extends Edge implements ExternalLegEdge {

    private ExternalTestEdge(Vertex from, Vertex to) {
      super(from, to);
    }

    @Override
    public State[] traverse(State s0) {
      var editor = s0.edit(this);
      editor.setBackMode(TraverseMode.FLEX);
      editor.incrementTimeInSeconds(600);
      editor.incrementWeight(700);
      return editor.makeStateArray();
    }

    @Override
    public I18NString getName() {
      return I18NString.of("external");
    }

    @Override
    public double getDistanceMeters() {
      return 5000;
    }

    @Override
    public LineString getGeometry() {
      return GeometryUtils.makeLineString(
        getFromVertex().getCoordinate(),
        getToVertex().getCoordinate()
      );
    }
  }
}
