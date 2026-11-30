package org.opentripplanner.routing.linking;

import org.opentripplanner.street.api.linking.GraphBuildLinker;
import org.opentripplanner.street.graph.Graph;
import org.opentripplanner.street.linking.DefaultGraphBuildLinker;
import org.opentripplanner.street.linking.VisibilityMode;
import org.opentripplanner.street.model.StreetConstants;

public class GraphBuildLinkerTestFactory {

  /// A linker that computes area visibility and links flex stops, like a full graph build.
  public static GraphBuildLinker of(Graph graph) {
    return new DefaultGraphBuildLinker(
      graph,
      VisibilityMode.COMPUTE_AREA_VISIBILITY_LINES,
      StreetConstants.DEFAULT_MAX_AREA_NODES,
      true
    );
  }
}
