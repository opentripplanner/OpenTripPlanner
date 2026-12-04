package org.opentripplanner.street.service.osminfo.configure;

import dagger.Binds;
import dagger.Module;
import org.opentripplanner.street.service.osminfo.OsmInfoGraphBuildRepository;
import org.opentripplanner.street.service.osminfo.internal.DefaultOsmInfoGraphBuildRepository;

@Module
public interface OsmInfoGraphBuildRepositoryModule {
  @Binds
  OsmInfoGraphBuildRepository bind(DefaultOsmInfoGraphBuildRepository repository);
}
