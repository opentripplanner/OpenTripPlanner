package org.opentripplanner.street.search;

import static com.google.common.truth.Truth.assertThat;

import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.locationtech.jts.geom.Coordinate;
import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.service.vehiclerental.GeofencingZoneService;
import org.opentripplanner.service.vehiclerental.model.GeofencingZone;
import org.opentripplanner.street.geometry.Polygons;
import org.opentripplanner.street.model.StreetMode;
import org.opentripplanner.street.model.StreetModelFactory;
import org.opentripplanner.street.model.vertex.Vertex;

class ArriveByDestinationZonesTest {

  private static final Vertex IN_ZONE = StreetModelFactory.intersectionVertex(59.9, 10.7);
  private static final Vertex OUTSIDE = StreetModelFactory.intersectionVertex(60.1, 10.9);
  private static final GeofencingZone ZONE = new GeofencingZone(
    new FeedScopedId("network", "no-drop-off"),
    null,
    Polygons.OSLO,
    true,
    false,
    null,
    false,
    null,
    null,
    0
  );

  /// An arrive-by search with a rental vehicle starts at its destination, so it needs the zones
  /// there.
  @Test
  void arriveByRentalSearchFindsTheZonesAtTheDestination() {
    assertThat(find(true, StreetMode.BIKE_RENTAL)).containsExactly(ZONE);
  }

  @ParameterizedTest
  @CsvSource({ "false, BIKE_RENTAL", "true, WALK" })
  void otherSearchesDontNeedTheZones(boolean arriveBy, StreetMode mode) {
    assertThat(find(arriveBy, mode)).isEmpty();
  }

  private static Set<GeofencingZone> find(boolean arriveBy, StreetMode mode) {
    return ArriveByDestinationZones.find(
      new ZoneAt(IN_ZONE.getCoordinate()),
      arriveBy,
      mode,
      Set.of(IN_ZONE, OUTSIDE)
    );
  }

  /// {@link #ZONE} at the given coordinate, and no zones anywhere else.
  private record ZoneAt(Coordinate coordinate) implements GeofencingZoneService {
    @Override
    public Set<GeofencingZone> findZonesContaining(Coordinate coord) {
      return coordinate.equals2D(coord) ? Set.of(ZONE) : Set.of();
    }

    @Override
    public Set<GeofencingZone> findZonesContaining(Coordinate coord, String network) {
      return findZonesContaining(coord);
    }

    @Override
    public boolean hasIndexedZones() {
      return true;
    }

    @Override
    public Set<GeofencingZone> listZones() {
      return Set.of(ZONE);
    }
  }
}
