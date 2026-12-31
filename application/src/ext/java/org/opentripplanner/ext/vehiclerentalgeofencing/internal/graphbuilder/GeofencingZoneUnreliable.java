package org.opentripplanner.ext.vehiclerentalgeofencing.internal.graphbuilder;

import org.opentripplanner.gbfs.GeofencingZoneProblem;
import org.opentripplanner.graph_builder.issue.api.DataImportIssue;

/**
 * A zone was kept in spite of a problem with its geometry, so OTP may be wrong about which places
 * are inside it.
 */
public record GeofencingZoneUnreliable(
  String network,
  GeofencingZoneProblem problem
) implements DataImportIssue {
  @Override
  public String getMessage() {
    return "Geofencing zone for rental network '%s' was kept, but may give wrong results: %s".formatted(
      network,
      problem.describe()
    );
  }
}
