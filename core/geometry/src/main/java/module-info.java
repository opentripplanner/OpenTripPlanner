/**
 * Geometry and geo utilities: coordinates, spherical distance, line-string encoding and the spatial
 * index. JTS is used internally and in method signatures, but it is deliberately not re-exported;
 * modules using these types must depend on JTS themselves.
 */
module org.opentripplanner.core.geometry {
  requires com.carrotsearch.hppc;
  requires com.google.common;
  requires geojson.jackson;
  requires org.locationtech.jts;
  requires org.opentripplanner.utils;
  requires org.slf4j;
  requires static org.jspecify;

  exports org.opentripplanner.core.geometry;
}
