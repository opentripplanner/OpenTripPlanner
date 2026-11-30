package org.opentripplanner.routing.linking;

import org.opentripplanner.street.api.linking.GraphBuildLinker;
import org.opentripplanner.street.graph.Graph;
import org.opentripplanner.street.linking.DefaultGraphBuildLinker;
import org.opentripplanner.street.linking.VisibilityMode;
import org.opentripplanner.street.model.StreetConstants;
import org.opentripplanner.street.service.osminfo.OsmInfoGraphBuildService;
import org.opentripplanner.street.service.osminfo.internal.DefaultOsmInfoGraphBuildRepository;
import org.opentripplanner.street.service.osminfo.internal.DefaultOsmInfoGraphBuildService;

public class GraphBuildLinkerTestFactory {

  /// A linker that computes area visibility and links flex stops, like a full graph build.
  public static GraphBuildLinker of(Graph graph) {
    return of(graph, new DefaultOsmInfoGraphBuildService(new DefaultOsmInfoGraphBuildRepository()));
  }

  /// Like [#of(Graph)], with the level of the street edges taken from the given service.
  public static GraphBuildLinker of(Graph graph, OsmInfoGraphBuildService osmInfo) {
    return new DefaultGraphBuildLinker(
      graph,
      osmInfo,
      VisibilityMode.COMPUTE_AREA_VISIBILITY_LINES,
      StreetConstants.DEFAULT_MAX_AREA_NODES,
      true
    );
  }
}
