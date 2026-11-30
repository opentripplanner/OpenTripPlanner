package org.opentripplanner.street.service.osminfo.internal;

import static com.google.common.truth.Truth.assertThat;
import static org.opentripplanner.street.model.StreetModelFactory.intersectionVertex;
import static org.opentripplanner.street.model.StreetModelFactory.streetEdge;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.locationtech.jts.geom.Coordinate;
import org.opentripplanner.core.model.i18n.I18NString;
import org.opentripplanner.street.geometry.GeometryUtils;
import org.opentripplanner.street.model.StreetTraversalPermission;
import org.opentripplanner.street.model.edge.AreaEdgeBuilder;
import org.opentripplanner.street.model.edge.AreaGroup;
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

  @Test
  void areaEdgeHasTheLevelOfItsAreaGroup() {
    var areaGroup = AreaGroup.of(null).build();
    var areaEdge = new AreaEdgeBuilder()
      .withFromVertex(intersectionVertex(0, 0))
      .withToVertex(intersectionVertex(0, 1))
      .withGeometry(
        GeometryUtils.makeLineString(List.of(new Coordinate(0, 0), new Coordinate(1, 0)))
      )
      .withName(I18NString.of("area"))
      .withPermission(StreetTraversalPermission.PEDESTRIAN)
      .withArea(areaGroup)
      .buildAndConnect();

    subject.addLevel(areaGroup, -1);

    assertThat(subject.findLevel(areaEdge)).isEqualTo(-1);
  }

  @Test
  void groundLevelOfAreaGroupIsNotStored() {
    subject.addLevel(AreaGroup.of(null).build(), 0);

    assertThat(subject.toString()).contains("Area groups with a level: 0");
  }
}
