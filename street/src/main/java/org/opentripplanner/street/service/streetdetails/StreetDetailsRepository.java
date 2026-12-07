package org.opentripplanner.street.service.streetdetails;

import java.io.Serializable;
import java.util.Optional;
import org.opentripplanner.street.model.edge.Edge;
import org.opentripplanner.street.service.streetdetails.model.InclinedEdgeLevelInfo;
import org.opentripplanner.street.service.streetdetails.model.Level;

/**
 * Store OSM level and incline data used for returning responses to requests.
 * <p>
 * This is a repository to support the {@link StreetDetailsService}.
 */
public interface StreetDetailsRepository extends Serializable {
  /**
   * Associate the inclined edge with level information.
   */
  void addInclinedEdgeLevelInfo(Edge edge, InclinedEdgeLevelInfo edgeLevelInfo);

  /**
   * Find level or incline information for a given inclined edge.
   */
  Optional<InclinedEdgeLevelInfo> findInclinedEdgeLevelInfo(Edge edge);

  /**
   * Associate the horizontal edge with level information.
   */
  void addHorizontalEdgeLevelInfo(Edge edge, Level level);

  /**
   * Find level information for a given horizontal edge.
   */
  Optional<Level> findHorizontalEdgeLevelInfo(Edge edge);
}
