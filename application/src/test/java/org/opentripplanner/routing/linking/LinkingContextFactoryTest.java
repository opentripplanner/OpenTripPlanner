package org.opentripplanner.routing.linking;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.opentripplanner.core.model.id.FeedScopedIdForTestFactory.id;

import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.model.GenericLocation;
import org.opentripplanner.routing.api.request.via.PassThroughViaLocation;
import org.opentripplanner.routing.api.request.via.ViaLocation;
import org.opentripplanner.routing.api.request.via.VisitViaLocation;
import org.opentripplanner.routing.api.response.InputField;
import org.opentripplanner.routing.api.response.RoutingErrorCode;
import org.opentripplanner.routing.error.RoutingValidationException;
import org.opentripplanner.routing.linking.internal.VertexCreationService;
import org.opentripplanner.street.geometry.WgsCoordinate;
import org.opentripplanner.street.graph.Graph;
import org.opentripplanner.street.linking.TemporaryVerticesContainer;
import org.opentripplanner.street.model.StreetMode;
import org.opentripplanner.street.model.StreetModelForTest;
import org.opentripplanner.street.model.StreetTraversalPermission;
import org.opentripplanner.street.model.edge.Edge;
import org.opentripplanner.street.model.edge.StreetStationCentroidLink;
import org.opentripplanner.street.model.vertex.StationCentroidVertex;
import org.opentripplanner.street.model.vertex.TemporaryStreetLocation;
import org.opentripplanner.street.model.vertex.TransitStopVertex;
import org.opentripplanner.street.model.vertex.Vertex;
import org.opentripplanner.street.search.TraverseMode;
import org.opentripplanner.transit.dataimport.TimetableDataImport;
import org.opentripplanner.transit.model._data.TransitRepositoryForTest;
import org.opentripplanner.transit.model.site.MultiModalStation;
import org.opentripplanner.transit.model.site.RegularStop;
import org.opentripplanner.transit.model.site.Station;
import org.opentripplanner.transit.repository.DefaultTimetableRepository;
import org.opentripplanner.transit.service.DefaultTransitService;
import org.opentripplanner.transit.service.SiteRepository;
import org.opentripplanner.transit.service.TransitRepository;
import org.opentripplanner.transit.service.TransitService;
import org.opentripplanner.transit.service.TransitServiceResolver;

class LinkingContextFactoryTest {

  private static final WgsCoordinate CENTER = new WgsCoordinate(0, 0);
  private static final WgsCoordinate RIGHT = new WgsCoordinate(0, 1);
  private static final WgsCoordinate TOP = new WgsCoordinate(1, 0);
  private static final WgsCoordinate DISTANT = new WgsCoordinate(70, 70);
  private static final int DISTANCE = 20;

  /** A location on the street edge between CENTER and RIGHT. */
  private static final GenericLocation ON_CENTER_RIGHT_EDGE = GenericLocation.fromCoordinate(
    0,
    0.5
  );
  /** A location on the street edge between RIGHT and TOP. */
  private static final GenericLocation ON_RIGHT_TOP_EDGE = GenericLocation.fromCoordinate(0.5, 0.5);
  private static final ViaLocation PASS_THROUGH_VIA = new PassThroughViaLocation(
    null,
    List.of(id("B"))
  );

  private static final FeedScopedId ALPHA_ID = id("alpha");
  private static final FeedScopedId OMEGA_ID = id("omega");

  private final TransitRepositoryForTest testModel = TransitRepositoryForTest.of();

  private final Station stationAlpha = testModel
    .station("alpha")
    .withId(ALPHA_ID)
    .withCoordinate(CENTER)
    .withShouldRouteToCentroid(true)
    .build();

  private final Station stationOmega = testModel
    .station("omega")
    .withId(OMEGA_ID)
    .withCoordinate(CENTER.moveEastMeters(DISTANCE))
    .build();
  private final MultiModalStation multiModalStation = testModel
    .multiModalStation("MultiModal")
    .withCoordinate(CENTER.moveEastMeters(DISTANCE))
    .withChildStations(List.of(stationAlpha))
    .build();

  private final RegularStop stopA = testModel
    .stop("A")
    .withCoordinate(CENTER.moveEastMeters(DISTANCE))
    .build();
  private final RegularStop stopB = testModel
    .stop("B")
    .withCoordinate(CENTER.moveSouthMeters(DISTANCE))
    .build();
  private final RegularStop stopC = testModel
    .stop("C")
    .withParentStation(stationOmega)
    .withCoordinate(CENTER.moveWestMeters(DISTANCE))
    .build();
  private final RegularStop stopD = testModel
    .stop("D")
    .withParentStation(stationOmega)
    .withCoordinate(CENTER.moveNorthMeters(DISTANCE))
    .build();
  private final SiteRepository siteRepository = testModel
    .siteRepositoryBuilder()
    .withRegularStops(List.of(stopA, stopB, stopC, stopD))
    .withStation(stationAlpha)
    .withStation(stationOmega)
    .withMultiModalStation(multiModalStation)
    .build();

  private final TransitService transitService = new DefaultTransitService(
    new TransitRepository(siteRepository),
    DefaultTimetableRepository.scheduledOnly(new TimetableDataImport().toScheduledTimetableData())
  );
  private final Graph graph = buildGraph(stationAlpha, stopA, stopB, stopC, stopD);
  private final VertexCreationService vertexCreationService = new VertexCreationService(
    VertexLinkerTestFactory.of(graph)
  );
  private final LinkingContextFactory linkingContextFactory = new LinkingContextFactory(
    graph,
    vertexCreationService,
    new TransitServiceResolver(transitService)
  );

  @Test
  void coordinates() {
    var container = new TemporaryVerticesContainer();
    var from = GenericLocation.fromCoordinate(stopA.getLat(), stopA.getLon());
    var to = GenericLocation.fromCoordinate(stopD.getLat(), stopD.getLon());
    var request = LinkingContextRequest.of()
      .withFrom(from)
      .withTo(to)
      .withDirectMode(StreetMode.WALK)
      .build();
    var linkingContext = linkingContextFactory.create(container, request);
    assertThat(linkingContext.fromVertices()).hasSize(1);
    assertThat(linkingContext.toVertices()).hasSize(1);
  }

  @Test
  void stopId() {
    var container = new TemporaryVerticesContainer();
    var from = stopToLocation(stopA);
    var to = stopToLocation(stopB);
    var request = LinkingContextRequest.of()
      .withFrom(from)
      .withTo(to)
      .withDirectMode(StreetMode.WALK)
      .build();
    var linkingContext = linkingContextFactory.create(container, request);
    assertEquals(stopA, toStop(linkingContext.fromVertices()));
    assertEquals(stopB, toStop(linkingContext.toVertices()));
  }

  @Test
  void stopIdNoStreet() {
    var container = new TemporaryVerticesContainer();
    var from = stopToLocation(stopA);
    var to = stopToLocation(stopB);
    var request = LinkingContextRequest.of()
      .withFrom(from)
      .withTo(to)
      .withDirectMode(StreetMode.NOT_SET)
      .build();
    var linkingContext = linkingContextFactory.create(container, request);

    assertEquals(stopA, toStop(linkingContext.fromStopVertices()));
    assertEquals(stopB, toStop(linkingContext.toStopVertices()));
  }

  @Test
  void stationId() {
    var container = new TemporaryVerticesContainer();
    var from = GenericLocation.fromStopId(
      new FeedScopedId(OMEGA_ID.getFeedId(), OMEGA_ID.getId()),
      "station"
    );
    var request = LinkingContextRequest.of()
      .withFrom(from)
      .withTo(stopToLocation(stopB))
      .withDirectMode(StreetMode.WALK)
      .build();
    var linkingContext = linkingContextFactory.create(container, request);
    assertThat(toStops(linkingContext.fromVertices())).containsExactly(stopC, stopD);
  }

  @Test
  void stationCentroidForCar() {
    var container = new TemporaryVerticesContainer();
    String label1 = stationAlpha.getName().toString();
    var from = GenericLocation.fromStopId(
      new FeedScopedId(stationAlpha.getId().getFeedId(), stationAlpha.getId().getId()),
      label1
    );
    String label = multiModalStation.getName().toString();
    var to = GenericLocation.fromStopId(
      new FeedScopedId(multiModalStation.getId().getFeedId(), multiModalStation.getId().getId()),
      label
    );
    var request = LinkingContextRequest.of()
      .withFrom(from)
      .withTo(to)
      .withDirectMode(StreetMode.CAR)
      .build();
    var linkingContext = linkingContextFactory.create(container, request);
    var fromVertices = linkingContext.fromVertices();
    var fromVertex = fromVertices.iterator().next();
    assertEquals(stationAlpha.getCoordinate(), fromVertex.toWgsCoordinate());
    var fromOutgoing = fromVertex.getOutgoing();
    assertTrue(outgoingEdgeIsTraversableWith(fromOutgoing, TraverseMode.CAR));

    var toVertices = linkingContext.toVertices();
    var toVertex = toVertices.iterator().next();
    assertEquals(multiModalStation.getCoordinate(), toVertex.toWgsCoordinate());
    var toIncoming = toVertex.getIncoming();
    assertTrue(incomingEdgeIsTraversableWith(toIncoming, TraverseMode.CAR));
  }

  @Test
  void centroid() {
    var container = new TemporaryVerticesContainer();
    var from = GenericLocation.fromStopId(
      new FeedScopedId(ALPHA_ID.getFeedId(), ALPHA_ID.getId()),
      "station"
    );
    var request = LinkingContextRequest.of()
      .withFrom(from)
      .withTo(stopToLocation(stopB))
      .withDirectMode(StreetMode.WALK)
      .build();
    var linkingContext = linkingContextFactory.create(container, request);
    var fromVertices = List.copyOf(linkingContext.fromVertices());
    assertThat(fromVertices).hasSize(1);

    var station = ((StationCentroidVertex) fromVertices.getFirst()).getId();
    assertEquals(station, this.stationAlpha.getId());
  }

  @Test
  void locationsShouldBeRoutableWithTheGivenModes() {
    try (var container = new TemporaryVerticesContainer()) {
      var from = GenericLocation.fromCoordinate(0.5, 0.5);
      var to = GenericLocation.fromCoordinate(0.6, 0.4);
      var via = visitVia(GenericLocation.fromCoordinate(0.4, 0.6));
      var request = LinkingContextRequest.of()
        .withFrom(from)
        .withTo(to)
        .withViaLocations(List.of(via))
        .withDirectMode(StreetMode.WALK)
        .withAccessMode(StreetMode.CAR)
        .withTransferMode(StreetMode.CAR)
        .withEgressMode(StreetMode.CAR)
        .build();
      var subject = linkingContextFactory.create(container, request);

      var fromVertices = subject.fromVertices();
      assertThat(fromVertices).hasSize(1);
      var fromVertex = fromVertices.iterator().next();
      var fromOutgoing = fromVertex.getOutgoing();
      var fromIncoming = fromVertex.getIncoming();
      assertThat(fromOutgoing).hasSize(2);
      assertThat(fromIncoming).hasSize(0);

      // Both direct and access mode should be possible to use from the origin vertex
      assertTrue(outgoingEdgeIsTraversableWith(fromOutgoing, TraverseMode.WALK));
      assertTrue(outgoingEdgeIsTraversableWith(fromOutgoing, TraverseMode.CAR));
      assertFalse(outgoingEdgeIsTraversableWith(fromOutgoing, TraverseMode.BICYCLE));

      var toVertices = subject.toVertices();
      assertThat(toVertices).hasSize(1);
      var toVertex = toVertices.iterator().next();
      var toIncoming = toVertex.getIncoming();
      var toOutgoing = toVertex.getOutgoing();
      assertThat(toIncoming).hasSize(2);
      assertThat(toOutgoing).hasSize(0);

      // Both direct and egress mode should be possible to use to reach the destination vertex
      assertTrue(incomingEdgeIsTraversableWith(toIncoming, TraverseMode.WALK));
      assertTrue(incomingEdgeIsTraversableWith(toIncoming, TraverseMode.CAR));
      assertFalse(incomingEdgeIsTraversableWith(toIncoming, TraverseMode.BICYCLE));

      var viaVertices = subject.findViaVertices(via.coordinateLocation());
      assertThat(viaVertices).hasSize(1);
      var viaVertex = viaVertices.iterator().next();
      var viaIncoming = viaVertex.getIncoming();
      var viaOutgoing = viaVertex.getOutgoing();
      assertThat(viaIncoming).hasSize(2);
      assertThat(viaOutgoing).hasSize(2);

      // Both direct and transfer mode should be possible to use from and to the via vertex
      assertTrue(incomingEdgeIsTraversableWith(viaIncoming, TraverseMode.WALK));
      assertTrue(incomingEdgeIsTraversableWith(viaIncoming, TraverseMode.CAR));
      assertFalse(incomingEdgeIsTraversableWith(viaIncoming, TraverseMode.BICYCLE));
      assertTrue(outgoingEdgeIsTraversableWith(viaOutgoing, TraverseMode.WALK));
      assertTrue(outgoingEdgeIsTraversableWith(viaOutgoing, TraverseMode.CAR));
      assertFalse(outgoingEdgeIsTraversableWith(viaOutgoing, TraverseMode.BICYCLE));
    }
  }

  @Test
  void verticesShouldInheritNamesFromLocations() {
    try (var container = new TemporaryVerticesContainer()) {
      var from = GenericLocation.fromCoordinate(0.5, 0.5, "First");
      var via = visitVia(GenericLocation.fromCoordinate(0.4, 0.6, "Second"));
      var to = GenericLocation.fromCoordinate(0.6, 0.4, "Third");
      var request = LinkingContextRequest.of()
        .withFrom(from)
        .withTo(to)
        .withViaLocations(List.of(via))
        .withDirectMode(StreetMode.WALK)
        .build();
      var locale = Locale.ENGLISH;
      var subject = linkingContextFactory.create(container, request);

      var fromVertex = subject.fromVertices().iterator().next();
      assertEquals("First", fromVertex.getName().toString(locale));

      var viaVertex = subject.findViaVertices(via.coordinateLocation()).iterator().next();
      assertEquals("Second", viaVertex.getName().toString(locale));

      var toVertex = subject.toVertices().iterator().next();
      assertEquals("Third", toVertex.getName().toString(locale));
    }
  }

  @Test
  void verticesShouldHaveDefaultNames() {
    try (var container = new TemporaryVerticesContainer()) {
      var from = GenericLocation.fromCoordinate(0.5, 0.5);
      var to = GenericLocation.fromCoordinate(0.6, 0.4);
      var via = visitVia(GenericLocation.fromCoordinate(0.4, 0.6));
      var request = LinkingContextRequest.of()
        .withFrom(from)
        .withTo(to)
        .withViaLocations(List.of(via))
        .withDirectMode(StreetMode.WALK)
        .build();
      var locale = Locale.ENGLISH;
      var subject = linkingContextFactory.create(container, request);

      var fromVertex = subject.fromVertices().iterator().next();
      assertEquals("Origin", fromVertex.getName().toString(locale));

      var toVertex = subject.toVertices().iterator().next();
      assertEquals("Destination", toVertex.getName().toString(locale));

      var viaVertex = subject.findViaVertices(via.coordinateLocation()).iterator().next();
      assertEquals("Via location", viaVertex.getName().toString(locale));
    }
  }

  @Test
  void locationNotFoundException() {
    // Coordinate not found (but in bounds)
    var container = new TemporaryVerticesContainer();
    var from = GenericLocation.fromCoordinate(65, 65);
    var to = GenericLocation.fromCoordinate(0.0, 1.0);
    var viaRequest = LinkingContextRequest.of()
      .withFrom(from)
      .withTo(to)
      .withDirectMode(StreetMode.WALK)
      .build();
    var exception = assertThrows(RoutingValidationException.class, () ->
      linkingContextFactory.create(container, viaRequest)
    );
    container.close();
    assertThat(exception.getRoutingErrors()).hasSize(1);
    var viaError = exception.getRoutingErrors().getFirst();
    assertEquals(InputField.FROM_PLACE, viaError.inputField);
    assertEquals(RoutingErrorCode.LOCATION_NOT_FOUND, viaError.code);
  }

  @Test
  void locationOutsideBoundsException() {
    var container = new TemporaryVerticesContainer();
    var request = LinkingContextRequest.of()
      .withFrom(GenericLocation.fromCoordinate(80, 80))
      .withTo(GenericLocation.fromCoordinate(85, 85))
      .withViaLocations(List.of(visitVia(GenericLocation.fromCoordinate(87.0, 87.0, "Via1"))))
      .withDirectMode(StreetMode.WALK)
      .build();
    var exception = assertThrows(RoutingValidationException.class, () ->
      linkingContextFactory.create(container, request)
    );
    container.close();

    assertThat(exception.getRoutingErrors()).hasSize(3);
    var fromError = exception.getRoutingErrors().get(0);
    assertEquals(InputField.FROM_PLACE, fromError.inputField);
    assertEquals(RoutingErrorCode.OUTSIDE_BOUNDS, fromError.code);
    var toError = exception.getRoutingErrors().get(1);
    assertEquals(InputField.TO_PLACE, toError.inputField);
    assertEquals(RoutingErrorCode.OUTSIDE_BOUNDS, toError.code);
    var viaError = exception.getRoutingErrors().get(2);
    assertEquals(InputField.INTERMEDIATE_PLACE, viaError.inputField);
    assertEquals(RoutingErrorCode.OUTSIDE_BOUNDS, viaError.code);
  }

  @Test
  void walkingBetterThanTransitException() {
    var container = new TemporaryVerticesContainer();
    var sameLocation = GenericLocation.fromCoordinate(0.0, 0.0);
    var request = LinkingContextRequest.of()
      .withFrom(sameLocation)
      .withTo(sameLocation)
      .withDirectMode(StreetMode.WALK)
      .build();
    var exception = assertThrows(RoutingValidationException.class, () ->
      linkingContextFactory.create(container, request)
    );
    container.close();

    assertThat(exception.getRoutingErrors()).hasSize(1);
    var fromError = exception.getRoutingErrors().getFirst();
    assertNull(fromError.inputField);
    assertEquals(RoutingErrorCode.WALKING_BETTER_THAN_TRANSIT, fromError.code);
  }

  private static List<Arguments> viaLocationsAllowingSameOriginAndDestinationCases() {
    return List.of(
      Arguments.of("visit via coordinate", visitVia(ON_CENTER_RIGHT_EDGE)),
      Arguments.of("visit via stop", new VisitViaLocation(null, null, List.of(id("B")), null)),
      Arguments.of("pass-through", PASS_THROUGH_VIA)
    );
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("viaLocationsAllowingSameOriginAndDestinationCases")
  void originAndDestinationCanBeAtSameLocationWithVia(String name, ViaLocation via) {
    try (var container = new TemporaryVerticesContainer()) {
      // A round trip, the origin and destination are equal but separate objects
      var from = GenericLocation.fromCoordinate(0.5, 0.5);
      var to = GenericLocation.fromCoordinate(0.5, 0.5);
      var request = LinkingContextRequest.of()
        .withFrom(from)
        .withTo(to)
        .withViaLocations(List.of(via))
        .withDirectMode(StreetMode.WALK)
        .build();
      var subject = linkingContextFactory.create(container, request);

      // The origin and destination vertices should be linked in their own directions
      assertThat(subject.fromVertices()).hasSize(1);
      var fromVertex = subject.fromVertices().iterator().next();
      assertThat(fromVertex.getOutgoing()).isNotEmpty();
      assertThat(fromVertex.getIncoming()).isEmpty();
      assertThat(subject.toVertices()).hasSize(1);
      var toVertex = subject.toVertices().iterator().next();
      assertThat(toVertex.getIncoming()).isNotEmpty();
      assertThat(toVertex.getOutgoing()).isEmpty();
    }
  }

  @Test
  void originAndDestinationCanBeAtSameStopWithVia() {
    try (var container = new TemporaryVerticesContainer()) {
      var request = LinkingContextRequest.of()
        .withFrom(stopToLocation(stopA))
        .withTo(stopToLocation(stopA))
        .withViaLocations(List.of(PASS_THROUGH_VIA))
        .withDirectMode(StreetMode.WALK)
        .build();
      var subject = linkingContextFactory.create(container, request);

      assertEquals(stopA, toStop(subject.fromVertices()));
      assertEquals(stopA, toStop(subject.toVertices()));
    }
  }

  @Test
  void locationsSeparatedByViaWithoutCoordinateCanBeAtSameLocation() {
    try (var container = new TemporaryVerticesContainer()) {
      var request = LinkingContextRequest.of()
        .withFrom(ON_RIGHT_TOP_EDGE)
        .withTo(ON_CENTER_RIGHT_EDGE)
        .withViaLocations(List.of(PASS_THROUGH_VIA, visitVia(ON_RIGHT_TOP_EDGE)))
        .withDirectMode(StreetMode.WALK)
        .build();

      var subject = linkingContextFactory.create(container, request);

      assertThat(subject.fromVertices()).hasSize(1);
      assertThat(subject.toVertices()).hasSize(1);
    }
  }

  @Test
  void sameViaLocationCanBeVisitedMoreThanOnce() {
    try (var container = new TemporaryVerticesContainer()) {
      var via = visitVia(ON_CENTER_RIGHT_EDGE);
      var request = LinkingContextRequest.of()
        .withFrom(ON_RIGHT_TOP_EDGE)
        .withTo(ON_RIGHT_TOP_EDGE)
        .withViaLocations(List.of(via, PASS_THROUGH_VIA, via))
        .withDirectMode(StreetMode.WALK)
        .build();

      var subject = linkingContextFactory.create(container, request);

      assertThat(subject.findViaVertices(via.coordinateLocation())).hasSize(1);
    }
  }

  private static List<Arguments> adjacentLocationsAtSameLocationCases() {
    var sameStop = GenericLocation.fromStopId(id("A"));
    var sameVia = visitVia(ON_CENTER_RIGHT_EDGE);
    return List.of(
      Arguments.of("same stop as origin and destination", sameStop, List.of(), sameStop),
      Arguments.of(
        "origin and first via",
        ON_RIGHT_TOP_EDGE,
        List.of(visitVia(ON_RIGHT_TOP_EDGE), PASS_THROUGH_VIA),
        ON_CENTER_RIGHT_EDGE
      ),
      Arguments.of(
        "two adjacent vias",
        ON_RIGHT_TOP_EDGE,
        List.of(sameVia, sameVia),
        ON_RIGHT_TOP_EDGE
      ),
      Arguments.of(
        "last via and destination",
        ON_RIGHT_TOP_EDGE,
        List.of(PASS_THROUGH_VIA, visitVia(ON_CENTER_RIGHT_EDGE)),
        ON_CENTER_RIGHT_EDGE
      )
    );
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("adjacentLocationsAtSameLocationCases")
  void adjacentLocationsAtSameLocationShouldThrow(
    String name,
    GenericLocation from,
    List<ViaLocation> viaLocations,
    GenericLocation to
  ) {
    var container = new TemporaryVerticesContainer();
    var request = LinkingContextRequest.of()
      .withFrom(from)
      .withTo(to)
      .withViaLocations(viaLocations)
      .withDirectMode(StreetMode.WALK)
      .build();
    var exception = assertThrows(RoutingValidationException.class, () ->
      linkingContextFactory.create(container, request)
    );
    container.close();

    assertThat(exception.getRoutingErrors()).hasSize(1);
    assertEquals(
      RoutingErrorCode.WALKING_BETTER_THAN_TRANSIT,
      exception.getRoutingErrors().getFirst().code
    );
  }

  @Test
  void nonExistingPlaceIdWithCoordinatesShouldFallbackToCoordinates() {
    var container = new TemporaryVerticesContainer();
    var nonExistingStopId = new FeedScopedId("F", "NonExistingStop");

    // Create locations with both a non-existing stop ID and valid coordinates
    var from = GenericLocation.fromStopIdWithFallback(
      nonExistingStopId,
      stopA.getLat(),
      stopA.getLon(),
      "From"
    );
    var to = GenericLocation.fromStopIdWithFallback(
      new FeedScopedId("F", "AnotherNonExisting"),
      stopD.getLat(),
      stopD.getLon(),
      "To"
    );

    var request = LinkingContextRequest.of()
      .withFrom(from)
      .withTo(to)
      .withDirectMode(StreetMode.WALK)
      .build();

    // This should NOT throw an exception - it should fall back to using coordinates
    var linkingContext = linkingContextFactory.create(container, request);

    // Verify that vertices were created from the coordinates
    var fromVertices = linkingContext.fromVertices();
    assertThat(fromVertices).hasSize(1);
    assertTemporaryVertexOnStop(fromVertices.stream().findFirst().get(), stopA);

    var toVertices = linkingContext.toVertices();
    assertThat(toVertices).hasSize(1);
    assertTemporaryVertexOnStop(toVertices.stream().findFirst().get(), stopD);

    container.close();
  }

  private static Graph buildGraph(Station station, RegularStop... stops) {
    var graph = new Graph();
    var left = StreetModelForTest.intersectionVertex(CENTER.asJtsCoordinate());
    var right = StreetModelForTest.intersectionVertex(RIGHT.asJtsCoordinate());
    var top = StreetModelForTest.intersectionVertex(TOP.asJtsCoordinate());
    // This is so we can test location not found exception
    var distant = StreetModelForTest.intersectionVertex(DISTANT.asJtsCoordinate());
    StreetModelForTest.streetEdge(left, right, StreetTraversalPermission.PEDESTRIAN);
    StreetModelForTest.streetEdge(left, right, StreetTraversalPermission.CAR);
    StreetModelForTest.streetEdge(left, right, StreetTraversalPermission.BICYCLE);
    StreetModelForTest.streetEdge(right, top, StreetTraversalPermission.PEDESTRIAN);
    StreetModelForTest.streetEdge(right, top, StreetTraversalPermission.CAR);
    StreetModelForTest.streetEdge(right, top, StreetTraversalPermission.BICYCLE);
    graph.addVertex(left);
    graph.addVertex(right);
    graph.addVertex(top);
    graph.addVertex(distant);
    var centroidVertex = new StationCentroidVertex(
      station.getId(),
      station.getName(),
      station.getCoordinate()
    );
    graph.addVertex(centroidVertex);
    StreetStationCentroidLink.createStreetStationLink(centroidVertex, left);
    Arrays.stream(stops).forEach(s -> {
      graph.addVertex(TransitStopVertex.of().withId(s.getId()).withPoint(s.getGeometry()).build());
      var vertex = StreetModelForTest.intersectionVertex(s.getCoordinate().asJtsCoordinate());
      StreetModelForTest.streetEdge(vertex, left);
      graph.addVertex(vertex);
    });
    graph.index();
    graph.calculateConvexHull();
    return graph;
  }

  private static VisitViaLocation visitVia(GenericLocation location) {
    return new VisitViaLocation(location.label(), null, List.of(), location.wgsCoordinate());
  }

  private void assertTemporaryVertexOnStop(Vertex vertex, RegularStop stop) {
    assertThat(vertex).isInstanceOf(TemporaryStreetLocation.class);
    assertEquals(stop.getLat(), vertex.getLat(), 0.0001);
    assertEquals(stop.getLon(), vertex.getLon(), 0.0001);
  }

  private RegularStop toStop(Set<? extends Vertex> fromVertices) {
    assertThat(fromVertices).hasSize(1);
    var id = ((TransitStopVertex) List.copyOf(fromVertices).getFirst()).getId();
    return siteRepository.getRegularStop(id);
  }

  private Set<RegularStop> toStops(Set<? extends Vertex> fromVertices) {
    return fromVertices
      .stream()
      .map(v -> ((TransitStopVertex) v).getId())
      .map(siteRepository::getRegularStop)
      .collect(Collectors.toUnmodifiableSet());
  }

  private GenericLocation stopToLocation(RegularStop s) {
    String label = s.getName().toString();
    return GenericLocation.fromStopId(
      new FeedScopedId(s.getId().getFeedId(), s.getId().getId()),
      label
    );
  }

  private boolean outgoingEdgeIsTraversableWith(Collection<Edge> edges, TraverseMode mode) {
    return edges.stream().anyMatch(outgoing ->
      outgoing
        .getToVertex()
        .getOutgoingStreetEdges()
        .stream()
        .anyMatch(edge -> edge.canTraverse(mode))
    );
  }

  private boolean incomingEdgeIsTraversableWith(Collection<Edge> edges, TraverseMode mode) {
    return edges.stream().anyMatch(incoming ->
      incoming
        .getFromVertex()
        .getIncomingStreetEdges()
        .stream()
        .anyMatch(edge -> edge.canTraverse(mode))
    );
  }
}
