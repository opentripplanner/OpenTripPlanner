package org.opentripplanner.updater.vehicle_parking;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.opentripplanner.routing.linking.VertexLinkerTestFactory;
import org.opentripplanner.service.vehicleparking.VehicleParkingRepository;
import org.opentripplanner.service.vehicleparking.VehicleParkingTestGraphData;
import org.opentripplanner.service.vehicleparking.VehicleParkingTestUtil;
import org.opentripplanner.service.vehicleparking.internal.DefaultVehicleParkingRepository;
import org.opentripplanner.service.vehicleparking.model.VehicleParking;
import org.opentripplanner.service.vehicleparking.model.VehicleParkingSpaces;
import org.opentripplanner.service.vehicleparking.model.VehicleParkingState;
import org.opentripplanner.street.graph.Graph;
import org.opentripplanner.street.model.StreetModelForTest;
import org.opentripplanner.street.model.edge.StreetVehicleParkingLink;
import org.opentripplanner.street.model.edge.VehicleParkingEdge;
import org.opentripplanner.street.model.vertex.VehicleParkingEntranceVertex;
import org.opentripplanner.transit.service.TransitRepository;
import org.opentripplanner.updater.DefaultStreetRealTimeUpdateContext;
import org.opentripplanner.updater.GraphUpdaterManager;
import org.opentripplanner.updater.StreetRealTimeUpdateContext;
import org.opentripplanner.updater.spi.DataSource;
import org.opentripplanner.updater.spi.WriteDomain;
import org.opentripplanner.updater.spi.WriteToGraphCallback;
import org.opentripplanner.updater.spi.WriteToGraphCallbacks;
import org.opentripplanner.utils.lang.RunnableUtils;

class VehicleParkingUpdaterTest {

  private DataSource<VehicleParking> dataSource;
  private Graph graph;
  private StreetRealTimeUpdateContext realTimeUpdateContext;

  private VehicleParkingUpdater vehicleParkingUpdater;
  private VehicleParkingRepository parkingRepository;

  @BeforeEach
  @SuppressWarnings("unchecked")
  public void setup() {
    VehicleParkingTestGraphData graphData = new VehicleParkingTestGraphData();
    graphData.initGraph();
    graph = graphData.getGraph();
    TransitRepository transitRepository = graphData.getTransitRepository();
    parkingRepository = new DefaultVehicleParkingRepository();
    realTimeUpdateContext = new DefaultStreetRealTimeUpdateContext(graph);

    dataSource = (DataSource<VehicleParking>) Mockito.mock(DataSource.class);
    when(dataSource.update()).thenReturn(true);

    transitRepository.index();
    graph.index();

    var parameters = new VehicleParkingUpdaterParameters() {
      @Override
      public VehicleParkingSourceType sourceType() {
        return null;
      }

      @Override
      public UpdateType updateType() {
        return UpdateType.FULL;
      }

      @Override
      public Duration frequency() {
        return Duration.ZERO;
      }

      @Override
      public String configRef() {
        return null;
      }

      @Override
      public Duration timeout() {
        return Duration.ofSeconds(5);
      }
    };
    vehicleParkingUpdater = new VehicleParkingUpdater(
      parameters,
      dataSource,
      VertexLinkerTestFactory.of(graph),
      parkingRepository
    );
  }

  @Test
  void addVehicleParkingTest() {
    var vehicleParkings = List.of(
      VehicleParkingTestUtil.createParkingWithEntrances("1", 0.0001, 0)
    );

    when(dataSource.getUpdates()).thenReturn(vehicleParkings);
    runUpdaterOnce();

    assertVehicleParkingsInGraph(1);
  }

  @Test
  void updateVehicleParkingTest() {
    var vehiclePlaces = VehicleParkingSpaces.of().bicycleSpaces(1).build();

    var vehicleParkings = List.of(
      VehicleParkingTestUtil.createParkingWithEntrances("1", 0.0001, 0, vehiclePlaces)
    );

    when(dataSource.getUpdates()).thenReturn(vehicleParkings);
    runUpdaterOnce();

    assertVehicleParkingsInGraph(1);

    var vehicleParkingInGraph = parkingRepository
      .listVehicleParkings()
      .stream()
      .findFirst()
      .orElseThrow();
    assertEquals(vehiclePlaces, vehicleParkingInGraph.getAvailability());
    assertEquals(vehiclePlaces, vehicleParkingInGraph.getCapacity());

    vehiclePlaces = VehicleParkingSpaces.of().bicycleSpaces(2).build();
    vehicleParkings = List.of(
      VehicleParkingTestUtil.createParkingWithEntrances("1", 0.0001, 0, vehiclePlaces)
    );

    when(dataSource.getUpdates()).thenReturn(vehicleParkings);
    runUpdaterOnce();

    assertVehicleParkingsInGraph(1);

    vehicleParkingInGraph = parkingRepository
      .listVehicleParkings()
      .stream()
      .findFirst()
      .orElseThrow();
    assertEquals(vehiclePlaces, vehicleParkingInGraph.getAvailability());
    assertEquals(vehiclePlaces, vehicleParkingInGraph.getCapacity());
  }

  @Test
  void deleteVehicleParkingTest() {
    var vehicleParkings = List.of(
      VehicleParkingTestUtil.createParkingWithEntrances("1", 0.0001, 0),
      VehicleParkingTestUtil.createParkingWithEntrances("2", -0.0001, 0)
    );

    when(dataSource.getUpdates()).thenReturn(vehicleParkings);
    runUpdaterOnce();

    assertVehicleParkingsInGraph(2);

    vehicleParkings = List.of(VehicleParkingTestUtil.createParkingWithEntrances("1", 0.0001, 0));

    when(dataSource.getUpdates()).thenReturn(vehicleParkings);
    runUpdaterOnce();

    assertVehicleParkingsInGraph(1);
  }

  @Test
  void addNotOperatingVehicleParkingTest() {
    var vehicleParking = StreetModelForTest.vehicleParking()
      .state(VehicleParkingState.CLOSED)
      .build();

    when(dataSource.getUpdates()).thenReturn(List.of(vehicleParking));
    runUpdaterOnce();

    assertEquals(1, parkingRepository.listVehicleParkings().size());
    assertVehicleParkingNotLinked();
  }

  @Test
  void updateNotOperatingVehicleParkingTest() {
    var vehiclePlaces = VehicleParkingSpaces.of().bicycleSpaces(1).build();

    var vehicleParking = StreetModelForTest.vehicleParking()
      .availability(vehiclePlaces)
      .state(VehicleParkingState.CLOSED)
      .build();

    when(dataSource.getUpdates()).thenReturn(List.of(vehicleParking));
    runUpdaterOnce();

    assertEquals(1, parkingRepository.listVehicleParkings().size());
    assertEquals(
      vehiclePlaces,
      parkingRepository.listVehicleParkings().stream().findFirst().orElseThrow().getAvailability()
    );
    assertVehicleParkingNotLinked();

    vehiclePlaces = VehicleParkingSpaces.of().bicycleSpaces(2).build();

    vehicleParking = StreetModelForTest.vehicleParking()
      .availability(vehiclePlaces)
      .state(VehicleParkingState.CLOSED)
      .build();

    when(dataSource.getUpdates()).thenReturn(List.of(vehicleParking));
    runUpdaterOnce();

    assertEquals(1, parkingRepository.listVehicleParkings().size());
    assertEquals(
      vehiclePlaces,
      parkingRepository.listVehicleParkings().stream().findFirst().orElseThrow().getAvailability()
    );
    assertVehicleParkingNotLinked();
  }

  @Test
  void deleteNotOperatingVehicleParkingTest() {
    var vehicleParking = StreetModelForTest.vehicleParking()
      .state(VehicleParkingState.CLOSED)
      .build();

    when(dataSource.getUpdates()).thenReturn(List.of(vehicleParking));
    runUpdaterOnce();

    assertEquals(1, parkingRepository.listVehicleParkings().size());

    when(dataSource.getUpdates()).thenReturn(List.of());
    runUpdaterOnce();

    assertEquals(0, parkingRepository.listVehicleParkings().size());
  }

  private void assertVehicleParkingsInGraph(int vehicleParkingNumber) {
    var parkingVertices = graph.findVertices(VehicleParkingEntranceVertex.class);

    assertThat(parkingVertices).hasSize(vehicleParkingNumber);

    for (var parkingVertex : parkingVertices) {
      assertEquals(2, parkingVertex.getIncoming().size());
      assertEquals(2, parkingVertex.getOutgoing().size());

      assertEquals(
        1,
        parkingVertex
          .getIncoming()
          .stream()
          .filter(StreetVehicleParkingLink.class::isInstance)
          .count()
      );

      assertEquals(
        1,
        parkingVertex.getIncoming().stream().filter(VehicleParkingEdge.class::isInstance).count()
      );

      assertEquals(
        1,
        parkingVertex
          .getOutgoing()
          .stream()
          .filter(StreetVehicleParkingLink.class::isInstance)
          .count()
      );

      assertEquals(
        1,
        parkingVertex.getOutgoing().stream().filter(VehicleParkingEdge.class::isInstance).count()
      );
    }

    assertEquals(vehicleParkingNumber, parkingRepository.listVehicleParkings().size());
  }

  private void runUpdaterOnce() {
    WriteToGraphCallback<StreetRealTimeUpdateContext> callback = runnable -> {
      runnable.run(realTimeUpdateContext);
      return CompletableFuture.completedFuture(null);
    };
    var graphUpdaterManager = new GraphUpdaterManager(
      new WriteToGraphCallbacks().with(WriteDomain.STREET, callback),
      RunnableUtils.NOOP,
      List.of(vehicleParkingUpdater)
    );
    graphUpdaterManager.startUpdaters();
    graphUpdaterManager.stop(false);
  }

  private void assertVehicleParkingNotLinked() {
    assertThat(graph.findVertices(VehicleParkingEntranceVertex.class)).isEmpty();
    assertThat(graph.findEdges(StreetVehicleParkingLink.class)).isEmpty();
    assertThat(graph.findEdges(VehicleParkingEdge.class)).isEmpty();
  }
}
