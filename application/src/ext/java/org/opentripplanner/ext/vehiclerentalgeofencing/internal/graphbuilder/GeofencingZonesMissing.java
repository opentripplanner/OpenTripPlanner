package org.opentripplanner.ext.vehiclerentalgeofencing.internal.graphbuilder;

import org.opentripplanner.graph_builder.issue.api.DataImportIssue;

/**
 * A network lists a {@code geofencing_zones} feed, but no zone could be loaded from it. Either the
 * feed is empty, or every zone in it was ignored.
 */
public record GeofencingZonesMissing(String network) implements DataImportIssue {
  @Override
  public String getMessage() {
    return "Rental network '%s' publishes a geofencing zones feed, but no zones could be loaded from it".formatted(
      network
    );
  }
}
