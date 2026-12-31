package org.opentripplanner.gbfs.v3;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.geojson.LngLatAlt;
import org.geojson.MultiPolygon;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.mobilitydata.gbfs.v3_0.geofencing_zones.GBFSData;
import org.mobilitydata.gbfs.v3_0.geofencing_zones.GBFSFeature;
import org.mobilitydata.gbfs.v3_0.geofencing_zones.GBFSGeofencingZones;
import org.mobilitydata.gbfs.v3_0.geofencing_zones.GBFSGeofencingZones__1;
import org.mobilitydata.gbfs.v3_0.geofencing_zones.GBFSName;
import org.mobilitydata.gbfs.v3_0.geofencing_zones.GBFSProperties;
import org.mobilitydata.gbfs.v3_0.geofencing_zones.GBFSRule;
import org.opentripplanner.gbfs.GeofencingZoneProblem.Type;
import org.opentripplanner.gbfs.MappedGeofencingZones;

class GbfsGeofencingZoneMapperTest {

  private static final LngLatAlt A = new LngLatAlt(10, 59);
  private static final LngLatAlt B = new LngLatAlt(11, 59);
  private static final LngLatAlt C = new LngLatAlt(11, 60);
  private static final LngLatAlt D = new LngLatAlt(10, 60);

  private static final MultiPolygon SQUARE = multiPolygon(List.of(A, B, C, D, A));
  private static final MultiPolygon SELF_INTERSECTING = multiPolygon(List.of(A, C, B, D, A));
  private static final MultiPolygon UNCLOSED = multiPolygon(List.of(A, B, C, D));
  private static final List<GBFSRule> RULES = List.of(new GBFSRule().withRideEndAllowed(false));

  @Test
  void validZone() {
    var result = map(feature("valid", SQUARE, RULES));

    assertThat(result.zones()).hasSize(1);
    assertThat(result.problems()).isEmpty();
  }

  @Test
  void missingGeometry() {
    assertRemoved(Type.MISSING_GEOMETRY, feature("bad", null, RULES));
  }

  @Test
  void emptyGeometry() {
    var ringWithoutPositions = multiPolygon(List.of());

    assertRemoved(Type.MISSING_GEOMETRY, feature("bad", new MultiPolygon(), RULES));
    assertRemoved(Type.MISSING_GEOMETRY, feature("bad", ringWithoutPositions, RULES));
  }

  @Test
  void feedWithoutFeatures() {
    var data = new GBFSData().withGeofencingZones(new GBFSGeofencingZones__1().withFeatures(null));
    var input = new GBFSGeofencingZones().withData(data);

    var result = new GbfsGeofencingZoneMapper("network").mapGeofencingZone(input);

    assertEquals(MappedGeofencingZones.EMPTY, result);
  }

  /** The name is only a label, so a malformed one must not affect the zone or the feed. */
  @Test
  void malformedName() {
    var a = new GBFSName().withLanguage("en").withText("A");
    var b = new GBFSName().withLanguage("en").withText("B");
    var usable = feature(null, SQUARE, RULES);
    usable.getProperties().setName(List.of(a, b));
    var withoutGeometry = feature(null, null, RULES);
    withoutGeometry.getProperties().setName(List.of(a, b));

    var result = map(usable, withoutGeometry);

    assertThat(result.zones()).hasSize(1);
    assertThat(result.problems()).hasSize(1);
    assertEquals(Type.MISSING_GEOMETRY, result.problems().getFirst().type());
  }

  @Test
  void unclosedRing() {
    assertRemoved(Type.UNREADABLE_GEOMETRY, feature("bad", UNCLOSED, RULES));
  }

  @Test
  void polygonWithoutRings() {
    var geometry = new MultiPolygon();
    geometry.add(List.of());

    assertRemoved(Type.UNREADABLE_GEOMETRY, feature("bad", geometry, RULES));
  }

  @Test
  void noRules() {
    assertRemoved(Type.NO_RULES, feature("bad", SQUARE, null));
    assertRemoved(Type.NO_RULES, feature("bad", SQUARE, List.of()));
  }

  /** A removed zone must not also be reported as a zone that is used in spite of a problem. */
  @Test
  void noRulesAndSelfIntersectingGeometry() {
    assertRemoved(Type.NO_RULES, feature("bad", SELF_INTERSECTING, null));
  }

  @Test
  void noProperties() {
    var problems = map(new GBFSFeature().withGeometry(SQUARE)).problems();

    assertThat(problems).hasSize(1);
    assertEquals(Type.NO_RULES, problems.getFirst().type());
  }

  @Test
  void selfIntersectingGeometryIsReportedButKept() {
    var result = map(feature("bad", SELF_INTERSECTING, RULES));

    assertThat(result.zones()).hasSize(1);
    assertThat(result.problems()).hasSize(1);
    var problem = result.problems().getFirst();
    assertEquals(Type.INVALID_GEOMETRY, problem.type());
    assertFalse(problem.zoneRemoved());
    assertThat(problem.describe()).contains("Self-intersection");
  }

  @Test
  void zoneWithoutName() {
    var problem = map(feature(null, null, RULES))
      .problems()
      .getFirst();

    assertEquals("zone without a name at index 0 has no geometry", problem.describe());
  }

  /** The bad zone is reported, and the zones around it keep their position-based priority. */
  private static void assertRemoved(Type type, GBFSFeature bad) {
    var result = map(feature("first", SQUARE, RULES), bad, feature("last", SQUARE, RULES));

    assertThat(
      result
        .zones()
        .stream()
        .map(z -> z.name().toString())
        .toList()
    )
      .containsExactly("first", "last")
      .inOrder();
    assertThat(
      result
        .zones()
        .stream()
        .map(z -> z.priority())
        .toList()
    )
      .containsExactly(0, 2)
      .inOrder();
    assertThat(result.problems()).hasSize(1);
    var problem = result.problems().getFirst();
    assertEquals(type, problem.type());
    assertEquals(1, problem.zoneIndex());
    assertEquals("bad", problem.zoneName());
    assertTrue(problem.zoneRemoved());
  }

  private static MappedGeofencingZones map(GBFSFeature... features) {
    var zones = new GBFSGeofencingZones__1().withFeatures(List.of(features));
    var input = new GBFSGeofencingZones().withData(new GBFSData().withGeofencingZones(zones));
    return new GbfsGeofencingZoneMapper("network").mapGeofencingZone(input);
  }

  private static GBFSFeature feature(
    @Nullable String name,
    @Nullable MultiPolygon geometry,
    @Nullable List<GBFSRule> rules
  ) {
    var properties = new GBFSProperties().withRules(rules);
    if (name != null) {
      properties.setName(List.of(new GBFSName().withLanguage("en").withText(name)));
    }
    return new GBFSFeature().withGeometry(geometry).withProperties(properties);
  }

  private static MultiPolygon multiPolygon(List<LngLatAlt> ring) {
    var geometry = new MultiPolygon();
    geometry.add(List.of(ring));
    return geometry;
  }
}
