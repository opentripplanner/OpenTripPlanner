package org.opentripplanner.routing.algorithm.raptoradapter.router.street;

import static com.google.common.truth.Truth.assertThat;
import static java.util.Map.entry;
import static org.opentripplanner.street.model.StreetMode.WALK;
import static org.opentripplanner.street.model.StreetModelForTest.intersectionVertex;
import static org.opentripplanner.street.model.StreetModelForTest.streetEdge;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.opentripplanner.model.GenericLocation;
import org.opentripplanner.model.plan.Itinerary;
import org.opentripplanner.model.plan.ItinerarySummarizer;
import org.opentripplanner.routing.api.request.RouteRequest;
import org.opentripplanner.routing.api.request.request.StreetRequest;
import org.opentripplanner.routing.linking.LinkingContext;
import org.opentripplanner.standalone.api.TestServerContext;
import org.opentripplanner.street.graph.Graph;
import org.opentripplanner.street.model.vertex.IntersectionVertex;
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
  private static final LinkingContext LINKING_CONTEXT = new LinkingContext(
    Map.ofEntries(entry(FROM_LOCATION, Set.of(FROM)), entry(TO_LOCATION, Set.of(TO))),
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
  }

  @Test
  void directWalkRouteReturnsItinerary() {
    var itineraries = route(request());

    assertThat(itineraries).hasSize(1);
    assertThat(new ItinerarySummarizer(itineraries.getFirst()).summarizeLegs()).containsExactly(
      "[2026-05-12T20:30Z from_via1 (59.9, 10.7)] → [2026-05-12T20:31:33Z to_via2 (59.901, 10.701)]"
    );
  }

  private static RouteRequest request() {
    return RouteRequest.of()
      .withFrom(FROM_LOCATION)
      .withTo(TO_LOCATION)
      .withJourney(jb -> jb.withDirect(new StreetRequest(WALK)))
      .withDateTime(TIME)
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
