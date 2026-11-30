package org.opentripplanner.inspector.vector.vertex;

import java.util.List;
import org.locationtech.jts.geom.Envelope;
import org.locationtech.jts.geom.Geometry;
import org.opentripplanner.inspector.vector.LayerBuilder;
import org.opentripplanner.inspector.vector.LayerParameters;
import org.opentripplanner.street.geometry.GeometryUtils;
import org.opentripplanner.street.graph.Graph;
import org.opentripplanner.street.model.vertex.Vertex;
import org.opentripplanner.transit.service.TransitService;

/**
 * Selects all vertices to be displayed for debugging.
 */
public class VertexLayerBuilder extends LayerBuilder<Vertex> {

  private final Graph graph;

  public VertexLayerBuilder(
    Graph graph,
    TransitService transitService,
    LayerParameters layerParameters
  ) {
    super(
      new VertexPropertyMapper(transitService),
      layerParameters.name(),
      layerParameters.expansionFactor()
    );
    this.graph = graph;
  }

  @Override
  protected List<Geometry> findGeometries(Envelope env) {
    return graph
      .findVertices(env)
      .stream()
      .map(vertex -> {
        Geometry geometry = GeometryUtils.getGeometryFactory().createPoint(vertex.getCoordinate());
        geometry.setUserData(vertex);
        return geometry;
      })
      .toList();
  }
}
