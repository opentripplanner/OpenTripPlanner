package org.opentripplanner.street.service.streetdetails;

import java.util.Optional;
import org.opentripplanner.street.model.edge.Edge;
import org.opentripplanner.street.service.streetdetails.model.InclinedEdgeLevelInfo;
import org.opentripplanner.street.service.streetdetails.model.Level;

/**
 * A {@link StreetDetailsService} without any street details, for tests that do not need level
 * information.
 */
public class NoopStreetDetailsService implements StreetDetailsService {

  @Override
  public Optional<InclinedEdgeLevelInfo> findInclinedEdgeLevelInfo(Edge edge) {
    return Optional.empty();
  }

  @Override
  public Optional<Level> findHorizontalEdgeLevelInfo(Edge edge) {
    return Optional.empty();
  }
}
