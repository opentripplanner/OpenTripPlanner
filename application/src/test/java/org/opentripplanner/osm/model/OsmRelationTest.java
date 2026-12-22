package org.opentripplanner.osm.model;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class OsmRelationTest {

  @ParameterizedTest
  @ValueSource(
    strings = {
      "bicycle",
      "bicycle;foot",
      "foot;bicycle",
      "hiking; bicycle ;horse",
      ";bicycle;;bicycle",
    }
  )
  void bicycleRoute(String route) {
    assertTrue(route(route, null).isBicycleRoute());
  }

  @ParameterizedTest
  @ValueSource(
    strings = { "foot", "mtb;hiking", "bicycle_road;foot", "foot,bicycle", " bicycle ", ";" }
  )
  void otherRoute(String route) {
    assertFalse(route(route, null).isBicycleRoute());
  }

  @Test
  void bicycleRouteRequiresRouteType() {
    var relation = OsmRelation.of()
      .addTag("type", "superroute")
      .addTag("route", "bicycle;foot")
      .build();
    assertFalse(relation.isBicycleRoute());
  }

  @ParameterizedTest
  @CsvSource({
    // a single value is used as it is
    "bicycle,             rcn,             rcn",
    "bicycle,             lwn,             lwn",
    "bicycle,             ' rcn ',         ' rcn '",
    "bicycle,             ,                lcn",
    // only the cycling networks of a list are used, regardless of the order
    "bicycle,             rcn;rwn,         rcn",
    "bicycle,             rcn;rcn,         rcn",
    "bicycle;foot,        rcn;rwn,         rcn",
    "foot;bicycle,        rcn;rwn,         rcn",
    "foot;bicycle,        rwn; rcn ;,      rcn",
    "bicycle;foot,        rcn,             rcn",
    "bicycle;hiking,      icn;iwn,         icn",
    "bicycle;foot,        ncn;lwn;lcn;ncn, ncn;lcn",
    // a network of another mode is the same as no network
    "bicycle;foot,        ,                lcn",
    "bicycle;foot,        rwn,             lcn",
    "bicycle;foot,        rwn;unknown,     lcn",
    "bicycle,             lwn;lwn,         lcn",
    "bicycle,             ;unknown;,       lcn",
  })
  void bicycleNetworks(String route, String network, String expected) {
    assertThat(route(route, network).bicycleNetworks()).containsExactlyElementsIn(
      expected.split(";")
    );
  }

  private static OsmRelation route(String route, String network) {
    return OsmRelation.of()
      .addTag("type", "route")
      .addTag("route", route)
      .addTag("network", network)
      .build();
  }
}
