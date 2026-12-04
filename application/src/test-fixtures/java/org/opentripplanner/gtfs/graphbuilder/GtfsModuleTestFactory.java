package org.opentripplanner.gtfs.graphbuilder;

import java.util.List;
import org.opentripplanner.core.model.time.LocalDateRange;
import org.opentripplanner.ext.fares.service.gtfs.v1.GtfsFareServiceFactory;
import org.opentripplanner.graph_builder.issue.api.DataImportIssueStore;
import org.opentripplanner.service.shape.dataimport.ShapeDataImport;
import org.opentripplanner.street.graph.Graph;
import org.opentripplanner.street.service.streetdetails.internal.DefaultStreetDetailsRepository;
import org.opentripplanner.transit.dataimport.TimetableDataImport;
import org.opentripplanner.transit.model.framework.Deduplicator;
import org.opentripplanner.transit.service.TransitRepository;

public class GtfsModuleTestFactory {

  public static GtfsModule forTest(
    List<GtfsBundle> bundles,
    TransitRepository transitRepository,
    TimetableDataImport timetableDataImport,
    ShapeDataImport shapeDataImport,
    Graph graph,
    LocalDateRange transitPeriodLimit
  ) {
    return new GtfsModule(
      bundles,
      transitRepository,
      timetableDataImport,
      shapeDataImport,
      new DefaultStreetDetailsRepository(),
      graph,
      new Deduplicator(),
      DataImportIssueStore.NOOP,
      transitPeriodLimit,
      new GtfsFareServiceFactory(),
      150.0,
      0.0,
      120
    );
  }
}
