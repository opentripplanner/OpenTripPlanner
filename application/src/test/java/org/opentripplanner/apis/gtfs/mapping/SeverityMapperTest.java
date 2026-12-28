package org.opentripplanner.apis.gtfs.mapping;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.opentripplanner.apis.gtfs.mapping.SeverityMapper.getGraphQLSeverity;

import org.junit.jupiter.api.Test;
import org.opentripplanner.apis.gtfs.generated.GraphQLTypes.GraphQLAlertSeverityLevelType;
import org.opentripplanner.routing.alertpatch.AlertSeverity;

class SeverityMapperTest {

  @Test
  void mapNullToUnknown() {
    assertEquals(GraphQLAlertSeverityLevelType.UNKNOWN_SEVERITY, getGraphQLSeverity(null));
  }

  @Test
  void mapSeverities() {
    assertEquals(
      GraphQLAlertSeverityLevelType.UNKNOWN_SEVERITY,
      getGraphQLSeverity(AlertSeverity.UNKNOWN_SEVERITY)
    );
    assertEquals(GraphQLAlertSeverityLevelType.INFO, getGraphQLSeverity(AlertSeverity.INFO));
    assertEquals(
      GraphQLAlertSeverityLevelType.WARNING,
      getGraphQLSeverity(AlertSeverity.VERY_SLIGHT)
    );
    assertEquals(GraphQLAlertSeverityLevelType.WARNING, getGraphQLSeverity(AlertSeverity.SLIGHT));
    assertEquals(GraphQLAlertSeverityLevelType.WARNING, getGraphQLSeverity(AlertSeverity.WARNING));
    assertEquals(GraphQLAlertSeverityLevelType.SEVERE, getGraphQLSeverity(AlertSeverity.SEVERE));
    assertEquals(
      GraphQLAlertSeverityLevelType.SEVERE,
      getGraphQLSeverity(AlertSeverity.VERY_SEVERE)
    );
  }
}
