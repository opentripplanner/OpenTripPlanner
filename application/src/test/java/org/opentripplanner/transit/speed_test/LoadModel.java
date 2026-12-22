package org.opentripplanner.transit.speed_test;

import org.opentripplanner.service.shape.dataimport.ShapeDataImport;
import org.opentripplanner.standalone.config.BuildConfig;
import org.opentripplanner.street.api.path.SerializableStreetPath;
import org.opentripplanner.street.graph.Graph;
import org.opentripplanner.transfer.regular.TransferRepository;
import org.opentripplanner.transit.dataimport.TimetableDataImport;
import org.opentripplanner.transit.service.TransitRepository;
import org.opentripplanner.transit.transfer.regular.RegularTransferBuildRepository;

record LoadModel(
  Graph graph,
  TransitRepository transitRepository,
  TimetableDataImport timetableDataImport,
  ShapeDataImport shapeDataImport,
  TransferRepository transferRepository,
  RegularTransferBuildRepository<SerializableStreetPath> regularTransferBuildRepository,
  BuildConfig buildConfig
) {}
