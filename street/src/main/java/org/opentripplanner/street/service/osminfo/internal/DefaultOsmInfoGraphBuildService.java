package org.opentripplanner.street.service.osminfo.internal;

import jakarta.inject.Inject;
import java.util.Optional;
import org.opentripplanner.street.model.edge.Area;
import org.opentripplanner.street.model.edge.Edge;
import org.opentripplanner.street.service.osminfo.OsmInfoGraphBuildRepository;
import org.opentripplanner.street.service.osminfo.OsmInfoGraphBuildService;
import org.opentripplanner.street.service.osminfo.model.Platform;

public class DefaultOsmInfoGraphBuildService implements OsmInfoGraphBuildService {

  private final OsmInfoGraphBuildRepository repository;

  @Inject
  public DefaultOsmInfoGraphBuildService(OsmInfoGraphBuildRepository repository) {
    this.repository = repository;
  }

  @Override
  public Optional<Platform> findPlatform(Edge edge) {
    return repository.findPlatform(edge);
  }

  @Override
  public Optional<Platform> findPlatform(Area area) {
    return repository.findPlatform(area);
  }

  @Override
  public double findLevel(Edge edge) {
    return repository.findLevel(edge);
  }

  @Override
  public String toString() {
    return "DefaultOsmInfoGraphBuildService{ repository=" + repository + '}';
  }
}
