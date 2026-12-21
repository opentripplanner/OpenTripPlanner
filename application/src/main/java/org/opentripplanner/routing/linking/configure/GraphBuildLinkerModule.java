package org.opentripplanner.routing.linking.configure;

import dagger.Module;
import dagger.Provides;
import jakarta.inject.Singleton;
import org.opentripplanner.framework.application.OTPFeature;
import org.opentripplanner.standalone.config.BuildConfig;
import org.opentripplanner.street.api.linking.GraphBuildLinker;
import org.opentripplanner.street.graph.Graph;
import org.opentripplanner.street.linking.DefaultGraphBuildLinker;
import org.opentripplanner.street.linking.VisibilityMode;
import org.opentripplanner.street.service.osminfo.OsmInfoGraphBuildRepository;

/**
 * Provides the linker for the graph build.
 */
@Module
public class GraphBuildLinkerModule {

  /** The linker used by the graph build modules to link vertices into the street network. */
  @Provides
  @Singleton
  static GraphBuildLinker graphBuildLinker(
    Graph graph,
    OsmInfoGraphBuildRepository osmInfoGraphBuildRepository,
    BuildConfig config
  ) {
    return new DefaultGraphBuildLinker(
      graph,
      osmInfoGraphBuildRepository,
      VisibilityMode.ofBoolean(config.areaVisibility),
      config.maxAreaNodes,
      OTPFeature.FlexRouting.isOn()
    );
  }
}
