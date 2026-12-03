package org.opentripplanner.graph_builder.module.osm.internal.edgelevelinfo;

import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.opentripplanner.graph_builder.module.osm.InclinedEdgeLevelInfoProcessor;
import org.opentripplanner.osm.model.OsmWay;
import org.opentripplanner.street.model.edge.Edge;
import org.opentripplanner.street.service.streetdetails.model.InclinedEdgeLevelInfo;

public class NoopInclinedEdgeLevelInfoProcessor implements InclinedEdgeLevelInfoProcessor {

  @Override
  public Optional<InclinedEdgeLevelInfo> findInclinedEdgeLevelInfo(OsmWay way) {
    return Optional.empty();
  }

  @Override
  public void storeLevelInfoForEdge(
    @Nullable Edge forwardEdge,
    @Nullable Edge backwardEdge,
    InclinedEdgeLevelInfo inclinedEdgeLevelInfo,
    OsmWay way
  ) {}
}
