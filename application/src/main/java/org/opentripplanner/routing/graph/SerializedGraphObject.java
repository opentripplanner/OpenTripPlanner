package org.opentripplanner.routing.graph;

import static org.opentripplanner.model.projectinfo.OtpProjectInfo.projectInfo;

import com.esotericsoftware.kryo.Kryo;
import com.esotericsoftware.kryo.KryoException;
import com.esotericsoftware.kryo.io.Input;
import com.esotericsoftware.kryo.io.Output;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.Serializable;
import java.util.Collection;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.opentripplanner.datastore.api.DataSource;
import org.opentripplanner.ext.emission.EmissionRepository;
import org.opentripplanner.ext.empiricaldelay.EmpiricalDelayRepository;
import org.opentripplanner.ext.stopconsolidation.StopConsolidationRepository;
import org.opentripplanner.ext.taxi.TaxiRepository;
import org.opentripplanner.framework.application.OtpAppException;
import org.opentripplanner.graph_builder.issue.api.DataImportIssueSummary;
import org.opentripplanner.model.projectinfo.GraphFileHeader;
import org.opentripplanner.model.projectinfo.OtpProjectInfo;
import org.opentripplanner.routing.fares.FareServiceFactory;
import org.opentripplanner.routing.graph.kryosupport.KryoBuilder;
import org.opentripplanner.service.shape.dataimport.ShapeDataImport;
import org.opentripplanner.service.vehicleparking.VehicleParkingRepository;
import org.opentripplanner.service.worldenvelope.WorldEnvelopeRepository;
import org.opentripplanner.standalone.config.BuildConfig;
import org.opentripplanner.standalone.config.RouterConfig;
import org.opentripplanner.street.StreetRepository;
import org.opentripplanner.street.api.path.SerializableStreetPath;
import org.opentripplanner.street.geometry.CompactElevationProfile;
import org.opentripplanner.street.graph.Graph;
import org.opentripplanner.street.model.edge.Edge;
import org.opentripplanner.street.model.vertex.Vertex;
import org.opentripplanner.street.service.osminfo.OsmInfoGraphBuildRepository;
import org.opentripplanner.street.service.streetdetails.StreetDetailsRepository;
import org.opentripplanner.transfer.regular.TransferRepository;
import org.opentripplanner.transit.dataimport.TimetableDataImport;
import org.opentripplanner.transit.model.basic.SubMode;
import org.opentripplanner.transit.model.network.RoutingTripPattern;
import org.opentripplanner.transit.service.TransitRepository;
import org.opentripplanner.transit.transfer.regular.RegularTransferBuildRepository;
import org.opentripplanner.utils.lang.OtpNumberFormat;
import org.opentripplanner.utils.logging.ProgressTracker;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * This is the class that get serialized/deserialized into/from the file <em>graph.obj</em>.
 * <p>
 * The Graph object does not contain a collection of edges. The set of edges is generated on
 * demand from the vertices. However, when serializing, we intentionally do not serialize the
 * vertices' edge lists to prevent excessive recursion. So we need to save the edges along with the
 * graph. We used to make two serialization calls, one for the graph and one for the edges. But we
 * need the serializer to know that vertices referenced by the edges are the same vertices stored in
 * the graph itself. The easiest way to do this is to make only one serialization call, serializing
 * a single object that contains both the graph and the edge collection.
 * <p>
 * The order of the edges decides the memory layout of the loaded graph. Kryo sorts fields by name,
 * so {@code edges} is written before {@code graph}, and each vertex is written inline the first
 * time an edge references it. When the graph is loaded, the objects are allocated in stream order,
 * so objects next to each other in the stream end up next to each other in the heap. We write the
 * edges in the spatial order given by {@link Graph#listEdgesInSpatialOrder()}, so neighbouring
 * vertices and edges are close in memory. This makes the street search much faster. Renaming the
 * {@code edges} field so it sorts after {@code graph}, or changing the edge order, can lose this
 * effect.
 */
public class SerializedGraphObject implements Serializable {

  private static final Logger LOG = LoggerFactory.getLogger(SerializedGraphObject.class);

  private final Collection<Edge> edges;
  public final Graph graph;

  @Nullable
  public final OsmInfoGraphBuildRepository osmInfoGraphBuildRepository;

  public final StreetDetailsRepository streetDetailsRepository;
  public final TransitRepository transitRepository;
  public final TimetableDataImport timetableDataImport;
  public final ShapeDataImport shapeDataImport;
  public final TransferRepository transferRepository;
  public final RegularTransferBuildRepository<SerializableStreetPath> regularTransferBuildRepository;
  public final WorldEnvelopeRepository worldEnvelopeRepository;

  /**
   * The config JSON used to build this graph. Allows checking whether the configuration has
   * changed.
   */
  public final BuildConfig buildConfig;

  /** Embed a router configuration inside the graph, for starting up with a single file. */
  public final RouterConfig routerConfig;

  /**
   * All submodes are cached in a static collection inside SubMode, hence we need to serialize that
   * as well
   */
  private final List<SubMode> allTransitSubModes;

  public final DataImportIssueSummary issueSummary;
  public final StopConsolidationRepository stopConsolidationRepository;
  private final int routingTripPatternCounter;
  public final @Nullable EmissionRepository emissionRepository;
  public final @Nullable TaxiRepository taxiRepository;
  public final @Nullable EmpiricalDelayRepository empiricalDelayRepository;
  public final FareServiceFactory fareServiceFactory;
  public final StreetRepository streetRepository;
  public final VehicleParkingRepository parkingRepository;

  public SerializedGraphObject(
    Graph graph,
    @Nullable OsmInfoGraphBuildRepository osmInfoGraphBuildRepository,
    StreetDetailsRepository streetDetailsRepository,
    StreetRepository streetRepository,
    TransitRepository transitRepository,
    TimetableDataImport timetableDataImport,
    ShapeDataImport shapeDataImport,
    TransferRepository transferRepository,
    RegularTransferBuildRepository<SerializableStreetPath> regularTransferBuildRepository,
    WorldEnvelopeRepository worldEnvelopeRepository,
    VehicleParkingRepository parkingRepository,
    BuildConfig buildConfig,
    RouterConfig routerConfig,
    DataImportIssueSummary issueSummary,
    @Nullable EmissionRepository emissionRepository,
    @Nullable TaxiRepository taxiRepository,
    @Nullable EmpiricalDelayRepository empiricalDelayRepository,
    StopConsolidationRepository stopConsolidationRepository,
    FareServiceFactory fareServiceFactory
  ) {
    this.edges = graph.listEdgesInSpatialOrder();
    this.graph = graph;
    this.osmInfoGraphBuildRepository = osmInfoGraphBuildRepository;
    this.streetDetailsRepository = streetDetailsRepository;
    this.streetRepository = streetRepository;
    this.transitRepository = transitRepository;
    this.timetableDataImport = timetableDataImport;
    this.shapeDataImport = shapeDataImport;
    this.transferRepository = transferRepository;
    this.regularTransferBuildRepository = regularTransferBuildRepository;
    this.worldEnvelopeRepository = worldEnvelopeRepository;
    this.parkingRepository = parkingRepository;
    this.buildConfig = buildConfig;
    this.routerConfig = routerConfig;
    this.issueSummary = issueSummary;
    this.emissionRepository = emissionRepository;
    this.taxiRepository = taxiRepository;
    this.empiricalDelayRepository = empiricalDelayRepository;
    this.allTransitSubModes = SubMode.listAllCachedSubModes();
    this.routingTripPatternCounter = RoutingTripPattern.indexCounter();
    this.stopConsolidationRepository = stopConsolidationRepository;
    this.fareServiceFactory = fareServiceFactory;
  }

  public static void verifyTheOutputGraphIsWritableIfDataSourceExist(DataSource graphOutput) {
    if (graphOutput != null) {
      // Abort building a graph if the file can not be saved
      if (graphOutput.exists()) {
        LOG.info(
          "Graph already exists and will be overwritten at the end of the " +
            "build process. Graph: {}",
          graphOutput.path()
        );
      }
      if (!graphOutput.isWritable()) {
        throw new RuntimeException("Cannot create or write to graph at: " + graphOutput.path());
      }
    }
  }

  public static SerializedGraphObject load(DataSource source) {
    return load(source.asInputStream(), source.path());
  }

  public static SerializedGraphObject load(File file) {
    try {
      return load(new FileInputStream(file), file.getAbsolutePath());
    } catch (FileNotFoundException e) {
      LOG.error("Graph file not found: " + file, e);
      throw new OtpAppException(e.getMessage());
    }
  }

  /**
   * After deserialization, the vertices will all have null outgoing and incoming edge lists because
   * those edge lists are marked transient, to prevent excessive recursion depth while serializing.
   * This method will reconstruct all those edge lists after deserialization.
   */
  public void reconstructEdgeLists() {
    for (Vertex v : graph.getVertices()) {
      v.initEdgeLists();
    }
    for (Edge e : edges) {
      Vertex fromVertex = e.getFromVertex();
      Vertex toVertex = e.getToVertex();
      fromVertex.addOutgoing(e);
      toVertex.addIncoming(e);
    }
  }

  /**
   * Save this object to the target it the target data source is not {@code null}.
   */
  public void save(@Nullable DataSource target) {
    if (target != null) {
      save(target.asOutputStream(), target.name(), target.size());
    } else {
      LOG.info("Not saving graph to disk, as requested.");
    }
  }

  /* private methods */

  private static SerializedGraphObject load(InputStream inputStream, String sourceDescription) {
    // TODO store version information, halt load if versions mismatch
    try (inputStream) {
      LOG.info("Reading graph from '{}'", sourceDescription);
      Input input = new Input(inputStream);

      validateGraphSerializationId(
        input.readBytes(GraphFileHeader.headerLength()),
        sourceDescription
      );

      Kryo kryo = KryoBuilder.create();
      SerializedGraphObject serObj = (SerializedGraphObject) kryo.readClassAndObject(input);
      SubMode.deserializeSubModeCache(serObj.allTransitSubModes);
      RoutingTripPattern.initIndexCounter(serObj.routingTripPatternCounter);
      CompactElevationProfile.setDistanceBetweenSamplesM(
        serObj.graph.getDistanceBetweenElevationSamples()
      );
      LOG.debug("Graph read.");
      serObj.reconstructEdgeLists();
      serObj.transitRepository.getSiteRepository().reindexAfterDeserialization();
      serObj.transitRepository.index();
      serObj.logSerializationCompleteStatus();
      return serObj;
    } catch (IOException e) {
      LOG.error("IO exception while loading graph: {}", e.getLocalizedMessage(), e);
      return null;
    } catch (KryoException ke) {
      if (ke.getCause() instanceof IOException) {
        LOG.error("IO exception while loading graph: {}", ke.getLocalizedMessage(), ke);
        return null;
      }
      LOG.warn(
        "Deserialization exception while loading graph: {}\n{}",
        sourceDescription,
        ke.getLocalizedMessage()
      );
      throw new OtpAppException(
        "Unable to load graph. The deserialization failed. Is the " +
          "loaded graph build with the same OTP version as you are using to load it? " +
          "Graph: " +
          sourceDescription
      );
    }
  }

  @SuppressWarnings("Convert2MethodRef")
  private static OutputStream wrapOutputStreamWithProgressTracker(
    String name,
    OutputStream outputStream,
    long size
  ) {
    return ProgressTracker.track(
      "Save " + name,
      500_000,
      size,
      outputStream,
      // Keep this to get correct logging info for class and line number
      msg -> LOG.info(msg)
    );
  }

  private static void validateGraphSerializationId(byte[] header, String sourceName) {
    var expFileHeader = projectInfo().graphFileHeaderInfo;
    var graphFileHeader = GraphFileHeader.parse(header);

    if (!expFileHeader.equals(graphFileHeader)) {
      if (!expFileHeader.equals(graphFileHeader)) {
        throw new OtpAppException(
          "The graph file is incompatible with this version of OTP. " +
            "The OTP serialization version id '%s' do not match the id " +
            "'%s' in '%s' file-header.",
          expFileHeader.otpSerializationVersionId(),
          graphFileHeader.otpSerializationVersionId(),
          sourceName
        );
      }
    }
  }

  private void save(OutputStream outputStream, String graphName, long size) {
    LOG.info("Writing graph {}  ...", graphName);
    outputStream = wrapOutputStreamWithProgressTracker(graphName, outputStream, size);
    Kryo kryo = KryoBuilder.create();
    Output output = new Output(outputStream);
    output.write(OtpProjectInfo.projectInfo().graphFileHeaderInfo.header());
    kryo.writeClassAndObject(output, this);
    output.close();
    LOG.info("Graph written: {}", graphName);
    // Summarize serialized classes and associated serializers to stdout:
    // ((InstanceCountingClassResolver) kryo.getClassResolver()).summarize();
  }

  private void logSerializationCompleteStatus() {
    var f = new OtpNumberFormat();
    var nStops = f.formatNumber(transitRepository.getSiteRepository().stopIndexSize());
    var nTransfers = f.formatNumber(
      transitRepository.getConstrainedTransferService().listAll().size()
    );
    var nPatterns = f.formatNumber(timetableDataImport.getAllTripPatterns().size());
    var nVertices = f.formatNumber(graph.countVertices());
    var nEdges = f.formatNumber(edges.size());

    LOG.info("Graph loaded.   |V|={} |E|={}", nVertices, nEdges);
    LOG.info(
      "Transit loaded. |Stops|={} |Patterns|={} |ConstrainedTransfers|={}",
      nStops,
      nPatterns,
      nTransfers
    );
  }
}
