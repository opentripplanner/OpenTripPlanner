package org.opentripplanner.street.path;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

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

    var legs = new DefaultStreetPath(state).computeLegs(0, STREET_DETAILS);

    assertThat(legs).hasSize(1);
    var leg = legs.getFirst();
    assertEquals(TraverseMode.WALK, leg.computeMode());
    assertThat(leg.computeSteps()).hasSize(2);
    assertEquals(200, leg.distanceMeters());
    assertFalse(leg.rentedVehicle());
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

    assertTrue(hillyEdge.getMaxSlope() > 0d);
    assertThat(leg.maxSlope()).hasValue(hillyEdge.getMaxSlope());
  }

  @Test
  void wheelchairAccessible() {
    var state = TestStateBuilder.ofWalking().streetEdge().streetEdge().build();

    var leg = new DefaultStreetPath(state).computeLegs(0, STREET_DETAILS).getFirst();

    assertTrue(leg.isWheelchairAccessible());
  }

  @Test
  void notWheelchairAccessible() {
    var state = TestStateBuilder.ofWalking()
      .streetEdge()
      .streetEdge(b -> b.withWheelchairAccessible(false))
      .streetEdge()
      .build();

    var leg = new DefaultStreetPath(state).computeLegs(0, STREET_DETAILS).getFirst();

    assertFalse(leg.isWheelchairAccessible());
  }

  @Test
  void carRentalPickUp() {
    var state = TestStateBuilder.ofCarRental().streetEdge().pickUpCarFromStation().build();

    var legs = new DefaultStreetPath(state).computeLegs(0, STREET_DETAILS);

    assertThat(legs).hasSize(2);
    var walk = legs.get(0);
    var car = legs.get(1);
    assertEquals(TraverseMode.WALK, walk.computeMode());
    assertEquals(TraverseMode.CAR, car.computeMode());
    assertTrue(car.rentedVehicle());
    assertEquals(car.startTime(), walk.endTime());
  }

  @Test
  void noLegsForEmptyPath() {
    var state = TestStateBuilder.ofWalking().build();

    assertThat(new DefaultStreetPath(state).computeLegs(0, STREET_DETAILS)).isEmpty();
  }
}
