package org.opentripplanner.gbfs.v3;

import static org.opentripplanner.gbfs.v3.GbfsFeedMapper.optionalLocalizedString;

import java.util.List;
import org.geojson.MultiPolygon;
import org.jspecify.annotations.Nullable;
import org.mobilitydata.gbfs.v3_0.geofencing_zones.GBFSFeature;
import org.mobilitydata.gbfs.v3_0.geofencing_zones.GBFSGeofencingZones;
import org.mobilitydata.gbfs.v3_0.geofencing_zones.GBFSName;
import org.mobilitydata.gbfs.v3_0.geofencing_zones.GBFSRule;
import org.opentripplanner.core.model.i18n.I18NString;
import org.opentripplanner.gbfs.MappedGeofencingZones;

/**
 * A mapper from the raw GBFS v3 type into the internal model of the geofencing zones. Each rule
 * within a zone becomes a separate GeofencingZone with its own priority.
 */
class GbfsGeofencingZoneMapper
  extends org.opentripplanner.gbfs.GbfsGeofencingZoneMapper<GBFSFeature, GBFSRule>
{

  public GbfsGeofencingZoneMapper(String systemId) {
    super(systemId);
  }

  public MappedGeofencingZones mapGeofencingZone(GBFSGeofencingZones input) {
    return mapFeatures(input.getData().getGeofencingZones().getFeatures());
  }

  @Override
  protected @Nullable MultiPolygon featureGeometry(GBFSFeature feature) {
    return feature.getGeometry();
  }

  @Override
  protected @Nullable I18NString featureName(GBFSFeature feature) {
    var properties = feature.getProperties();
    return properties == null
      ? null
      : optionalLocalizedString(properties.getName(), GBFSName::getLanguage, GBFSName::getText);
  }

  @Override
  protected @Nullable List<GBFSRule> featureRules(GBFSFeature feature) {
    var properties = feature.getProperties();
    return properties == null ? null : properties.getRules();
  }

  @Override
  protected @Nullable Boolean ruleBansDropOff(GBFSRule rule) {
    Boolean val = rule.getRideEndAllowed();
    return val == null ? null : !val;
  }

  @Override
  protected @Nullable Boolean ruleBansPassThrough(GBFSRule rule) {
    Boolean val = rule.getRideThroughAllowed();
    return val == null ? null : !val;
  }

  @Override
  protected @Nullable Boolean ruleBansRideStart(GBFSRule rule) {
    Boolean val = rule.getRideStartAllowed();
    return val == null ? null : !val;
  }

  @Override
  protected @Nullable List<String> ruleVehicleTypeIds(GBFSRule rule) {
    return rule.getVehicleTypeIds();
  }

  @Override
  protected @Nullable Integer ruleMaximumSpeedKph(GBFSRule rule) {
    return rule.getMaximumSpeedKph();
  }
}
