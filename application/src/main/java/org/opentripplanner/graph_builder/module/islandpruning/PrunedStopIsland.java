package org.opentripplanner.graph_builder.module.islandpruning;

import org.locationtech.jts.geom.Geometry;
import org.opentripplanner.graph_builder.issue.api.DataImportIssue;
import org.opentripplanner.street.model.vertex.VertexLabel;

public record PrunedStopIsland(
  Subgraph island,
  int nothru,
  int restricted,
  int removed,
  String stopLabels,
  String entranceLabels
) implements DataImportIssue {
  private static final String FMT =
    "Unlinked %s from pruned walk subgraph %s of %d street vertices%s. Edge changes: %d to nothru, %d to no walking, %d erased";

  private static final String HTMLFMT =
    "Unlinked %s from pruned walk <a href='http://www.openstreetmap.org/node/%s'>subgraph %s</a> of %d street vertices%s. Edge changes: %d to nothru, %d to no walking, %d erased";

  @Override
  public String getMessage() {
    return String.format(
      FMT,
      unlinkedTypes(),
      island.getRepresentativeVertex().getLabel(),
      island.streetSize(),
      labelDetails(),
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
        unlinkedTypes(),
        osmLabel.nodeId(),
        osmLabel.nodeId(),
        island.streetSize(),
        labelDetails(),
        this.nothru,
        this.restricted,
        this.removed
      );
    } else {
      return this.getMessage();
    }
  }

  private String unlinkedTypes() {
    if (stopLabels.isEmpty()) {
      return "entrances";
    }
    return entranceLabels.isEmpty() ? "stops" : "stops and entrances";
  }

  private String labelDetails() {
    if (stopLabels.isEmpty()) {
      return ": " + entranceLabels;
    }
    String stops = " and %d stops %s".formatted(island.stopSize(), stopLabels);
    return entranceLabels.isEmpty() ? stops : stops + ". Entrances: " + entranceLabels;
  }

  @Override
  public int getPriority() {
    return island.streetSize() + island.stopSize();
  }

  @Override
  public Geometry getGeometry() {
    return island.getGeometry();
  }
}
