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
import org.opentripplanner.street.model.edge.AreaEdge;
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

    assertThat(subject.findSingleLevel(edge)).hasValue(-1);
  }

  @Test
  void edgeWithoutLevelIsAtGroundLevel() {
    assertThat(subject.findSingleLevel(edge)).hasValue(0);
  }

  @Test
  void groundLevelIsNotStored() {
    subject.addLevel(edge, 0);

    assertThat(subject.findSingleLevel(edge)).hasValue(0);
    assertThat(subject.toString()).contains("Edges with a level: 0");
  }

  @Test
  void halvesOfSplitEdgeKeepItsLevel() {
    var head = streetEdge(intersectionVertex(0, 0), intersectionVertex(0, 0.5));
    var tail = streetEdge(intersectionVertex(0, 0.5), intersectionVertex(0, 1));
    subject.addLevel(edge, -1);

    subject.splitEdge(edge, List.of(head, tail));

    assertThat(subject.findSingleLevel(head)).hasValue(-1);
    assertThat(subject.findSingleLevel(tail)).hasValue(-1);
    // The original edge is no longer part of the graph and is not kept
    assertThat(subject.toString()).contains("Edges with a level: 2");
  }

  @Test
  void splittingEdgeAtGroundLevelStoresNothing() {
    var head = streetEdge(intersectionVertex(0, 0), intersectionVertex(0, 0.5));

    subject.splitEdge(edge, List.of(head));

    assertThat(subject.findSingleLevel(head)).hasValue(0);
    assertThat(subject.toString()).contains("Edges with a level: 0");
  }

  @Test
  void multiLevelEdgeHasNoLevel() {
    subject.recordAsMultiLevel(edge);

    assertThat(subject.findSingleLevel(edge)).isEmpty();
    assertThat(subject.toString()).contains("Edges with a level: 1");
  }

  @Test
  void halvesOfSplitMultiLevelEdgeAreMultiLevel() {
    var head = streetEdge(intersectionVertex(0, 0), intersectionVertex(0, 0.5));
    var tail = streetEdge(intersectionVertex(0, 0.5), intersectionVertex(0, 1));
    subject.recordAsMultiLevel(edge);

    subject.splitEdge(edge, List.of(head, tail));

    assertThat(subject.findSingleLevel(head)).isEmpty();
    assertThat(subject.findSingleLevel(tail)).isEmpty();
  }

  @Test
  void areaEdgeHasTheLevelOfItsAreaGroup() {
    var areaGroup = AreaGroup.of(null).build();
    var areaEdge = areaEdge(areaGroup);

    subject.addLevel(areaGroup, -1);

    assertThat(subject.findSingleLevel(areaEdge)).hasValue(-1);
  }

  @Test
  void areaEdgeOfMultiLevelAreaGroupHasNoLevel() {
    var areaGroup = AreaGroup.of(null).build();
    var areaEdge = areaEdge(areaGroup);
    subject.recordAsMultiLevel(areaGroup);

    assertThat(subject.findSingleLevel(areaEdge)).isEmpty();
    assertThat(subject.toString()).contains("Area groups with a level: 1");
  }

  @Test
  void halvesOfSplitAreaEdgeOfMultiLevelAreaGroupAreMultiLevel() {
    var areaGroup = AreaGroup.of(null).build();
    var areaEdge = areaEdge(areaGroup);
    subject.recordAsMultiLevel(areaGroup);

    subject.splitEdge(areaEdge, List.of(edge));

    assertThat(subject.findSingleLevel(edge)).isEmpty();
  }

  @Test
  void halvesOfSplitAreaEdgeKeepTheLevelOfItsAreaGroup() {
    var areaGroup = AreaGroup.of(null).build();
    var areaEdge = areaEdge(areaGroup);
    subject.addLevel(areaGroup, -1);

    subject.splitEdge(areaEdge, List.of(edge));

    assertThat(subject.findSingleLevel(edge)).hasValue(-1);
  }

  @Test
  void groundLevelOfAreaGroupIsNotStored() {
    subject.addLevel(AreaGroup.of(null).build(), 0);

    assertThat(subject.toString()).contains("Area groups with a level: 0");
  }

  private static AreaEdge areaEdge(AreaGroup areaGroup) {
    return new AreaEdgeBuilder()
      .withFromVertex(intersectionVertex(0, 0))
      .withToVertex(intersectionVertex(0, 1))
      .withGeometry(
        GeometryUtils.makeLineString(List.of(new Coordinate(0, 0), new Coordinate(1, 0)))
      )
      .withName(I18NString.of("area"))
      .withPermission(StreetTraversalPermission.PEDESTRIAN)
      .withArea(areaGroup)
      .buildAndConnect();
  }
}
