package org.opentripplanner.standalone.configure;

import org.jspecify.annotations.Nullable;
import org.opentripplanner.datastore.api.DataSource;
import org.opentripplanner.ext.emission.EmissionRepository;
import org.opentripplanner.ext.empiricaldelay.EmpiricalDelayRepository;
import org.opentripplanner.ext.stopconsolidation.StopConsolidationRepository;
import org.opentripplanner.ext.taxi.TaxiRepository;
import org.opentripplanner.graph_builder.GraphBuilderDataSources;
import org.opentripplanner.graph_builder.issue.api.DataImportIssueSummary;
import org.opentripplanner.routing.fares.FareServiceFactory;
import org.opentripplanner.routing.graph.SerializedGraphObject;
import org.opentripplanner.service.shape.dataimport.ShapeDataImport;
import org.opentripplanner.service.vehicleparking.VehicleParkingRepository;
import org.opentripplanner.service.worldenvelope.WorldEnvelopeRepository;
import org.opentripplanner.standalone.config.CommandLineParameters;
import org.opentripplanner.standalone.config.ConfigModel;
import org.opentripplanner.street.StreetRepository;
import org.opentripplanner.street.api.path.SerializableStreetPath;
import org.opentripplanner.street.graph.Graph;
import org.opentripplanner.street.service.osminfo.OsmInfoGraphBuildRepository;
import org.opentripplanner.street.service.streetdetails.StreetDetailsRepository;
import org.opentripplanner.transfer.regular.TransferRepository;
import org.opentripplanner.transit.dataimport.TimetableDataImport;
import org.opentripplanner.transit.service.TransitRepository;
import org.opentripplanner.transit.transfer.regular.RegularTransferBuildRepository;

/**
 * This class is responsible for loading configuration and setting up the OTP data store. This is
 * used to load the graph, and finally this class can create the {@link ConstructApplication} for
 * the next phase.
 * <p>
 * By splitting these two responsibilities into two separate phases we are sure all components
 * (graph and transit model) created in the load phase will be available for creating the
 * application using Dagger dependency injection.
 */
public class LoadApplication {

  private final CommandLineParameters cli;
  private final LoadApplicationFactory factory;

  private boolean dataStoreLoaded = false;

  /**
   * Create a new OTP configuration instance for a given directory.
   */
  public LoadApplication(CommandLineParameters commandLineParameters) {
    this.cli = commandLineParameters;
    this.factory = DaggerLoadApplicationFactory.builder().commandLineParameters(cli).build();
  }

  public void validateConfigAndDataSources() {
    // Load Graph Builder Data Sources to validate it.
    factory.graphBuilderDataSources();
    this.dataStoreLoaded = true;
  }

  public DataSource getInputGraphDataStore() {
    return cli.doLoadGraph()
      ? factory.datastore().getGraph()
      : factory.datastore().getStreetGraph();
  }

  /** Construct application from serialized graph */
  public ConstructApplication appConstruction(SerializedGraphObject obj) {
    return createAppConstruction(
      obj.graph,
      obj.osmInfoGraphBuildRepository,
      obj.streetDetailsRepository,
      obj.transitRepository,
      obj.timetableDataImport,
      obj.shapeDataImport,
      obj.transferRepository,
      obj.regularTransferBuildRepository,
      obj.worldEnvelopeRepository,
      obj.parkingRepository,
      obj.issueSummary,
      obj.emissionRepository,
      obj.taxiRepository,
      obj.empiricalDelayRepository,
      obj.stopConsolidationRepository,
      obj.streetRepository,
      obj.fareServiceFactory
    );
  }

  /** Construct application with an empty model. */
  public ConstructApplication appConstruction() {
    return createAppConstruction(
      factory.emptyGraph(),
      factory.emptyOsmInfoGraphBuildRepository(),
      factory.emptyStreetDetailsRepository(),
      factory.emptyTransitRepository(),
      factory.emptyTimetableDataImport(),
      factory.emptyShapeDataImport(),
      factory.emptyTransferRepository(),
      factory.emptyRegularTransferBuildRepository(),
      factory.emptyWorldEnvelopeRepository(),
      factory.emptyVehicleParkingRepository(),
      DataImportIssueSummary.empty(),
      factory.emptyEmissionsDataModel(),
      factory.emptyTaxiRepository(),
      factory.emptyEmpiricalDelayRepository(),
      factory.emptyStopConsolidationRepository(),
      factory.emptyStreetRepository(),
      factory.emptyFareServiceFactory()
    );
  }

  public GraphBuilderDataSources graphBuilderDataSources() {
    if (!dataStoreLoaded) {
      throw new IllegalStateException("Validate graphBuilderDataSources before using it");
    }
    return factory.graphBuilderDataSources();
  }

  public ConfigModel config() {
    return factory.configModel();
  }

  private ConstructApplication createAppConstruction(
    Graph graph,
    OsmInfoGraphBuildRepository osmInfoGraphBuildRepository,
    StreetDetailsRepository streetDetailsRepository,
    TransitRepository transitRepository,
    TimetableDataImport timetableDataImport,
    ShapeDataImport shapeDataImport,
    TransferRepository transferRepository,
    RegularTransferBuildRepository<SerializableStreetPath> regularTransferBuildRepository,
    WorldEnvelopeRepository worldEnvelopeRepository,
    VehicleParkingRepository parkingRepository,
    DataImportIssueSummary issueSummary,
    @Nullable EmissionRepository emissionRepository,
    @Nullable TaxiRepository taxiRepository,
    @Nullable EmpiricalDelayRepository empiricalDelayRepository,
    @Nullable StopConsolidationRepository stopConsolidationRepository,
    StreetRepository streetRepository,
    FareServiceFactory fareServiceFactory
  ) {
    return new ConstructApplication(
      cli,
      graph,
      osmInfoGraphBuildRepository,
      streetDetailsRepository,
      transitRepository,
      timetableDataImport,
      shapeDataImport,
      transferRepository,
      regularTransferBuildRepository,
      worldEnvelopeRepository,
      config(),
      graphBuilderDataSources(),
      issueSummary,
      emissionRepository,
      taxiRepository,
      empiricalDelayRepository,
      parkingRepository,
      stopConsolidationRepository,
      streetRepository,
      fareServiceFactory
    );
  }
}
