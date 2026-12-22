package org.opentripplanner.routing.graph;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.esotericsoftware.kryo.serializers.FieldSerializer;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.opentripplanner.routing.graph.kryosupport.KryoBuilder;

/**
 * Kryo writes the fields of an object sorted by name. The {@code edges} must be written before the
 * {@code graph}, so each vertex is written inline next to its edges, in the spatial order of the
 * edge list. This gives the loaded graph a memory layout that makes the street search much
 * faster. Renaming one of the fields can silently break this, see {@link SerializedGraphObject}.
 */
class SerializedGraphObjectFieldOrderTest {

  @Test
  void edgesAreWrittenBeforeTheGraph() {
    var serializer = (FieldSerializer<?>) KryoBuilder.create().getSerializer(
      SerializedGraphObject.class
    );
    var names = Arrays.stream(serializer.getFields())
      .map(FieldSerializer.CachedField::getName)
      .toList();

    int edges = names.indexOf("edges");
    int graph = names.indexOf("graph");
    assertTrue(edges >= 0 && graph >= 0, "Fields not found: " + names);
    assertTrue(edges < graph, "The edges must be written before the graph: " + names);
  }
}
