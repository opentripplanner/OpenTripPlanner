package org.opentripplanner.ext.ojp.mapping;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.opentripplanner.ext.ojp.mapping.TripResponseMapper.OptionalFeature.LEG_PROJECTIONS;
import static org.opentripplanner.ext.ojp.mapping.TripResponseMapper.OptionalFeature.TURN_DESCRIPTIONS;
import static org.opentripplanner.framework.io.FileUtils.assertFileEquals;
import static org.opentripplanner.framework.io.FileUtils.writeFile;

import jakarta.xml.bind.JAXBContext;
import jakarta.xml.bind.JAXBElement;
import jakarta.xml.bind.JAXBException;
import jakarta.xml.bind.Marshaller;
import java.io.File;
import java.io.StringWriter;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.locationtech.jts.geom.LineString;
import org.opentripplanner.api.model.transit.DefaultFeedIdMapper;
import org.opentripplanner.core.model.i18n.NonLocalizedString;
import org.opentripplanner.core.model.id.FeedScopedIdForTestFactory;
import org.opentripplanner.model.plan.Itinerary;
import org.opentripplanner.model.plan.PlanTestConstants;
import org.opentripplanner.model.plan.TestItineraryBuilder;
import org.opentripplanner.model.plan.TripPlan;
import org.opentripplanner.model.plan.leg.StreetLeg;
import org.opentripplanner.model.plan.walkstep.WalkStep;
import org.opentripplanner.ojp.schema.ojp.GuidanceAdviceEnumeration;
import org.opentripplanner.ojp.schema.ojp.LegStructure;
import org.opentripplanner.ojp.schema.ojp.LegTrackStructure;
import org.opentripplanner.ojp.schema.ojp.OJP;
import org.opentripplanner.ojp.schema.ojp.OJPTripDeliveryStructure;
import org.opentripplanner.ojp.schema.ojp.ResponseContextStructure;
import org.opentripplanner.ojp.schema.ojp.TripResultStructure;
import org.opentripplanner.ojp.schema.ojp.TripStructure;
import org.opentripplanner.ojp.schema.ojp.TurnActionEnumeration;
import org.opentripplanner.ojp.schema.siri.LocationStructure;
import org.opentripplanner.routing.api.response.RoutingResponse;
import org.opentripplanner.street.api.path.step.AbsoluteDirection;
import org.opentripplanner.street.api.path.step.RelativeDirection;
import org.opentripplanner.street.geometry.GeometryUtils;
import org.opentripplanner.street.geometry.WgsCoordinate;
import org.opentripplanner.test.support.ResourceLoader;
import org.opentripplanner.transit.model._data.TransitRepositoryForTest;
import org.opentripplanner.transit.model.network.Route;
import org.opentripplanner.transit.model.organization.Operator;

class TripResponseMapperTest implements PlanTestConstants {

  private static final ResourceLoader LOADER = ResourceLoader.of(TripResponseMapperTest.class);
  private static final File XML_FILE = LOADER.extTestResourceFile("trip-response.xml");
  private static final ZonedDateTime TIMESTAMP = ZonedDateTime.parse("2026-01-12T10:00:00Z");
  private static final LineString WALK_GEOMETRY = GeometryUtils.makeLineString(
    // x (longitude), y (latitude) pairs from stop A to stop B
    8.0,
    5.0,
    8.2,
    5.5,
    8.5,
    6.0
  );

  @Test
  void map() throws JAXBException {
    var ojp = map(itinerary(), Set.of());

    var xml = toXml(ojp);
    writeFile(XML_FILE, xml);
    assertFileEquals(xml, XML_FILE);
  }

  @Test
  void noLegTrackWithoutFeature() {
    var legs = legs(map(itineraryWithWalkGeometry(), Set.of()));

    assertNull(legs.get(0).getContinuousLeg().getLegTrack());
    assertNull(legs.get(1).getTimedLeg().getLegTrack());
  }

  @Test
  void transitLegTrackContainsAllCoordinates() {
    var itinerary = itinerary();
    var busLeg = itinerary.legs().get(1);

    var legs = legs(map(itinerary, Set.of(LEG_PROJECTIONS)));
    var legTrack = legs.get(1).getTimedLeg().getLegTrack();

    assertLegTrack(busLeg.legGeometry(), legTrack);
    assertEquals(busLeg.duration(), legTrack.getTrackSection().getFirst().getDuration());
  }

  @Test
  void streetLegTrackContainsAllCoordinates() {
    var itinerary = itineraryWithWalkGeometry();
    var walkLeg = itinerary.legs().getFirst();

    var legs = legs(map(itinerary, Set.of(LEG_PROJECTIONS)));
    var legTrack = legs.getFirst().getContinuousLeg().getLegTrack();

    assertLegTrack(WALK_GEOMETRY, legTrack);
    assertEquals(walkLeg.duration(), legTrack.getTrackSection().getFirst().getDuration());
  }

  @Test
  void streetLegWithoutGeometry() {
    var legs = legs(map(itinerary(), Set.of(LEG_PROJECTIONS)));

    assertNull(legs.getFirst().getContinuousLeg().getLegTrack());
  }

  @Test
  void streetLegWithWalkStepsHasPathGuidanceSections() {
    var steps = List.of(
      WalkStep.builder()
        .withStartLocation(new WgsCoordinate(5.0, 8.0))
        .withRelativeDirection(RelativeDirection.DEPART)
        .withAbsoluteDirection(AbsoluteDirection.EAST)
        .withDirectionText(new NonLocalizedString("Main Street"))
        .addDistance(100)
        .build(),
      WalkStep.builder()
        .withStartLocation(new WgsCoordinate(5.0, 8.2))
        .withRelativeDirection(RelativeDirection.LEFT)
        .withDirectionText(new NonLocalizedString("Side Street"))
        .addDistance(50)
        .build()
    );
    var itinerary = TestItineraryBuilder.newItinerary(A, T11_00)
      .walk(D3_m, B, steps)
      .bus(1, T11_05, T11_15, C)
      .walk(D2_m, D)
      .build();

    var sections = legs(map(itinerary, Set.of(TURN_DESCRIPTIONS)))
      .getFirst()
      .getContinuousLeg()
      .getPathGuidance()
      .getPathGuidanceSection();

    assertEquals(2, sections.size());

    var first = sections.get(0);
    assertEquals(TurnActionEnumeration.STRAIGHT___ON, first.getTurnAction());
    assertEquals(GuidanceAdviceEnumeration.ORIGIN, first.getGuidanceAdvice());
    assertEquals(90f, first.getAbsoluteBearing());
    assertEquals("Main Street", first.getTurnDescription().getText().getFirst().getValue());
    assertEquals(100, first.getTrackSection().getLength());

    var second = sections.get(1);
    assertEquals(TurnActionEnumeration.LEFT, second.getTurnAction());
    assertEquals(GuidanceAdviceEnumeration.TURN, second.getGuidanceAdvice());
    assertNull(second.getAbsoluteBearing());
    assertEquals(50, second.getTrackSection().getLength());
  }

  @Test
  void streetLegWithoutWalkStepsHasNoPathGuidance() {
    var legs = legs(map(itinerary(), Set.of(TURN_DESCRIPTIONS)));

    assertNull(legs.getFirst().getContinuousLeg().getPathGuidance());
  }

  @Test
  void roundaboutStepHasStayInRoundaboutGuidance() {
    var steps = List.of(
      WalkStep.builder()
        .withStartLocation(new WgsCoordinate(5.0, 8.0))
        .withRelativeDirection(RelativeDirection.CIRCLE_COUNTERCLOCKWISE)
        .withDirectionText(new NonLocalizedString("Roundabout"))
        .addDistance(30)
        .build()
    );
    var itinerary = TestItineraryBuilder.newItinerary(A, T11_00)
      .walk(D3_m, B, steps)
      .bus(1, T11_05, T11_15, C)
      .walk(D2_m, D)
      .build();

    var section = legs(map(itinerary, Set.of(TURN_DESCRIPTIONS)))
      .getFirst()
      .getContinuousLeg()
      .getPathGuidance()
      .getPathGuidanceSection()
      .getFirst();

    assertEquals(GuidanceAdviceEnumeration.STAY___IN___ROUNDABOUT, section.getGuidanceAdvice());
    assertNull(section.getTurnAction());
  }

  @Test
  void noPathGuidanceWithoutTurnDescriptionsFeature() {
    var steps = List.of(
      WalkStep.builder()
        .withStartLocation(new WgsCoordinate(5.0, 8.0))
        .withRelativeDirection(RelativeDirection.DEPART)
        .withDirectionText(new NonLocalizedString("Main Street"))
        .addDistance(100)
        .build()
    );
    var itinerary = TestItineraryBuilder.newItinerary(A, T11_00)
      .walk(D3_m, B, steps)
      .bus(1, T11_05, T11_15, C)
      .walk(D2_m, D)
      .build();

    var legs = legs(map(itinerary, Set.of()));

    assertNull(legs.getFirst().getContinuousLeg().getPathGuidance());
  }

  @Test
  void noTransfersForSingleTransitLeg() {
    // walk, bus, walk: the walk legs are access/egress, not transfers
    assertEquals(0, trip(map(itinerary(), Set.of())).getTransfers());
  }

  @Test
  void transfersBetweenTransitLegs() {
    var itinerary = TestItineraryBuilder.newItinerary(A, T11_00)
      .walk(D2_m, B)
      .bus(1, T11_05, T11_15, C)
      .walk(D2_m, D)
      .bus(2, T11_30, T11_50, E)
      .walk(D2_m, F)
      .build();

    assertEquals(1, trip(map(itinerary, Set.of())).getTransfers());
  }

  @Test
  void responseContextContainsDistinctOperatorsOfTransitLegs() {
    var op = operator("op1", "Bus Company");
    var itinerary = TestItineraryBuilder.newItinerary(A, T11_00)
      .walk(D2_m, B)
      .transit(routeWithOperator("1", op), "1", T11_05, T11_15, 5, 7, C, null, null, null)
      .walk(D2_m, D)
      .transit(routeWithOperator("2", op), "2", T11_30, T11_50, 5, 7, E, null, null, null)
      .walk(D2_m, F)
      .build();

    var operators = context(map(itinerary, Set.of())).getOperators().getOperator();

    // both legs use the same operator, so it is only listed once
    assertEquals(1, operators.size());
    assertEquals("F:op1", operators.getFirst().getOperatorRef().getValue());
    assertEquals("Bus Company", operators.getFirst().getOperatorName().getFirst().getValue());
  }

  @Test
  void responseContextListsOperatorsOfDifferentLegs() {
    var itinerary = TestItineraryBuilder.newItinerary(A, T11_00)
      .walk(D2_m, B)
      .transit(
        routeWithOperator("1", operator("op1", "Bus Company")),
        "1",
        T11_05,
        T11_15,
        5,
        7,
        C,
        null,
        null,
        null
      )
      .walk(D2_m, D)
      .transit(
        routeWithOperator("2", operator("op2", "Rail Company")),
        "2",
        T11_30,
        T11_50,
        5,
        7,
        E,
        null,
        null,
        null
      )
      .walk(D2_m, F)
      .build();

    var operators = context(map(itinerary, Set.of())).getOperators().getOperator();

    assertEquals(2, operators.size());
    assertEquals(
      Set.of("F:op1", "F:op2"),
      operators
        .stream()
        .map(o -> o.getOperatorRef().getValue())
        .collect(Collectors.toSet())
    );
  }

  @Test
  void responseContextOmitsLegsWithoutOperator() {
    // the default test routes have no operator
    var operators = context(map(itinerary(), Set.of())).getOperators().getOperator();

    assertTrue(operators.isEmpty());
  }

  @Test
  void datedJourneyContainsOperatorRef() {
    var itinerary = TestItineraryBuilder.newItinerary(A, T11_00)
      .walk(D3_m, B)
      .transit(
        routeWithOperator("1", operator("op1", "Bus Company")),
        "1",
        T11_05,
        T11_15,
        5,
        7,
        C,
        null,
        null,
        null
      )
      .walk(D2_m, D)
      .build();

    var timedLeg = legs(map(itinerary, Set.of())).get(1).getTimedLeg();

    assertEquals("F:op1", timedLeg.getService().getOperatorRef().getValue());
  }

  @Test
  void datedJourneyWithoutOperatorHasNoOperatorRef() {
    var timedLeg = legs(map(itinerary(), Set.of())).get(1).getTimedLeg();

    assertNull(timedLeg.getService().getOperatorRef());
  }

  private static void assertLegTrack(LineString expected, LegTrackStructure legTrack) {
    assertEquals(1, legTrack.getTrackSection().size());
    var positions = legTrack.getTrackSection().getFirst().getLinkProjection().getPosition();
    var expectedCoordinates = Arrays.stream(expected.getCoordinates())
      .map(c -> c.y + "," + c.x)
      .toList();
    var actualCoordinates = positions.stream().map(TripResponseMapperTest::latLon).toList();
    assertEquals(expectedCoordinates, actualCoordinates);
  }

  private static String latLon(LocationStructure l) {
    return l.getLatitude() + "," + l.getLongitude();
  }

  private static Itinerary itinerary() {
    return TestItineraryBuilder.newItinerary(A, T11_00)
      .walk(D3_m, B)
      .bus(1, T11_05, T11_15, C)
      .walk(D2_m, D)
      .build();
  }

  private static Itinerary itineraryWithWalkGeometry() {
    var itinerary = itinerary();
    var legs = itinerary
      .legs()
      .stream()
      .map(leg ->
        leg == itinerary.legs().getFirst()
          ? ((StreetLeg) leg).copyOf().withGeometry(WALK_GEOMETRY).build()
          : leg
      )
      .toList();
    return itinerary.copyOf().withLegs(legs).build();
  }

  private static OJP map(
    Itinerary itinerary,
    Set<TripResponseMapper.OptionalFeature> optionalFeatures
  ) {
    var tripPlan = new TripPlan(A, B, Instant.EPOCH, List.of(itinerary));
    var routingResponse = new RoutingResponse(tripPlan, null, null, null, null, null);
    var mapper = new TripResponseMapper(new DefaultFeedIdMapper(), optionalFeatures);
    return mapper.mapTripPlan(routingResponse, TIMESTAMP);
  }

  private static List<LegStructure> legs(OJP ojp) {
    return trip(ojp).getLeg();
  }

  private static TripStructure trip(OJP ojp) {
    return delivery(ojp)
      .getRest()
      .stream()
      .map(JAXBElement::getValue)
      .filter(TripResultStructure.class::isInstance)
      .map(TripResultStructure.class::cast)
      .findFirst()
      .orElseThrow()
      .getTrip();
  }

  private static ResponseContextStructure context(OJP ojp) {
    return delivery(ojp)
      .getRest()
      .stream()
      .map(JAXBElement::getValue)
      .filter(ResponseContextStructure.class::isInstance)
      .map(ResponseContextStructure.class::cast)
      .findFirst()
      .orElseThrow();
  }

  private static OJPTripDeliveryStructure delivery(OJP ojp) {
    return (OJPTripDeliveryStructure) ojp
      .getOJPResponse()
      .getServiceDelivery()
      .getAbstractFunctionalServiceDelivery()
      .getFirst()
      .getValue();
  }

  private static Operator operator(String id, String name) {
    return Operator.of(FeedScopedIdForTestFactory.id(id)).withName(name).build();
  }

  private static Route routeWithOperator(String id, Operator op) {
    return TransitRepositoryForTest.route(id).withOperator(op).build();
  }

  private static String toXml(OJP ojp) throws JAXBException {
    var marshaller = JAXBContext.newInstance(OJP.class).createMarshaller();
    marshaller.setProperty(Marshaller.JAXB_FORMATTED_OUTPUT, true);
    var writer = new StringWriter();
    marshaller.marshal(ojp, writer);
    return writer.toString();
  }
}
