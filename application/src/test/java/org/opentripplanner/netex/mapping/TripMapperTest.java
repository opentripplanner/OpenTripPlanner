package org.opentripplanner.netex.mapping;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.opentripplanner.netex.NetexTestDataSupport.createDatedServiceJourney;
import static org.opentripplanner.netex.NetexTestDataSupport.createOperatingDay;
import static org.opentripplanner.netex.mapping.MappingSupport.ID_FACTORY;
import static org.opentripplanner.netex.mapping.MappingSupport.createWrappedRef;

import com.google.common.collect.ArrayListMultimap;
import com.google.common.collect.Multimap;
import jakarta.xml.bind.JAXBElement;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.entur.netex2.model.AccessibilityAssessment;
import org.entur.netex2.model.AccessibilityLimitation;
import org.entur.netex2.model.AccessibilityLimitations_RelStructure;
import org.entur.netex2.model.DatedServiceJourney;
import org.entur.netex2.model.DirectionTypeEnumeration;
import org.entur.netex2.model.JourneyPattern;
import org.entur.netex2.model.JourneyPatternRefStructure;
import org.entur.netex2.model.JourneyPattern_VersionStructure;
import org.entur.netex2.model.LimitationStatusEnumeration;
import org.entur.netex2.model.LineRefStructure;
import org.entur.netex2.model.OperatingDay;
import org.entur.netex2.model.Route;
import org.entur.netex2.model.RouteRefStructure;
import org.entur.netex2.model.ServiceAlterationEnumeration;
import org.entur.netex2.model.ServiceJourney;
import org.entur.netex2.model.VehicleTypeRefStructure;
import org.junit.jupiter.api.Test;
import org.opentripplanner.core.model.accessibility.Accessibility;
import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.core.model.id.FeedScopedIdForTestFactory;
import org.opentripplanner.graph_builder.issue.api.DataImportIssue;
import org.opentripplanner.graph_builder.issue.api.DataImportIssueStore;
import org.opentripplanner.graph_builder.issue.service.DefaultDataImportIssueStore;
import org.opentripplanner.model.impl.TransitDataImportBuilder;
import org.opentripplanner.netex.index.hierarchy.HierarchicalMap;
import org.opentripplanner.netex.index.hierarchy.HierarchicalMapById;
import org.opentripplanner.transit.model._data.TransitRepositoryForTest;
import org.opentripplanner.transit.model.timetable.Direction;
import org.opentripplanner.transit.model.timetable.Trip;
import org.opentripplanner.transit.model.timetable.VehicleAssignment;
import org.opentripplanner.transit.service.SiteRepository;

class TripMapperTest {

  private static final String ROUTE_ID = "RUT:Route:1";
  private static final String SERVICE_JOURNEY_ID = NetexTestDataSample.SERVICE_JOURNEY_ID;
  private static final String JOURNEY_PATTERN_ID = "RUT:JourneyPattern:1";
  private static final FeedScopedId SERVICE_ID = FeedScopedIdForTestFactory.id("S001");
  private static final String VEHICLE_TYPE_REF = "RUT:VehicleType:1";
  private static final DataImportIssueStore ISSUE_STORE = DataImportIssueStore.NOOP;

  private static final JAXBElement<LineRefStructure> LINE_REF = MappingSupport.createWrappedRef(
    ROUTE_ID,
    LineRefStructure.class
  );

  @Test
  void mapTripWithWheelchairAccess() {
    var serviceJourney = createExampleServiceJourney();
    var wheelchairLimitation = LimitationStatusEnumeration.TRUE;
    var limitation = new AccessibilityLimitation();
    var limitations = new AccessibilityLimitations_RelStructure();
    var access = new AccessibilityAssessment();

    var transitBuilder = new TransitDataImportBuilder(new SiteRepository(), ISSUE_STORE);
    transitBuilder.getRoutes().add(TransitRepositoryForTest.route(ROUTE_ID).build());

    TripMapper tripMapper = new TripMapper(
      ID_FACTORY,
      ISSUE_STORE,
      transitBuilder.getOperatorsById(),
      transitBuilder.getRoutes(),
      new HierarchicalMapById<>(),
      new HierarchicalMap<>(),
      Map.of(SERVICE_JOURNEY_ID, SERVICE_ID),
      ArrayListMultimap.create(),
      new HierarchicalMapById<>()
    );

    limitation.withWheelchairAccess(wheelchairLimitation);
    limitations.withAccessibilityLimitation(limitation);
    access.withLimitations(limitations);
    serviceJourney.withAccessibilityAssessment(access);
    serviceJourney.setLineRef(LINE_REF);
    var trip = tripMapper.mapServiceJourney(serviceJourney, this::headsign);
    assertNotNull(trip, "trip must not be null");
    assertEquals(
      trip.getWheelchairBoarding(),
      Accessibility.POSSIBLE,
      "Wheelchair accessibility not possible on trip"
    );
  }

  @Test
  void mapTrip() {
    TransitDataImportBuilder transitBuilder = new TransitDataImportBuilder(
      new SiteRepository(),
      ISSUE_STORE
    );
    transitBuilder.getRoutes().add(TransitRepositoryForTest.route(ROUTE_ID).build());

    TripMapper tripMapper = new TripMapper(
      ID_FACTORY,
      ISSUE_STORE,
      transitBuilder.getOperatorsById(),
      transitBuilder.getRoutes(),
      new HierarchicalMapById<>(),
      new HierarchicalMap<>(),
      Map.of(SERVICE_JOURNEY_ID, SERVICE_ID),
      ArrayListMultimap.create(),
      new HierarchicalMapById<>()
    );

    ServiceJourney serviceJourney = createExampleServiceJourney();

    serviceJourney.setLineRef(LINE_REF);

    Trip trip = tripMapper.mapServiceJourney(serviceJourney, this::headsign);

    assertEquals(trip.getId(), ID_FACTORY.createId(SERVICE_JOURNEY_ID));
    assertNull(trip.getVehicleAssignment());
  }

  @Test
  void mapTripWithCanceledServiceDates() {
    var transitBuilder = new TransitDataImportBuilder(new SiteRepository(), ISSUE_STORE);
    transitBuilder.getRoutes().add(TransitRepositoryForTest.route(ROUTE_ID).build());

    var cancelledDay = LocalDate.of(2026, 12, 2);
    var plannedDay = cancelledDay.plusDays(1);
    var operatingDayById = new HierarchicalMapById<OperatingDay>();
    operatingDayById.add(createOperatingDay("OD-1", cancelledDay));
    operatingDayById.add(createOperatingDay("OD-2", plannedDay));
    Multimap<String, DatedServiceJourney> datedServiceJourneysBySJId = ArrayListMultimap.create();
    datedServiceJourneysBySJId.put(
      SERVICE_JOURNEY_ID,
      createDatedServiceJourney(
        "DSJ-1",
        "OD-1",
        SERVICE_JOURNEY_ID,
        ServiceAlterationEnumeration.CANCELLATION
      )
    );
    datedServiceJourneysBySJId.put(
      SERVICE_JOURNEY_ID,
      createDatedServiceJourney("DSJ-2", "OD-2", SERVICE_JOURNEY_ID)
    );

    var tripMapper = new TripMapper(
      ID_FACTORY,
      ISSUE_STORE,
      transitBuilder.getOperatorsById(),
      transitBuilder.getRoutes(),
      new HierarchicalMapById<>(),
      new HierarchicalMap<>(),
      Map.of(SERVICE_JOURNEY_ID, SERVICE_ID),
      datedServiceJourneysBySJId,
      operatingDayById
    );

    var serviceJourney = createExampleServiceJourney();
    serviceJourney.setLineRef(LINE_REF);

    var trip = tripMapper.mapServiceJourney(serviceJourney, this::headsign);

    assertTrue(trip.isNetexCanceledOrReplaced(cancelledDay));
    assertFalse(trip.isNetexCanceledOrReplaced(plannedDay));
  }

  @Test
  void mapTripWithVehicleTypeRef() {
    TransitDataImportBuilder transitBuilder = new TransitDataImportBuilder(
      new SiteRepository(),
      ISSUE_STORE
    );
    transitBuilder.getRoutes().add(TransitRepositoryForTest.route(ROUTE_ID).build());

    TripMapper tripMapper = new TripMapper(
      ID_FACTORY,
      ISSUE_STORE,
      transitBuilder.getOperatorsById(),
      transitBuilder.getRoutes(),
      new HierarchicalMapById<>(),
      new HierarchicalMap<>(),
      Map.of(SERVICE_JOURNEY_ID, SERVICE_ID),
      ArrayListMultimap.create(),
      new HierarchicalMapById<>()
    );

    ServiceJourney serviceJourney = createExampleServiceJourney();
    serviceJourney.setLineRef(LINE_REF);
    serviceJourney.setVehicleTypeRef(
      createWrappedRef(VEHICLE_TYPE_REF, VehicleTypeRefStructure.class)
    );

    Trip trip = tripMapper.mapServiceJourney(serviceJourney, this::headsign);

    assertEquals(new VehicleAssignment(null, VEHICLE_TYPE_REF), trip.getVehicleAssignment());
  }

  @Test
  void mapTripWithRouteRefViaJourneyPattern() {
    TransitDataImportBuilder transitBuilder = new TransitDataImportBuilder(
      new SiteRepository(),
      ISSUE_STORE
    );
    transitBuilder.getRoutes().add(TransitRepositoryForTest.route(ROUTE_ID).build());

    JourneyPattern journeyPattern = new JourneyPattern().withId(JOURNEY_PATTERN_ID);
    journeyPattern.setRouteRef(new RouteRefStructure().withRef(ROUTE_ID));

    ServiceJourney serviceJourney = createExampleServiceJourney();
    serviceJourney.setJourneyPatternRef(
      MappingSupport.createWrappedRef(JOURNEY_PATTERN_ID, JourneyPatternRefStructure.class)
    );

    Route netexRoute = new Route();
    netexRoute.setLineRef(LINE_REF);
    netexRoute.setId(ROUTE_ID);

    HierarchicalMapById<Route> routeById = new HierarchicalMapById<>();
    routeById.add(netexRoute);
    HierarchicalMapById<JourneyPattern_VersionStructure> journeyPatternById =
      new HierarchicalMapById<>();
    journeyPatternById.add(journeyPattern);

    TripMapper tripMapper = new TripMapper(
      ID_FACTORY,
      ISSUE_STORE,
      transitBuilder.getOperatorsById(),
      transitBuilder.getRoutes(),
      routeById,
      journeyPatternById,
      Map.of(SERVICE_JOURNEY_ID, SERVICE_ID),
      ArrayListMultimap.create(),
      new HierarchicalMapById<>()
    );

    Trip trip = tripMapper.mapServiceJourney(serviceJourney, this::headsign);

    assertEquals(trip.getId(), ID_FACTORY.createId("RUT:ServiceJourney:1"));
  }

  @Test
  void mapTripWithInvalidLineRefAddsIssue() {
    var issueStore = new DefaultDataImportIssueStore();
    var transitBuilder = new TransitDataImportBuilder(new SiteRepository(), issueStore);

    TripMapper tripMapper = new TripMapper(
      ID_FACTORY,
      issueStore,
      transitBuilder.getOperatorsById(),
      transitBuilder.getRoutes(),
      new HierarchicalMapById<>(),
      new HierarchicalMap<>(),
      Map.of(SERVICE_JOURNEY_ID, SERVICE_ID),
      ArrayListMultimap.create(),
      new HierarchicalMapById<>()
    );

    ServiceJourney serviceJourney = createExampleServiceJourney();
    serviceJourney.setLineRef(
      MappingSupport.createWrappedRef("RUT:Line:NONEXISTENT", LineRefStructure.class)
    );

    Trip trip = tripMapper.mapServiceJourney(serviceJourney, this::headsign);

    assertNull(trip, "trip must be null when lineRef is invalid");

    List<DataImportIssue> issues = issueStore.listIssues();
    assertEquals(1, issues.size());
    assertEquals("InvalidLineRef", issues.getFirst().getType());
  }

  @Test
  void directionFromServiceJourneyTakesPrecedence() {
    var trip = mapWithDirections(
      DirectionTypeEnumeration.INBOUND,
      DirectionTypeEnumeration.OUTBOUND,
      DirectionTypeEnumeration.CLOCKWISE
    );
    assertEquals(Direction.INBOUND, trip.getDirection());
  }

  @Test
  void directionFromJourneyPatternTakesPrecedenceOverRoute() {
    var trip = mapWithDirections(
      null,
      DirectionTypeEnumeration.OUTBOUND,
      DirectionTypeEnumeration.CLOCKWISE
    );
    assertEquals(Direction.OUTBOUND, trip.getDirection());
  }

  @Test
  void directionFromRoute() {
    var trip = mapWithDirections(null, null, DirectionTypeEnumeration.ANTICLOCKWISE);
    assertEquals(Direction.ANTICLOCKWISE, trip.getDirection());
  }

  @Test
  void directionUnknownWhenNotSet() {
    var trip = mapWithDirections(null, null, null);
    assertEquals(Direction.UNKNOWN, trip.getDirection());
  }

  /**
   * Maps a service journey that references a journey pattern, which in turn references a route,
   * with the given direction type set on each of the three entities.
   */
  private Trip mapWithDirections(
    DirectionTypeEnumeration serviceJourneyDirection,
    DirectionTypeEnumeration journeyPatternDirection,
    DirectionTypeEnumeration routeDirection
  ) {
    var transitBuilder = new TransitDataImportBuilder(new SiteRepository(), ISSUE_STORE);
    transitBuilder.getRoutes().add(TransitRepositoryForTest.route(ROUTE_ID).build());

    var netexRoute = new Route().withId(ROUTE_ID).withDirectionType(routeDirection);
    netexRoute.setLineRef(LINE_REF);
    var routeById = new HierarchicalMapById<Route>();
    routeById.add(netexRoute);

    var journeyPattern = new JourneyPattern()
      .withId(JOURNEY_PATTERN_ID)
      .withRouteRef(new RouteRefStructure().withRef(ROUTE_ID))
      .withDirectionType(journeyPatternDirection);
    var journeyPatternById = new HierarchicalMapById<JourneyPattern_VersionStructure>();
    journeyPatternById.add(journeyPattern);

    var tripMapper = new TripMapper(
      ID_FACTORY,
      ISSUE_STORE,
      transitBuilder.getOperatorsById(),
      transitBuilder.getRoutes(),
      routeById,
      journeyPatternById,
      Map.of(SERVICE_JOURNEY_ID, SERVICE_ID),
      ArrayListMultimap.create(),
      new HierarchicalMapById<>()
    );

    var serviceJourney = createExampleServiceJourney().withDirectionType(serviceJourneyDirection);

    var trip = tripMapper.mapServiceJourney(serviceJourney, this::headsign);
    assertNotNull(trip);
    return trip;
  }

  private ServiceJourney createExampleServiceJourney() {
    ServiceJourney serviceJourney = new ServiceJourney();
    serviceJourney.setId("RUT:ServiceJourney:1");
    serviceJourney.setDayTypes(NetexTestDataSample.createEveryDayRefs());
    serviceJourney.setJourneyPatternRef(
      createWrappedRef("RUT:JourneyPattern:1", JourneyPatternRefStructure.class)
    );
    return serviceJourney;
  }

  private String headsign() {
    return "To Destination";
  }
}
