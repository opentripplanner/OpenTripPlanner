package org.opentripplanner.street.service.osminfo.internal;

import static com.google.common.truth.Truth.assertThat;
import static org.opentripplanner.street.model.StreetModelFactory.intersectionVertex;
import static org.opentripplanner.street.model.StreetModelFactory.streetEdge;

import org.junit.jupiter.api.Test;
import org.opentripplanner.street.model.edge.StreetEdge;

class DefaultOsmInfoGraphBuildRepositoryTest {

  private final DefaultOsmInfoGraphBuildRepository subject =
    new DefaultOsmInfoGraphBuildRepository();
  private final StreetEdge edge = streetEdge(intersectionVertex(0, 0), intersectionVertex(0, 1));

  @Test
  void findLevel() {
    subject.addLevel(edge, -1);

    assertThat(subject.findLevel(edge)).isEqualTo(-1);
  }

  @Test
  void edgeWithoutLevelIsAtGroundLevel() {
    assertThat(subject.findLevel(edge)).isEqualTo(0);
  }

  @Test
  void groundLevelIsNotStored() {
    subject.addLevel(edge, 0);

    assertThat(subject.findLevel(edge)).isEqualTo(0);
    assertThat(subject.toString()).contains("Edges with a level: 0");
  }
}
