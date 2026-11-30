package org.opentripplanner.street.service.osminfo;

import java.io.Serializable;
import java.util.Collection;
import java.util.Optional;
import org.opentripplanner.street.model.TurnRestriction;
import org.opentripplanner.street.model.edge.Area;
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
   * Record the vertical position of a street edge: the OSM {@code level} of its way, or the
   * {@code layer} if the way has no level. A level of 0 is the default and is not stored, so that
   * the large majority of edges at ground level don't take up memory.
   */
  void addLevel(Edge edge, double level);

  /**
   * The level of the edge, or 0 if none has been recorded.
   */
  double findLevel(Edge edge);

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
