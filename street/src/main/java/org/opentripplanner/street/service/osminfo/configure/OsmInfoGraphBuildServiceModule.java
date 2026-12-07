package org.opentripplanner.street.service.osminfo.configure;

import dagger.Binds;
import dagger.Module;
import org.opentripplanner.street.service.osminfo.OsmInfoGraphBuildService;
import org.opentripplanner.street.service.osminfo.internal.DefaultOsmInfoGraphBuildService;

@Module
public interface OsmInfoGraphBuildServiceModule {
  @Binds
  OsmInfoGraphBuildService bind(DefaultOsmInfoGraphBuildService service);
}
