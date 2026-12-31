package org.opentripplanner.routing.linking;

import java.util.Map;
import java.util.Set;
import org.opentripplanner.model.GenericLocation;
import org.opentripplanner.street.model.vertex.TransitStopVertex;
import org.opentripplanner.street.model.vertex.Vertex;

/**
 * Holds vertices (mainly temporary) that are meant to be used within the scope of a single route
 * request that can contain access/egress/direct/transfer routing. The temporary vertices will be
 * disposed by {@link org.opentripplanner.street.linking.TemporaryVerticesContainer} after the
 * search is over.
 * <p>
 * The origin and destination vertices are stored separately rather than being looked up by
 * {@link GenericLocation}, because the origin and destination can be the same location (for
 * example, in a round trip through via locations) while their vertices are linked differently.
 */
public class LinkingContext {

  private final Set<Vertex> fromVertices;
  private final Set<Vertex> toVertices;
  private final Map<GenericLocation, Set<Vertex>> viaVerticesByLocation;
  private final Set<TransitStopVertex> fromStopVertices;
  private final Set<TransitStopVertex> toStopVertices;

  public LinkingContext(
    Set<Vertex> fromVertices,
    Set<Vertex> toVertices,
    Map<GenericLocation, Set<Vertex>> viaVerticesByLocation,
    Set<TransitStopVertex> fromStopVertices,
    Set<TransitStopVertex> toStopVertices
  ) {
    this.fromVertices = fromVertices;
    this.toVertices = toVertices;
    this.viaVerticesByLocation = viaVerticesByLocation;
    this.fromStopVertices = fromStopVertices;
    this.toStopVertices = toStopVertices;
  }

  /**
   * Vertices that are used for the origin. These are linked so that the search can depart from
   * them.
   */
  public Set<Vertex> fromVertices() {
    return fromVertices;
  }

  /**
   * Vertices that are used for the destination. These are linked so that the search can arrive at
   * them.
   */
  public Set<Vertex> toVertices() {
    return toVertices;
  }

  /**
   * Vertices that are used for a visit via location. Only the visit via locations that have a
   * coordinate specified will have vertices available, and the location should be the coordinate
   * location of the via location. Stop vertices are not included from via locations.
   */
  public Set<Vertex> findViaVertices(GenericLocation viaCoordinateLocation) {
    return viaVerticesByLocation.getOrDefault(viaCoordinateLocation, Set.of());
  }

  /**
   * If from location (origin) has a stop id defined, this will include vertices related to it. If
   * the stop is a station, the child stops will be included.
   */
  public Set<TransitStopVertex> fromStopVertices() {
    return fromStopVertices;
  }

  /**
   * If to location (destination) has a stop id defined, this will include vertices related to it.
   * If the stop is a station, the child stops will be included.
   */
  public Set<TransitStopVertex> toStopVertices() {
    return toStopVertices;
  }
}
