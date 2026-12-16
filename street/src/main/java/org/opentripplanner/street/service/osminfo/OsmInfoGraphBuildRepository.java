package org.opentripplanner.street.service.osminfo;

import java.io.Serializable;
import java.util.Collection;
import java.util.Optional;
import java.util.OptionalDouble;
import org.opentripplanner.street.model.TurnRestriction;
import org.opentripplanner.street.model.edge.Area;
import org.opentripplanner.street.model.edge.AreaEdge;
import org.opentripplanner.street.model.edge.AreaGroup;
import org.opentripplanner.street.model.edge.Edge;
import org.opentripplanner.street.service.osminfo.model.Platform;

/**
 * Store OSM data used during graph build, but discard it after it is complete.
 * <p>
 * This is a repository to support the {@link OsmInfoGraphBuildService}.
 */
public interface OsmInfoGraphBuildRepository extends Serializable {
  /**
   * Associate the edge with a platform
   */
  void addPlatform(Edge edge, Platform platform);

  /**
   * Associate named area with a platform
   */
  void addPlatform(Area area, Platform platform);

  /**
   * Record that an area group spans several levels, so it has no
   * single level and its edges must not be considered when linking on a specific level.
   */
  void recordAsMultiLevel(AreaGroup areaGroup);

  /**
   * Record that an edge spans several levels, so it has no single level and must not be considered
   * when linking on a specific level.
   */
  void recordAsMultiLevel(Edge edge);
  /**
   * Record the vertical position of a street edge: the OSM {@code level} of its way, or the
   * {@code layer} if the way has no level. A level of 0 is the default and is not stored, so that
   * the large majority of edges at ground level don't take up memory.
   */
  void addLevel(Edge edge, double level);

  /**
   * Record the vertical position of all the edges of an area group, like
   * {@link #addLevel(Edge, double)}. This takes far less memory than storing the level of each
   * area edge.
   */
  void addLevel(AreaGroup areaGroup, double level);

  /**
   * The level of the edge, or of its area group if it is an {@link AreaEdge}. 0 if none has been
   * recorded. Empty if the edge, or its area group, spans several levels
   * because then it has no single level.
   */
  OptionalDouble findSingleLevel(Edge edge);

  /**
   * Carry the level of an edge that linking split over to its halves, and forget the original
   * edge, which is no longer part of the graph. The halves of an area edge are plain street edges,
   * so they get the level of the area group as their own.
   */
  void splitEdge(Edge original, Iterable<? extends Edge> halves);

  /**
   * Add a known turn restriction
   */
  void addTurnRestriction(TurnRestriction turnRestriction);

  /**
   * Find the platform the edge belongs to
   */
  Optional<Platform> findPlatform(Edge edge);

  /**
   * Find the platform which relates to an area
   */
  Optional<Platform> findPlatform(Area area);

  Collection<TurnRestriction> listTurnRestrictions();
}
