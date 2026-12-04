package org.opentripplanner.routing.algorithm.mapping;

import static org.opentripplanner.raptor.spi.RaptorCostConverter.toOtpDomainCost;

import java.time.Duration;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.opentripplanner.core.model.basic.Cost;
import org.opentripplanner.core.model.i18n.NonLocalizedString;
import org.opentripplanner.ext.carpooling.internal.CarpoolItineraryMapper;
import org.opentripplanner.ext.carpooling.routing.CarpoolAccessEgress;
import org.opentripplanner.ext.taxi.TaxiService;
import org.opentripplanner.framework.application.OTPFeature;
import org.opentripplanner.framework.model.TimeAndCost;
import org.opentripplanner.model.GenericLocation;
import org.opentripplanner.model.plan.Itinerary;
import org.opentripplanner.model.plan.Leg;
import org.opentripplanner.model.plan.Place;
import org.opentripplanner.model.plan.leg.FrequencyTransitLegBuilder;
import org.opentripplanner.model.plan.leg.ScheduledTransitLegBuilder;
import org.opentripplanner.model.plan.leg.StreetLeg;
import org.opentripplanner.model.plan.leg.UnknownPathLeg;
import org.opentripplanner.place.api.NearbyStop;
import org.opentripplanner.raptor.api.model.RaptorAccessEgress;
import org.opentripplanner.raptor.api.model.RaptorStartOnBoardAccess;
import org.opentripplanner.raptor.api.path.AccessPathLeg;
import org.opentripplanner.raptor.api.path.EgressPathLeg;
import org.opentripplanner.raptor.api.path.PathLeg;
import org.opentripplanner.raptor.api.path.RaptorPath;
import org.opentripplanner.raptor.api.path.TransferPathLeg;
import org.opentripplanner.raptor.api.path.TransitPathLeg;
import org.opentripplanner.routing.algorithm.raptoradapter.transit.DefaultAccessEgress;
import org.opentripplanner.routing.algorithm.raptoradapter.transit.RaptorTransitData;
import org.opentripplanner.routing.algorithm.raptoradapter.transit.RoutingAccessEgress;
import org.opentripplanner.routing.algorithm.raptoradapter.transit.TripSchedule;
import org.opentripplanner.routing.algorithm.transferoptimization.api.OptimizedPath;
import org.opentripplanner.routing.api.request.RouteRequest;
import org.opentripplanner.routing.api.request.via.ViaLocation;
import org.opentripplanner.routing.api.request.via.VisitViaLocation;
import org.opentripplanner.routing.via.model.ViaCoordinateTransfer;
import org.opentripplanner.service.shape.ShapeService;
import org.opentripplanner.street.geometry.GeometryUtils;
import org.opentripplanner.street.geometry.WgsCoordinate;
import org.opentripplanner.street.graph.Graph;
import org.opentripplanner.street.model.StreetMode;
import org.opentripplanner.street.model.edge.Edge;
import org.opentripplanner.street.model.path.StreetPath;
import org.opentripplanner.street.search.TraverseMode;
import org.opentripplanner.street.search.request.StreetSearchRequest;
import org.opentripplanner.street.search.state.State;
import org.opentripplanner.street.search.state.StateEditor;
import org.opentripplanner.street.service.streetdetails.StreetDetailsService;
import org.opentripplanner.streetadapter.StreetSearchRequestMapper;
import org.opentripplanner.transfer.constrained.model.ConstrainedTransfer;
import org.opentripplanner.transit.model.timetable.TripIdAndServiceDate;
import org.opentripplanner.transit.model.timetable.TripOnServiceDate;
import org.opentripplanner.transit.service.TransitService;
import org.opentripplanner.transit.service.TransitServiceResolver;
import org.opentripplanner.transit.transfer.regular.api.RegularTransfersService;
import org.opentripplanner.utils.collection.ListUtils;

/**
 * This maps the paths found by the Raptor search algorithm to the itinerary structure currently
 * used by OTP. The paths, access/egress transfers and transit layer only contains the minimal
 * information needed for routing. Additional information has to be fetched from the graph index to
 * create complete itineraries that can be shown in a trip planner.
 */
public class RaptorPathToItineraryMapper<T extends TripSchedule> {

  private final RaptorTransitData raptorTransitData;

  private final RegularTransfersService<NearbyStop> regularTransfers;

  private final RouteRequest request;
  private final StreetSearchRequest transferStreetRequest;
  private final StreetMode transferMode;
  private final ZonedDateTime transitSearchTimeZero;

  private final StreetLegMapper streetLegMapper;
  private final TransitService transitService;
  private final ShapeService shapeService;
  private final TransitServiceResolver siteResolver;
  private final CarpoolItineraryMapper carpoolItineraryMapper;

  @Nullable
  private final TaxiService taxiService;

  /**
   * Constructs an itinerary mapper for a request and a set of results
   *
   * @param raptorTransitData     the currently active transit layer (may have real-time data
   *                              applied)
   * @param regularTransfers      the request's regular transfers, used to recover the street path
   *                              of a regular transfer
   * @param transitSearchTimeZero the point in time all times in seconds are counted from
   * @param request               the current routing request
   */
  public RaptorPathToItineraryMapper(
    Graph graph,
    TransitService transitService,
    ShapeService shapeService,
    StreetDetailsService streetDetailsService,
    RaptorTransitData raptorTransitData,
    RegularTransfersService<NearbyStop> regularTransfers,
    ZonedDateTime transitSearchTimeZero,
    RouteRequest request,
    @Nullable TaxiService taxiService
  ) {
    this.raptorTransitData = raptorTransitData;
    this.regularTransfers = regularTransfers;
    this.transitSearchTimeZero = transitSearchTimeZero;
    this.transferMode = request.journey().transfer().mode();
    this.request = request;
    this.transferStreetRequest = StreetSearchRequestMapper.mapToTransferRequest(request).build();
    this.siteResolver = new TransitServiceResolver(transitService);
    this.streetLegMapper = new StreetLegMapper(
      siteResolver,
      transitService.getTimeZone(),
      streetDetailsService,
      graph.ellipsoidToGeoidDifference
    );
    this.transitService = transitService;
    this.shapeService = shapeService;
    this.carpoolItineraryMapper = new CarpoolItineraryMapper();
    this.taxiService = taxiService;
  }

  public Itinerary createItinerary(RaptorPath<T> path) {
    if (path.isUnknownPath()) {
      return mapUnknownRaptorPath(path);
    }

    var optimizedPath = path instanceof OptimizedPath ? (OptimizedPath<TripSchedule>) path : null;

    var accessPathLeg = Objects.requireNonNull(path.accessLeg());
    // Map access leg
    List<Leg> legs = new ArrayList<>(mapAccessLeg(accessPathLeg));

    PathLeg<T> pathLeg = path.accessLeg().nextLeg();

    Leg transitLeg = null;

    PathLeg<T> previousLeg = null;
    while (!pathLeg.isEgressLeg()) {
      // Map transit leg
      if (pathLeg.isTransitLeg()) {
        if (
          OTPFeature.ExtraTransferLegOnSameStop.isOn() &&
          isPathTransferAtSameStop(previousLeg, pathLeg)
        ) {
          legs.add(createTransferLegAtSameStop(previousLeg, pathLeg));
        }
        transitLeg = mapTransitLeg(transitLeg, pathLeg.asTransitLeg());
        legs.add(transitLeg);
      }
      // Map transfer leg
      else if (pathLeg.isTransferLeg()) {
        if (includeTransferInItinerary(transitLeg)) {
          legs.addAll(
            mapTransferLeg(
              pathLeg.asTransferLeg(),
              StreetModeToTransferTraverseModeMapper.map(transferMode)
            )
          );
        }
      }

      previousLeg = pathLeg;
      pathLeg = pathLeg.nextLeg();
    }

    // Map egress leg
    EgressPathLeg<T> egressPathLeg = pathLeg.asEgressLeg();
    var egressLegs = mapEgressLeg(egressPathLeg);
    legs.addAll(egressLegs);

    var generalizedCost = Cost.costOfCentiSeconds(path.c1()).normalize();
    var accessPenalty = mapAccessEgressPenalty(accessPathLeg.access());
    var egressPenalty = mapAccessEgressPenalty(egressPathLeg.egress());

    var builder = Itinerary.ofScheduledTransit(legs)
      .withGeneralizedCost(generalizedCost)
      .withAccessPenalty(accessPenalty)
      .withEgressPenalty(egressPenalty);

    // Map general itinerary fields
    var arrivedOnRental = egressPathLeg
      .egress()
      .findOriginal(RoutingAccessEgress.class)
      .stream()
      .anyMatch(RoutingAccessEgress::isRentingVehicleFromStation);
    builder.withArrivedAtDestinationWithRentedVehicle(arrivedOnRental);

    if (optimizedPath != null) {
      builder.withWaitTimeOptimizedCost(
        toOtpDomainCost(optimizedPath.generalizedCostWaitTimeOptimized())
      );
      builder.withTransferPriorityCost(toOtpDomainCost(optimizedPath.transferPriorityCost()));
    }

    if (path.isC2Set()) {
      builder.withGeneralizedCost2(path.c2());
    }

    return builder.build();
  }

  private static <T extends TripSchedule> boolean isPathTransferAtSameStop(
    PathLeg<T> previousLeg,
    PathLeg<T> currentLeg
  ) {
    return (
      previousLeg != null &&
      previousLeg.isTransitLeg() &&
      currentLeg.isTransitLeg() &&
      !previousLeg.asTransitLeg().isStaySeatedOntoNextLeg() &&
      previousLeg.asTransitLeg().toStop() == currentLeg.asTransitLeg().fromStop()
    );
  }

  private List<Leg> mapAccessLeg(AccessPathLeg<T> accessPathLeg) {
    if (accessPathLeg.access().isFree()) {
      return List.of();
    }

    if (accessPathLeg.access() instanceof CarpoolAccessEgress carpoolAccessEgress) {
      return carpoolItineraryMapper.toItinerary(carpoolAccessEgress).legs();
    }

    int fromTime = accessPathLeg.fromTime();
    var legs = mapAccessEgressToLegs(accessPathLeg.access(), createZonedDateTime(fromTime));
    if (taxiService != null && request.journey().access().mode() == StreetMode.TAXI) {
      // The taxi is only used from the origin to the first via location, if any via is visited
      var dropoff =
        accessPathLeg.access().numberOfViaLocationsVisited() > 0
          ? viaCoordinate(request.listViaLocations().getFirst())
          : raptorTransitData.getStopByIndex(accessPathLeg.access().stop()).getCoordinate();
      return taxiService.decorateAccessEgressLegs(
        legs,
        siteResolver.findCoordinate(request.from()).orElseThrow(),
        dropoff
      );
    }
    return legs;
  }

  private Leg mapTransitLeg(Leg prevTransitLeg, TransitPathLeg<T> pathLeg) {
    T tripSchedule = pathLeg.trip();

    // If the next leg is an egress leg without a duration then this transit leg
    // arrives at the destination.
    // The cost of the egress should therefore be included in the last transit
    // leg given that it is the last leg.
    int lastLegCost = 0;
    PathLeg<T> nextLeg = pathLeg.nextLeg();
    if (nextLeg.isEgressLeg() && isFree(nextLeg.asEgressLeg())) {
      lastLegCost = pathLeg.nextLeg().c1();
    }

    int boardStopIndexInPattern = pathLeg.getFromStopPosition();
    int alightStopIndexInPattern = pathLeg.getToStopPosition();

    if (tripSchedule.isFrequencyBasedTrip()) {
      int frequencyHeadwayInSeconds = tripSchedule.frequencyHeadwayInSeconds();
      return new FrequencyTransitLegBuilder()
        .withTripTimes(tripSchedule.getOriginalTripTimes())
        .withTripPattern(tripSchedule.getOriginalTripPattern())
        .withTripPatternShape(
          shapeService.getTripPatternShape(tripSchedule.getOriginalTripPattern())
        )
        .withBoardStopIndexInPattern(boardStopIndexInPattern)
        .withAlightStopIndexInPattern(alightStopIndexInPattern)
        .withStartTime(createZonedDateTime(pathLeg.fromTime() + frequencyHeadwayInSeconds))
        .withEndTime(createZonedDateTime(pathLeg.toTime()))
        .withServiceDate(tripSchedule.getServiceDate())
        .withZoneId(transitSearchTimeZero.getZone().normalized())
        .withTransferFromPreviousLeg(
          prevTransitLeg == null ? null : prevTransitLeg.transferToNextLeg()
        )
        .withTransferToNextLeg((ConstrainedTransfer) pathLeg.getConstrainedTransferAfterLeg())
        .withGeneralizedCost(toOtpDomainCost(pathLeg.c1() + lastLegCost))
        .withFromViaLocationType(
          ViaLocationTypeMapper.map(
            request.listViaLocations(),
            tripSchedule.getOriginalTripPattern().getStop(boardStopIndexInPattern)
          )
        )
        .withToViaLocationType(
          ViaLocationTypeMapper.map(
            request.listViaLocations(),
            tripSchedule.getOriginalTripPattern().getStop(alightStopIndexInPattern)
          )
        )
        .withFrequencyHeadwayInSeconds(frequencyHeadwayInSeconds)
        .build();
    }

    TripOnServiceDate tripOnServiceDate = getTripOnServiceDate(tripSchedule);

    return new ScheduledTransitLegBuilder<>()
      .withTripTimes(tripSchedule.getOriginalTripTimes())
      .withTripPattern(tripSchedule.getOriginalTripPattern())
      .withTripPatternShape(shapeService.getTripPatternShape(tripSchedule.getOriginalTripPattern()))
      .withBoardStopIndexInPattern(boardStopIndexInPattern)
      .withAlightStopIndexInPattern(alightStopIndexInPattern)
      .withStartTime(createZonedDateTime(pathLeg.fromTime()))
      .withEndTime(createZonedDateTime(pathLeg.toTime()))
      .withServiceDate(tripSchedule.getServiceDate())
      .withZoneId(transitSearchTimeZero.getZone().normalized())
      .withTripOnServiceDate(tripOnServiceDate)
      .withTransferFromPreviousLeg(
        prevTransitLeg == null ? null : prevTransitLeg.transferToNextLeg()
      )
      .withTransferToNextLeg((ConstrainedTransfer) pathLeg.getConstrainedTransferAfterLeg())
      .withGeneralizedCost(toOtpDomainCost(pathLeg.c1() + lastLegCost))
      .withFromViaLocationType(
        ViaLocationTypeMapper.map(
          request.listViaLocations(),
          tripSchedule.getOriginalTripPattern().getStop(boardStopIndexInPattern)
        )
      )
      .withToViaLocationType(
        ViaLocationTypeMapper.map(
          request.listViaLocations(),
          tripSchedule.getOriginalTripPattern().getStop(alightStopIndexInPattern)
        )
      )
      .build();
  }

  private TripOnServiceDate getTripOnServiceDate(T tripSchedule) {
    if (tripSchedule.getOriginalTripTimes() == null) {
      return null;
    }
    TripIdAndServiceDate tripIdAndServiceDate = new TripIdAndServiceDate(
      tripSchedule.getOriginalTripTimes().getTrip().getId(),
      tripSchedule.getServiceDate()
    );
    return transitService.getTripOnServiceDate(tripIdAndServiceDate);
  }

  private boolean isFree(EgressPathLeg<T> egressPathLeg) {
    return egressPathLeg.egress().isFree();
  }

  /**
   * If a routing result transfers at the very same stop, RAPTOR doesn't add a path leg. However,
   * sometimes we want to create a zero distance leg so a UI can show a transfer. Since it would be
   * considered backwards-incompatible, this is an opt-in feature.
   */
  private Leg createTransferLegAtSameStop(PathLeg<T> previousLeg, PathLeg<T> nextLeg) {
    var transferStop = Place.forStop(raptorTransitData.getStopByIndex(previousLeg.toStop()));
    return StreetLeg.of()
      .withMode(TraverseMode.WALK)
      .withStartTime(createZonedDateTime(previousLeg.toTime()))
      .withEndTime(createZonedDateTime(nextLeg.fromTime()))
      .withFrom(transferStop)
      .withTo(transferStop)
      .withDistanceMeters(0)
      .withGeneralizedCost(0)
      .withGeometry(GeometryUtils.makeLineString(transferStop.coordinate, transferStop.coordinate))
      .withWalkSteps(List.of())
      .build();
  }

  private List<Leg> mapTransferLeg(TransferPathLeg<T> pathLeg, TraverseMode transferMode) {
    var transferFromStop = raptorTransitData.getStopByIndex(pathLeg.fromStop());
    var transferToStop = raptorTransitData.getStopByIndex(pathLeg.toStop());

    var raptorTransfer = pathLeg.transfer();

    Place from = Place.forStop(transferFromStop);
    Place to = Place.forStop(transferToStop);

    if (raptorTransfer instanceof ViaCoordinateTransfer viaTx) {
      return mapViaCoordinateTransferLeg(pathLeg, viaTx);
    }
    // A regular transfer. Recover its street path for the leg's geometry and walk steps.
    var regularTransferPath = findRegularTransferPath(pathLeg.fromStop(), pathLeg.toStop());
    if (regularTransferPath != null) {
      return mapTransferLeg(pathLeg, regularTransferPath, transferMode, from, to);
    }
    throw new IllegalArgumentException("Unknown transfer type: " + raptorTransfer.getClass());
  }

  /**
   * Recover the street path template for a transfer produced by the regular-transfer pipeline.
   * {@code null} if no template is stored for this stop pair under the preferences closest to the
   * request's.
   */
  @Nullable
  private NearbyStop findRegularTransferPath(int fromStop, int toStop) {
    return regularTransfers.findPath(fromStop, toStop);
  }

  private List<Leg> mapEgressLeg(EgressPathLeg<T> egressPathLeg) {
    if (isFree(egressPathLeg)) {
      return List.of();
    }

    if (egressPathLeg.egress() instanceof CarpoolAccessEgress carpoolAccessEgress) {
      // TODO refactor this to return legs directly
      return carpoolItineraryMapper.toItinerary(carpoolAccessEgress).legs();
    }

    var startTime = createZonedDateTime(egressPathLeg.fromTime());
    var legs = mapAccessEgressToLegs(egressPathLeg.egress(), startTime);
    if (taxiService != null && request.journey().egress().mode() == StreetMode.TAXI) {
      // The taxi is only used from the last via location to the destination, if any via is visited
      var pickup =
        egressPathLeg.egress().numberOfViaLocationsVisited() > 0
          ? viaCoordinate(request.listViaLocations().getLast())
          : raptorTransitData.getStopByIndex(egressPathLeg.egress().stop()).getCoordinate();
      return taxiService.decorateAccessEgressLegs(
        legs,
        pickup,
        siteResolver.findCoordinate(request.to()).orElseThrow()
      );
    }
    return legs;
  }

  /**
   * Map a regular transfer to a street leg, using the street path recovered with
   * {@link #findRegularTransferPath}. A path without edges gets an empty line string.
   */
  private List<Leg> mapTransferLeg(
    PathLeg<T> pathLeg,
    NearbyStop transfer,
    TraverseMode transferMode,
    Place from,
    Place to
  ) {
    List<Edge> edges = transfer.edges();
    if (edges == null || edges.isEmpty()) {
      return List.of(
        StreetLeg.of()
          .withMode(transferMode)
          .withStartTime(createZonedDateTime(pathLeg.fromTime()))
          .withEndTime(createZonedDateTime(pathLeg.toTime()))
          .withFrom(from)
          .withTo(to)
          .withDistanceMeters(transfer.distance())
          .withGeneralizedCost(toOtpDomainCost(pathLeg.c1()))
          .withGeometry(GeometryUtils.getGeometryFactory().createLineString())
          .withWalkSteps(List.of())
          .build()
      );
    } else {
      return mapTransferLegWithEdges(pathLeg.fromTime(), edges);
    }
  }

  private List<Leg> mapViaCoordinateTransferLeg(
    PathLeg<T> pathLeg,
    ViaCoordinateTransfer transfer
  ) {
    var fromLegs = mapTransferLegWithEdges(pathLeg.fromTime(), transfer.fromEdges());
    var toLegs = mapTransferLegWithEdges(pathLeg.toTime(), transfer.toEdges());

    if (fromLegs.isEmpty() || toLegs.isEmpty()) {
      throw new IllegalStateException(
        "There need to be at least one edge to get from a stop to the via coordinate and back"
      );
    }
    // We need to timeshift the toLegs
    long toDuration = toLegs
      .stream()
      .mapToLong(l -> l.duration().toSeconds())
      .sum();

    toLegs = toLegs
      .stream()
      .map(l -> l.withTimeShift(Duration.ofSeconds(-toDuration)))
      .toList();

    return ListUtils.combine(fromLegs, toLegs);
  }

  private List<Leg> mapTransferLegWithEdges(int fromTime, List<Edge> edges) {
    StateEditor se = new StateEditor(edges.getFirst().getFromVertex(), transferStreetRequest);
    se.setTimeSeconds(createZonedDateTime(fromTime).toEpochSecond());

    State s = se.makeState();
    ArrayList<State> transferStates = new ArrayList<>();
    transferStates.add(s);
    for (Edge e : edges) {
      var states = e.traverse(s);
      if (State.isEmpty(states)) {
        s = null;
      } else {
        transferStates.add(states[0]);
        s = states[0];
      }
    }
    State[] states = transferStates.toArray(State[]::new);
    var graphPath = new StreetPath(states[states.length - 1]);
    return streetLegMapper.map(graphPath, request);
  }

  private Itinerary mapUnknownRaptorPath(RaptorPath<T> path) {
    List<Leg> legs = List.of(
      new UnknownPathLeg(
        mapPlace(request.from()),
        mapPlace(request.to()),
        createZonedDateTime(path.startTime()),
        createZonedDateTime(path.endTime()),
        path.numberOfTransfers()
      )
    );
    Cost generalizedCost = Cost.costOfCentiSeconds(path.c1());
    return Itinerary.ofScheduledTransit(legs).withGeneralizedCost(generalizedCost).build();
  }

  private Place mapPlace(GenericLocation location) {
    return Place.normal(location.wgsCoordinate(), new NonLocalizedString(location.label()));
  }

  private ZonedDateTime createZonedDateTime(int timeInSeconds) {
    return transitSearchTimeZero.plusSeconds(timeInSeconds);
  }

  /**
   * Include transfer leg in itinerary if the path is a "physical" path-leg between two stops, like
   * walk or bicycle. Do NOT include it if it represents a stay-seated transfer. See more details in
   * https://github.com/opentripplanner/OpenTripPlanner/issues/5086.
   * <p>
   * <pre>
   * TODO: the logic should be revisited when adding support for transfer between on-board flex
   *       access and transit.
   * </pre>
   */
  private boolean includeTransferInItinerary(Leg transitLegBeforeTransfer) {
    return (
      transitLegBeforeTransfer == null ||
      transitLegBeforeTransfer.transferToNextLeg() == null ||
      !transitLegBeforeTransfer.transferToNextLeg().getTransferConstraint().isStaySeated()
    );
  }

  private List<Leg> mapAccessEgressToLegs(
    RaptorAccessEgress accessEgress,
    ZonedDateTime startTime
  ) {
    var paths = accessEgress
      .findOriginal(DefaultAccessEgress.class)
      .map(DefaultAccessEgress::streetPaths)
      .orElseThrow();
    var delay = Duration.between(paths.getFirst().startTime(), startTime);
    return paths
      .stream()
      .flatMap(path -> streetLegMapper.map(path, request, delay).stream())
      .toList();
  }

  /**
   * Via locations visited by an access/egress always have a coordinate, see
   * {@code ViaAccessEgressRouter}.
   */
  private static WgsCoordinate viaCoordinate(ViaLocation via) {
    return ((VisitViaLocation) via).coordinate().orElseThrow();
  }

  private TimeAndCost mapAccessEgressPenalty(RaptorAccessEgress accessEgress) {
    if (accessEgress instanceof RaptorStartOnBoardAccess) {
      return TimeAndCost.ZERO;
    }
    return accessEgress
      .findOriginal(RoutingAccessEgress.class)
      .map(RoutingAccessEgress::penalty)
      .orElseThrow();
  }
}
