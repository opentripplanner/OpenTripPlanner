package org.opentripplanner.street.path;

import static com.google.common.truth.Truth.assertThat;

import org.junit.jupiter.api.Test;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.impl.PackedCoordinateSequence;
import org.opentripplanner.street.model.StreetModelFactory;
import org.opentripplanner.street.model.edge.StreetElevationExtensionBuilder;
import org.opentripplanner.street.model.vertex.StreetVertex;
import org.opentripplanner.street.search.TraverseMode;
import org.opentripplanner.street.search.state.TestStateBuilder;
import org.opentripplanner.street.service.streetdetails.NoopStreetDetailsService;
import org.opentripplanner.street.service.streetdetails.StreetDetailsService;

class StreetPathToLegsMapperTest {

  private static final StreetDetailsService STREET_DETAILS = new NoopStreetDetailsService();

  @Test
  void singleLeg() {
    var state = TestStateBuilder.ofWalking().streetEdge().streetEdge().build();

    var legs = StreetPathForTest.path(state).computeLegs(0, STREET_DETAILS);

    assertThat(legs).hasSize(1);
    var leg = legs.getFirst();
    assertThat(leg.computeMode()).isEqualTo(TraverseMode.WALK);
    assertThat(leg.computeSteps()).hasSize(2);
    assertThat(leg.distanceMeters()).isEqualTo(200);
    assertThat(leg.rentedVehicle()).isFalse();
  }

  @Test
  void noMaxSlopeWithoutElevation() {
    var state = TestStateBuilder.ofWalking().streetEdge().build();

    var leg = StreetPathForTest.path(state).computeLegs(0, STREET_DETAILS).getFirst();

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

    var leg = StreetPathForTest.path(state).computeLegs(0, STREET_DETAILS).getFirst();

    assertThat(hillyEdge.getMaxSlope()).isGreaterThan(0d);
    assertThat(leg.maxSlope()).hasValue(hillyEdge.getMaxSlope());
  }

  @Test
  void wheelchairAccessible() {
    var state = TestStateBuilder.ofWalking().streetEdge().streetEdge().build();

    var leg = StreetPathForTest.path(state).computeLegs(0, STREET_DETAILS).getFirst();

    assertThat(leg.isWheelchairAccessible()).isTrue();
  }

  @Test
  void notWheelchairAccessible() {
    var state = TestStateBuilder.ofWalking()
      .streetEdge()
      .streetEdge(b -> b.withWheelchairAccessible(false))
      .streetEdge()
      .build();

    var leg = StreetPathForTest.path(state).computeLegs(0, STREET_DETAILS).getFirst();

    assertThat(leg.isWheelchairAccessible()).isFalse();
  }

  @Test
  void carRentalPickUp() {
    var state = TestStateBuilder.ofCarRental().streetEdge().pickUpCarFromStation().build();

    var legs = StreetPathForTest.path(state).computeLegs(0, STREET_DETAILS);

    assertThat(legs).hasSize(2);
    var walk = legs.get(0);
    var car = legs.get(1);
    assertThat(walk.computeMode()).isEqualTo(TraverseMode.WALK);
    assertThat(car.computeMode()).isEqualTo(TraverseMode.CAR);
    assertThat(car.rentedVehicle()).isTrue();
    assertThat(walk.endTime()).isEqualTo(car.startTime());
  }

  @Test
  void noLegsForEmptyPath() {
    var state = TestStateBuilder.ofWalking().build();

    assertThat(StreetPathForTest.path(state).computeLegs(0, STREET_DETAILS)).isEmpty();
  }
}
