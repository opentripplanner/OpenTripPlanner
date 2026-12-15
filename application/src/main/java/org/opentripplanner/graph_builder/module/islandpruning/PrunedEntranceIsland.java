package org.opentripplanner.graph_builder.module.islandpruning;

import org.locationtech.jts.geom.Geometry;
import org.opentripplanner.graph_builder.issue.api.DataImportIssue;
import org.opentripplanner.street.model.vertex.VertexLabel;

public record PrunedEntranceIsland(
  Subgraph island,
  int nothru,
  int restricted,
  int removed,
  String entranceLabels
) implements DataImportIssue {
  private static final String FMT =
    "Unlinked entrances from pruned walk subgraph %s of %d street vertices: %s. Edge changes: %d to nothru, %d to no walking, %d erased";

  private static final String HTMLFMT =
    "Unlinked entrances from pruned walk <a href='http://www.openstreetmap.org/node/%s'>subgraph %s</a> of %d street vertices: %s. Edge changes: %d to nothru, %d to no walking, %d erased";

  @Override
  public String getMessage() {
    return String.format(
      FMT,
      island.getRepresentativeVertex().getLabel(),
      island.streetSize(),
      this.entranceLabels,
      this.nothru,
      this.restricted,
      this.removed
    );
  }

  @Override
  public String getHTMLMessage() {
    VertexLabel label = island.getRepresentativeVertex().getLabel();
    if (label instanceof VertexLabel.OsmNodeLabel osmLabel) {
      return String.format(
        HTMLFMT,
        osmLabel.nodeId(),
        osmLabel.nodeId(),
        island.streetSize(),
        this.entranceLabels,
        this.nothru,
        this.restricted,
        this.removed
      );
    } else {
      return this.getMessage();
    }
  }

  @Override
  public int getPriority() {
    return island.streetSize();
  }

  @Override
  public Geometry getGeometry() {
    return island.getGeometry();
  }
}
