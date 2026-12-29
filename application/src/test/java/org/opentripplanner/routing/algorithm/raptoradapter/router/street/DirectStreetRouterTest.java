package org.opentripplanner.routing.algorithm.raptoradapter.router.street;

import static com.google.common.truth.Truth.assertThat;
import static java.util.Map.entry;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.params.provider.Arguments.of;
import static org.opentripplanner.core.model.id.FeedScopedIdForTestFactory.id;
import static org.opentripplanner.street.model.StreetMode.WALK;
import static org.opentripplanner.street.model.StreetModelForTest.intersectionVertex;
import static org.opentripplanner.street.model.StreetModelForTest.streetEdge;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.locationtech.jts.geom.Coordinate;
import org.opentripplanner.core.model.i18n.I18NString;
import org.opentripplanner.model.GenericLocation;
import org.opentripplanner.model.plan.Itinerary;
import org.opentripplanner.model.plan.ItinerarySummarizer;
import org.opentripplanner.model.plan.leg.ViaLocationType;
import org.opentripplanner.routing.api.request.RouteRequest;
import org.opentripplanner.routing.api.request.request.StreetRequest;
import org.opentripplanner.routing.api.request.via.PassThroughViaLocation;
import org.opentripplanner.routing.api.request.via.ViaLocation;
import org.opentripplanner.routing.api.request.via.VisitViaLocation;
import org.opentripplanner.routing.linking.LinkingContext;
import org.opentripplanner.standalone.api.TestServerContext;
import org.opentripplanner.street.geometry.WgsCoordinate;
import org.opentripplanner.street.graph.Graph;
import org.opentripplanner.street.model.StreetMode;
import org.opentripplanner.street.model.edge.TemporaryFreeEdge;
import org.opentripplanner.street.model.vertex.IntersectionVertex;
import org.opentripplanner.street.model.vertex.TemporaryStreetLocation;
import org.opentripplanner.transit.dataimport.TimetableDataImport;
import org.opentripplanner.transit.service.TransitRepository;

class DirectStreetRouterTest {

  private static final Instant TIME = Instant.parse("2026-05-12T20:30:00Z");

  private static final IntersectionVertex FROM = intersectionVertex("from", 59.9, 10.7);
  private static final IntersectionVertex VIA_1 = intersectionVertex("via1", 59.9005, 10.7005);
  private static final IntersectionVertex VIA_2 = intersectionVertex("via2", 59.9008, 10.7008);
  private static final IntersectionVertex TO = intersectionVertex("to", 59.901, 10.701);

  private static final GenericLocation FROM_LOCATION = GenericLocation.fromCoordinate(59.9, 10.7);
  private static final GenericLocation TO_LOCATION = GenericLocation.fromCoordinate(59.901, 10.701);
  private static final VisitViaLocation FIRST_VIA = new VisitViaLocation(
    "via1",
    Duration.ZERO,
    List.of(),
    new WgsCoordinate(59.9005, 10.7005)
  );
  private static final VisitViaLocation SECOND_VIA = new VisitViaLocation(
    "via2",
    Duration.ofMinutes(30),
    List.of(),
    new WgsCoordinate(59.9008, 10.7008)
  );

  /// A via location linked next to VIA_1 with a temporary vertex, like it is linked for a request.
  private static final VisitViaLocation LINKED_VIA = new VisitViaLocation(
    "linked",
    Duration.ZERO,
    List.of(),
    new WgsCoordinate(59.9005, 10.7006)
  );
  private static final TemporaryStreetLocation LINKED_VIA_VERTEX = new TemporaryStreetLocation(
    new Coordinate(10.7006, 59.9005),
    I18NString.of("linked")
  );

  private static final LinkingContext LINKING_CONTEXT = new LinkingContext(
    Map.ofEntries(
      entry(FROM_LOCATION, Set.of(FROM)),
      entry(FIRST_VIA.coordinateLocation(), Set.of(VIA_1)),
      entry(SECOND_VIA.coordinateLocation(), Set.of(VIA_2)),
      entry(LINKED_VIA.coordinateLocation(), Set.of(LINKED_VIA_VERTEX)),
      entry(TO_LOCATION, Set.of(TO))
    ),
    Set.of(),
    Set.of()
  );

  static {
    streetEdge(FROM, VIA_1);
    streetEdge(VIA_1, FROM);
    streetEdge(VIA_1, VIA_2);
    streetEdge(VIA_2, VIA_1);
    streetEdge(VIA_2, TO);
    streetEdge(TO, VIA_2);
    TemporaryFreeEdge.createTemporaryFreeEdge(LINKED_VIA_VERTEX, VIA_1);
    TemporaryFreeEdge.createTemporaryFreeEdge(VIA_1, LINKED_VIA_VERTEX);
  }

  @Test
  void directWalkRouteReturnsItinerary() {
    var itineraries = route(request(List.of(), false));

    assertThat(itineraries).hasSize(1);
    assertThat(new ItinerarySummarizer(itineraries.getFirst()).summarizeLegs()).containsExactly(
      "[2026-05-12T20:30Z from_via1 (59.9, 10.7)] → [2026-05-12T20:31:33Z to_via2 (59.901, 10.701)]"
    );
  }

  static List<Arguments> viaTestCases() {
    return List.of(
      of(
        false,
        List.of(
          "[2026-05-12T20:30Z from_via1 (59.9, 10.7)] → [2026-05-12T20:30:47Z corner of via1_via2 and via1_from (59.9005, 10.7005)]",
          "[2026-05-12T20:30:47Z corner of via1_via2 and via1_from (59.9005, 10.7005)] → [2026-05-12T20:31:15Z corner of via2_via1 and via2_to (59.9008, 10.7008)]",
          "[2026-05-12T21:01:15Z corner of via2_via1 and via2_to (59.9008, 10.7008)] → [2026-05-12T21:01:34Z to_via2 (59.901, 10.701)]"
        )
      ),
      of(
        true,
        List.of(
          "[2026-05-12T19:58:26Z from_via1 (59.9, 10.7)] → [2026-05-12T19:59:13Z corner of via1_via2 and via1_from (59.9005, 10.7005)]",
          "[2026-05-12T19:59:13Z corner of via1_via2 and via1_from (59.9005, 10.7005)] → [2026-05-12T19:59:41Z corner of via2_via1 and via2_to (59.9008, 10.7008)]",
          "[2026-05-12T20:29:41Z corner of via2_via1 and via2_to (59.9008, 10.7008)] → [2026-05-12T20:30Z to_via2 (59.901, 10.701)]"
        )
      )
    );
  }

  @ParameterizedTest
  @MethodSource("viaTestCases")
  void directWalkRouteWithViaReturnsItinerary(boolean arriveBy, List<String> legSummary) {
    var itineraries = route(request(List.of(FIRST_VIA, SECOND_VIA), arriveBy));

    assertThat(itineraries).hasSize(1);
    assertThat(new ItinerarySummarizer(itineraries.getFirst()).summarizeLegs())
      .containsExactlyElementsIn(legSummary)
      .inOrder();
  }

  @Test
  void viaPlaceIsMarkedAsVisited() {
    var itineraries = route(request(List.of(LINKED_VIA), false));

    assertThat(itineraries).hasSize(1);
    var legs = itineraries.getFirst().legs();
    assertThat(legs.stream().map(leg -> leg.to().viaLocationType))
      .containsExactly(ViaLocationType.VISIT, null)
      .inOrder();
  }

  static List<Arguments> supportedTestCases() {
    var stopOnlyVia = new VisitViaLocation("stop", Duration.ZERO, List.of(id("A")), null);
    var passThroughVia = new PassThroughViaLocation("passThrough", List.of(id("A")));
    return List.of(
      of(WALK, List.of(), true),
      of(WALK, List.of(FIRST_VIA, SECOND_VIA), true),
      of(StreetMode.NOT_SET, List.of(), false),
      of(WALK, List.of(FIRST_VIA, passThroughVia), false),
      of(WALK, List.of(stopOnlyVia, FIRST_VIA), false)
    );
  }

  /// Visiting a stop, or passing through it, requires transit.
  @ParameterizedTest
  @MethodSource("supportedTestCases")
  void isSupported(StreetMode mode, List<ViaLocation> vias, boolean expected) {
    var request = RouteRequest.of()
      .withFrom(FROM_LOCATION)
      .withTo(TO_LOCATION)
      .withViaLocations(vias)
      .withJourney(jb -> jb.withDirect(new StreetRequest(mode)))
      .buildRequest();

    assertEquals(expected, DirectStreetRouter.isSupported(request));
  }

  private static RouteRequest request(List<ViaLocation> vias, boolean arriveBy) {
    return RouteRequest.of()
      .withFrom(FROM_LOCATION)
      .withTo(TO_LOCATION)
      .withViaLocations(vias)
      .withJourney(jb -> jb.withDirect(new StreetRequest(WALK)))
      .withDateTime(TIME)
      .withArriveBy(arriveBy)
      .buildRequest();
  }

  private static List<Itinerary> route(RouteRequest request) {
    var transitService = TestServerContext.createTransitService(
      new TransitRepository(),
      new TimetableDataImport()
    );
    return DirectStreetRouter.route(
      new Graph(),
      transitService,
      TestServerContext.createDirectStreetSearch(),
      TestServerContext.createStreetDetailsService(),
      null,
      request,
      LINKING_CONTEXT
    );
  }
}
