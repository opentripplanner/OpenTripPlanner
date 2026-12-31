package org.opentripplanner.ext.vehiclerentalgeofencing.internal.graphbuilder;

import org.opentripplanner.gbfs.GeofencingZoneProblem;
import org.opentripplanner.graph_builder.issue.api.DataImportIssue;

/**
 * A zone could not be used, so any restrictions it was meant to impose are absent from the graph.
 */
public record GeofencingZoneIgnored(
  String network,
  GeofencingZoneProblem problem
) implements DataImportIssue {
  @Override
  public String getMessage() {
    return "Geofencing zone for rental network '%s' was ignored: %s".formatted(
      network,
      problem.describe()
    );
  }
}
