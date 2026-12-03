package org.opentripplanner.graph_builder.module.osm;

import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.opentripplanner.graph_builder.module.osm.internal.edgelevelinfo.NoopInclinedEdgeLevelInfoProcessor;
import org.opentripplanner.osm.model.OsmWay;
import org.opentripplanner.street.model.edge.Edge;
import org.opentripplanner.street.service.streetdetails.StreetDetailsRepository;
import org.opentripplanner.street.service.streetdetails.model.InclinedEdgeLevelInfo;

/**
 * Contains logic for storing edge level info in the {@link StreetDetailsRepository}.
 */
public interface InclinedEdgeLevelInfoProcessor {
  InclinedEdgeLevelInfoProcessor NOOP = new NoopInclinedEdgeLevelInfoProcessor();

  Optional<InclinedEdgeLevelInfo> findInclinedEdgeLevelInfo(OsmWay way);

  void storeLevelInfoForEdge(
    @Nullable Edge forwardEdge,
    @Nullable Edge backwardEdge,
    InclinedEdgeLevelInfo inclinedEdgeLevelInfo,
    OsmWay way
  );
}
