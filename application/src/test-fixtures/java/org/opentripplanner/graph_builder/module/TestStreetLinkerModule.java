package org.opentripplanner.graph_builder.module;

import org.opentripplanner.graph_builder.issue.api.DataImportIssueStore;
import org.opentripplanner.routing.linking.GraphBuildLinkerTestFactory;
import org.opentripplanner.service.vehicleparking.VehicleParkingRepository;
import org.opentripplanner.service.vehicleparking.internal.DefaultVehicleParkingRepository;
import org.opentripplanner.street.graph.Graph;
import org.opentripplanner.transit.dataimport.TimetableDataImport;
import org.opentripplanner.transit.service.TransitRepository;

public class TestStreetLinkerModule {

  /** For test only */
  public static void link(
    Graph graph,
    TransitRepository transitRepository,
    TimetableDataImport timetableDataImport
  ) {
    link(graph, new DefaultVehicleParkingRepository(), transitRepository, timetableDataImport);
  }

  public static void link(
    Graph graph,
    VehicleParkingRepository parkingRepository,
    TransitRepository transitRepository,
    TimetableDataImport timetableDataImport
  ) {
    new StreetLinkerModule(
      graph,
      GraphBuildLinkerTestFactory.of(graph),
      parkingRepository,
      transitRepository,
      timetableDataImport,
      DataImportIssueStore.NOOP
    ).buildGraph();
  }
}
