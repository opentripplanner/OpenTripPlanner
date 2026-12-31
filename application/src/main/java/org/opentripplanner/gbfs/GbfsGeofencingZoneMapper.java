package org.opentripplanner.gbfs;

import com.google.common.hash.Hashing;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.geojson.MultiPolygon;
import org.jspecify.annotations.Nullable;
import org.locationtech.jts.geom.Geometry;
import org.locationtech.jts.operation.valid.IsValidOp;
import org.locationtech.jts.operation.valid.TopologyValidationError;
import org.opentripplanner.core.model.i18n.I18NString;
import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.gbfs.GeofencingZoneProblem.Type;
import org.opentripplanner.service.vehiclerental.model.GeofencingZone;
import org.opentripplanner.street.geometry.GeometryUtils;
import org.opentripplanner.street.geometry.UnsupportedGeometryException;

/**
 * Abstract mapper for GBFS geofencing zones. Subclasses implement version-specific access to GBFS
 * feature properties and rules.
 * <p>
 * Per the GBFS spec, a zone can contain multiple rules. Rules within the same zone are resolved
 * by vehicle type scope: rules with the same {@code vehicle_type_ids} are grouped, and only the
 * first (highest-precedence) rule per group is kept. Each distinct vehicle type scope produces one
 * {@link GeofencingZone}.
 *
 * @param <F> The GBFS feature type (zone)
 * @param <R> The GBFS rule type
 */
public abstract class GbfsGeofencingZoneMapper<F, R> {

  private final String systemId;

  public GbfsGeofencingZoneMapper(String systemId) {
    this.systemId = systemId;
  }

  protected abstract @Nullable MultiPolygon featureGeometry(F feature);

  protected abstract @Nullable I18NString featureName(F feature);

  protected abstract @Nullable List<R> featureRules(F feature);

  protected abstract @Nullable Boolean ruleBansDropOff(R rule);

  protected abstract @Nullable Boolean ruleBansPassThrough(R rule);

  protected abstract @Nullable Boolean ruleBansRideStart(R rule);

  protected abstract @Nullable List<String> ruleVehicleTypeIds(R rule);

  protected abstract @Nullable Integer ruleMaximumSpeedKph(R rule);

  /**
   * Convert all features of a feed. A feature without a usable geometry or without rules is left
   * out and reported, and does not affect the other features.
   */
  protected MappedGeofencingZones mapFeatures(@Nullable List<F> features) {
    if (features == null) {
      return MappedGeofencingZones.EMPTY;
    }
    var zones = new ArrayList<GeofencingZone>();
    var problems = new ArrayList<GeofencingZoneProblem>();
    for (int i = 0; i < features.size(); i++) {
      zones.addAll(toInternalModel(features.get(i), i, problems));
    }
    return new MappedGeofencingZones(zones, problems);
  }

  /**
   * Convert a GBFS feature to internal model(s). Rules within the zone are grouped by
   * {@code vehicle_type_ids} scope — the first rule per scope wins (GBFS precedence semantic). Each
   * distinct scope produces one {@link GeofencingZone}.
   *
   * @param feature   The GBFS feature (zone)
   * @param zoneIndex Position in GBFS feature array (used as inter-zone priority)
   * @param problems  Problems with the feature are added to this list
   * @return List of GeofencingZone objects, one per distinct vehicle type scope
   */
  private List<GeofencingZone> toInternalModel(
    F feature,
    int zoneIndex,
    List<GeofencingZoneProblem> problems
  ) {
    var name = readableName(feature);
    var geoJson = featureGeometry(feature);
    if (geoJson == null) {
      problems.add(problem(Type.MISSING_GEOMETRY, zoneIndex, name, null));
      return List.of();
    }

    var rules = featureRules(feature);
    if (rules == null || rules.isEmpty()) {
      problems.add(problem(Type.NO_RULES, zoneIndex, name, null));
      return List.of();
    }

    Geometry geometry;
    try {
      geometry = GeometryUtils.convertGeoJsonToJtsGeometry(geoJson);
      if (geometry.isEmpty()) {
        problems.add(problem(Type.MISSING_GEOMETRY, zoneIndex, name, null));
        return List.of();
      }
      TopologyValidationError validation = new IsValidOp(geometry).getValidationError();
      if (validation != null) {
        problems.add(problem(Type.INVALID_GEOMETRY, zoneIndex, name, validation.toString()));
      }
    } catch (UnsupportedGeometryException | RuntimeException e) {
      // The GeoJSON and JTS libraries throw unchecked exceptions for malformed rings
      problems.add(problem(Type.UNREADABLE_GEOMETRY, zoneIndex, name, e.getMessage()));
      return List.of();
    }

    // Group by vehicle type scope, keeping only the first rule per scope (GBFS first-wins).
    // LinkedHashMap preserves insertion order so the output is deterministic.
    var firstRuleByScope = new LinkedHashMap<VehicleTypeScope, R>();
    for (R rule : rules) {
      var ids = ruleVehicleTypeIds(rule);
      var scope = new VehicleTypeScope(ids == null ? null : new LinkedHashSet<>(ids));
      firstRuleByScope.putIfAbsent(scope, rule);
    }

    var baseId = fallbackId(geometry);
    var scopes = new ArrayList<>(firstRuleByScope.entrySet());
    var zones = new ArrayList<GeofencingZone>(scopes.size());

    for (int i = 0; i < scopes.size(); i++) {
      var rule = scopes.get(i).getValue();
      String id = scopes.size() > 1 ? baseId + "-scope" + i : baseId;

      Boolean dropOffBanned = ruleBansDropOff(rule);
      Boolean traversalBanned = ruleBansPassThrough(rule);
      Boolean rideStartBanned = ruleBansRideStart(rule);

      // A zone is a business area when all ride/traversal booleans are permissive
      // (null or false). Fields like maximum_speed_kph, station_parking are orthogonal.
      boolean businessArea =
        !Boolean.TRUE.equals(dropOffBanned) &&
        !Boolean.TRUE.equals(traversalBanned) &&
        !Boolean.TRUE.equals(rideStartBanned);

      zones.add(
        new GeofencingZone(
          new FeedScopedId(systemId, id),
          name,
          geometry,
          dropOffBanned,
          traversalBanned,
          rideStartBanned,
          businessArea,
          ruleVehicleTypeIds(rule),
          ruleMaximumSpeedKph(rule),
          zoneIndex
        )
      );
    }

    return zones;
  }

  /**
   * The name is only a label, so a malformed one, for example with two texts for the same language,
   * is treated as absent instead of making the zone, or the whole feed, unusable.
   */
  private @Nullable I18NString readableName(F feature) {
    try {
      return featureName(feature);
    } catch (RuntimeException e) {
      return null;
    }
  }

  private static GeofencingZoneProblem problem(
    Type type,
    int zoneIndex,
    @Nullable I18NString name,
    @Nullable String detail
  ) {
    return new GeofencingZoneProblem(type, zoneIndex, Objects.toString(name, null), detail);
  }

  /**
   * Some zones don't have a name, so we use the hash of the geometry as a fallback.
   */
  private static String fallbackId(Geometry geom) {
    return Hashing.murmur3_32_fixed()
      .hashBytes(geom.toString().getBytes(StandardCharsets.UTF_8))
      .toString();
  }

  /**
   * Wrapper for vehicle type ID sets that provides value-based equality for use as a map key. Two
   * scopes are equal if they have the same vehicle type IDs (or both are null = all types).
   */
  private record VehicleTypeScope(@Nullable Set<String> vehicleTypeIds) {}
}
