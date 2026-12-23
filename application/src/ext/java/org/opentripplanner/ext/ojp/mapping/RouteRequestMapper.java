package org.opentripplanner.ext.ojp.mapping;

import static java.lang.Boolean.FALSE;
import static java.lang.Boolean.TRUE;
import static java.time.ZoneOffset.UTC;
import static org.opentripplanner.ext.ojp.mapping.TripResponseMapper.OptionalFeature.INTERMEDIATE_STOPS;
import static org.opentripplanner.ext.ojp.mapping.TripResponseMapper.OptionalFeature.LEG_PROJECTIONS;
import static org.opentripplanner.ext.ojp.mapping.TripResponseMapper.OptionalFeature.TURN_DESCRIPTIONS;

import com.google.common.collect.ImmutableSet;
import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.opentripplanner.api.model.transit.FeedScopedIdMapper;
import org.opentripplanner.model.GenericLocation;
import org.opentripplanner.ojp.schema.ojp.ModeAndModeOfOperationFilterStructure;
import org.opentripplanner.ojp.schema.ojp.OJPTripRequestStructure;
import org.opentripplanner.ojp.schema.ojp.PlaceContextStructure;
import org.opentripplanner.ojp.schema.ojp.TripParamStructure;
import org.opentripplanner.ojp.schema.ojp.UseRealtimeDataEnumeration;
import org.opentripplanner.routing.api.request.RequestModes;
import org.opentripplanner.routing.api.request.RouteRequest;
import org.opentripplanner.routing.api.request.RouteRequestBuilder;
import org.opentripplanner.routing.api.request.preference.WalkPreferences;
import org.opentripplanner.routing.api.request.request.filter.SelectRequest;
import org.opentripplanner.street.model.StreetMode;
import org.opentripplanner.transit.model.basic.MainAndSubMode;

public class RouteRequestMapper {

  /// If any of these parameters is set to true, then we activate wheelchair-accessible routing
  private static final List<Function<TripParamStructure, Boolean>> WHEELCHAIR_ACCESSIBLE_PARAMS =
    List.of(
      TripParamStructure::isNoStairs,
      TripParamStructure::isLevelEntrance,
      TripParamStructure::isLevelEntranceOrBoardingAid
    );
  private static final double DEFAULT_WALK_SPEED = WalkPreferences.DEFAULT.speed();
  /// The walk speed in OJP is a percentage of the default walk speed. Values outside of this
  /// range are rejected.
  private static final int MIN_WALK_SPEED_PERCENT = 10;
  private static final int MAX_WALK_SPEED_PERCENT = 500;

  private final FeedScopedIdMapper idMapper;
  private final RouteRequest defaultRequest;
  private final FilterMapper filterMapper;

  public RouteRequestMapper(FeedScopedIdMapper idMapper, RouteRequest defaultRequest) {
    this.idMapper = idMapper;
    this.filterMapper = new FilterMapper(idMapper);
    this.defaultRequest = defaultRequest;
  }

  public RouteRequest map(OJPTripRequestStructure tr) {
    if (tr.getDestination().size() == 1 && tr.getOrigin().size() == 1) {
      var origin = tr.getOrigin().getFirst();
      var destination = tr.getDestination().getFirst();
      var from = toGenericLocation(origin, "origin");
      var to = toGenericLocation(destination, "destination");

      var builder = defaultRequest
        .copyOf()
        .withFrom(from)
        .withTo(to)
        .withNumItineraries(numItineraries(tr))
        .withJourney(j -> j.withModes(extractAccessAndEgressModes(tr)))
        .withPreferences(p -> {
          p.withWalk(w -> w.withSpeed(walkSpeed(tr)));
          p.withTransit(t -> t.withIgnoreRealtimeUpdates(ignoreRealtime(tr)));
          transferSlack(tr).ifPresent(slack ->
            p.withTransfer(transfer -> transfer.withSlack(slack))
          );
        });

      addTime(origin, destination, builder);
      addExcludedModes(tr, builder);
      addIncludedModes(tr, builder);
      addTransitFilters(tr, builder);
      setWheelchair(tr, builder);

      return builder.buildRequest();
    }
    throw new IllegalArgumentException("TripRequest must have one origin and one destination.");
  }

  /// Enables wheelchair-accessible routing if any of the accessibility parameters is set. If none
  /// is set, the value of the default request (from the router config) is kept.
  private static void setWheelchair(OJPTripRequestStructure tr, RouteRequestBuilder builder) {
    var wheelchairAccessible = Optional.ofNullable(tr.getParams())
      .stream()
      .flatMap(p -> WHEELCHAIR_ACCESSIBLE_PARAMS.stream().map(check -> check.apply(p)))
      .anyMatch(TRUE::equals);

    if (wheelchairAccessible) {
      builder.withJourney(j -> j.withWheelchair(true));
    }
  }

  private void addTransitFilters(OJPTripRequestStructure tr, RouteRequestBuilder builder) {
    var includedAgencies = filterMapper.includedAgencies(tr);
    if (!includedAgencies.isEmpty()) {
      builder.withJourney(j ->
        j.withTransit(t ->
          t.withFilter(b -> b.addSelect(SelectRequest.of().withAgencies(includedAgencies).build()))
        )
      );
    }

    var excludedAgencies = filterMapper.excludedAgencies(tr);
    if (!excludedAgencies.isEmpty()) {
      builder.withJourney(j ->
        j.withTransit(t ->
          t.withFilter(b -> b.addNot(SelectRequest.of().withAgencies(excludedAgencies).build()))
        )
      );
    }

    var includedRoutes = filterMapper.includedRoutes(tr);
    if (!includedRoutes.isEmpty()) {
      builder.withJourney(j ->
        j.withTransit(t ->
          t.withFilter(b -> b.addSelect(SelectRequest.of().withRoutes(includedRoutes).build()))
        )
      );
    }

    var excludedRoutes = filterMapper.excludedRoutes(tr);
    if (!excludedRoutes.isEmpty()) {
      builder.withJourney(j ->
        j.withTransit(t ->
          t.withFilter(b -> b.addNot(SelectRequest.of().withRoutes(excludedRoutes).build()))
        )
      );
    }
  }

  private Optional<Duration> transferSlack(OJPTripRequestStructure tr) {
    return Optional.ofNullable(tr.getParams()).map(TripParamStructure::getAdditionalTransferTime);
  }

  private GenericLocation toGenericLocation(PlaceContextStructure place, String name) {
    if (place == null || place.getPlaceRef() == null) {
      throw new IllegalArgumentException("PlaceContext of %s is empty".formatted(name));
    } else if (place.getPlaceRef().getGeoPosition() != null) {
      var g = place.getPlaceRef().getGeoPosition();
      return GenericLocation.fromCoordinate(g.getLatitude(), g.getLongitude());
    } else if (
      Optional.ofNullable(place.getPlaceRef().getStopPlaceRef())
        .map(r -> r.getValue())
        .isPresent()
    ) {
      var id = idMapper.parseStrict(place.getPlaceRef().getStopPlaceRef().getValue());
      return GenericLocation.fromStopId(id);
    } else if (
      Optional.ofNullable(place.getPlaceRef().getStopPointRef())
        .map(r -> r.getValue())
        .isPresent()
    ) {
      var id = idMapper.parseStrict(place.getPlaceRef().getStopPointRef().getValue());
      return GenericLocation.fromStopId(id);
    } else {
      throw new IllegalArgumentException(
        "PlaceContext of %s contains neither stop reference nor coordinates.".formatted(name)
      );
    }
  }

  public static Set<TripResponseMapper.OptionalFeature> optionalFeatures(
    OJPTripRequestStructure tr
  ) {
    var builder = ImmutableSet.<TripResponseMapper.OptionalFeature>builder();

    if (optionalFeatureDefaultFalse(tr, TripParamStructure::isIncludeIntermediateStops)) {
      builder.add(INTERMEDIATE_STOPS);
    }
    if (optionalFeatureDefaultFalse(tr, TripParamStructure::isIncludeLegProjection)) {
      builder.add(LEG_PROJECTIONS);
    }
    if (optionalFeatureDefaultTrue(tr, TripParamStructure::isIncludeTurnDescription)) {
      builder.add(TURN_DESCRIPTIONS);
    }
    return builder.build();
  }

  private static boolean optionalFeatureDefaultFalse(
    OJPTripRequestStructure tr,
    Function<TripParamStructure, Boolean> predicate
  ) {
    return Optional.ofNullable(tr.getParams())
      .map(predicate)
      .filter(b -> !FALSE.equals(b))
      .isPresent();
  }

  private static boolean optionalFeatureDefaultTrue(
    OJPTripRequestStructure tr,
    Function<TripParamStructure, Boolean> predicate
  ) {
    return Optional.ofNullable(tr.getParams()).map(predicate).orElse(true);
  }

  private static void addTime(
    PlaceContextStructure origin,
    PlaceContextStructure destination,
    RouteRequestBuilder builder
  ) {
    if (origin.getDepArrTime() != null) {
      // time zone doesn't matter but UTC is the fallback when unspecified
      builder.withDateTime(origin.getDepArrTime().atZone(UTC).toInstant()).withArriveBy(false);
    } else if (destination.getDepArrTime() != null) {
      builder.withDateTime(destination.getDepArrTime().atZone(UTC).toInstant()).withArriveBy(true);
    }
  }

  private static RequestModes extractAccessAndEgressModes(OJPTripRequestStructure tr) {
    var filters = modeFilter(tr)
      .stream()
      .flatMap(Collection::stream)
      .filter(f -> !f.getPersonalMode().isEmpty())
      .toList();

    if (filters.isEmpty()) {
      return RequestModes.defaultRequestModes();
    } else if (filters.stream().anyMatch(f -> !FALSE.equals(f.isExclude()))) {
      throw new IllegalArgumentException(
        "Excluding personal modes is not supported (exclusion is default, set exclude=false)."
      );
    } else if (filters.size() != 1 || filters.getFirst().getPersonalMode().size() != 1) {
      throw new IllegalArgumentException("Can only select a single personal mode.");
    } else {
      var mode = filters.getFirst().getPersonalMode().getFirst();
      var streetMode = PersonalModeMapper.toStreetMode(mode);

      return RequestModes.defaultRequestModes()
        .copyOf()
        .withAccessMode(streetMode)
        .withTransferMode(StreetMode.WALK)
        .withEgressMode(streetMode)
        .withDirectMode(streetMode)
        .build();
    }
  }

  private static boolean ignoreRealtime(OJPTripRequestStructure tr) {
    return Optional.ofNullable(tr.getParams())
      .map(TripParamStructure::getUseRealtimeData)
      .filter(e -> e == UseRealtimeDataEnumeration.NONE)
      .isPresent();
  }

  private static void addIncludedModes(OJPTripRequestStructure tr, RouteRequestBuilder builder) {
    var includedModes = filterModes(tr, f -> FALSE.equals(f.isExclude()));
    if (!includedModes.isEmpty()) {
      builder.withJourney(r ->
        r.withTransit(t ->
          t.withFilter(b ->
            b.addSelect(SelectRequest.of().withTransportModes(includedModes).build())
          )
        )
      );
    }
  }

  private static void addExcludedModes(OJPTripRequestStructure tr, RouteRequestBuilder builder) {
    var excludedModes = filterModes(tr, f -> !FALSE.equals(f.isExclude()));
    if (!excludedModes.isEmpty()) {
      builder.withJourney(r ->
        r.withTransit(t ->
          t.withFilter(b -> b.addNot(SelectRequest.of().withTransportModes(excludedModes).build()))
        )
      );
    }
  }

  private static int numItineraries(OJPTripRequestStructure tr) {
    return Optional.ofNullable(tr.getParams())
      .map(TripParamStructure::getNumberOfResults)
      .orElse(100);
  }

  private static double walkSpeed(OJPTripRequestStructure tr) {
    return Optional.ofNullable(tr.getParams())
      .map(TripParamStructure::getWalkSpeed)
      .map(RouteRequestMapper::validateWalkSpeed)
      .map(speed -> DEFAULT_WALK_SPEED * ((double) speed / 100))
      .orElse(DEFAULT_WALK_SPEED);
  }

  private static int validateWalkSpeed(int speed) {
    if (speed < MIN_WALK_SPEED_PERCENT || speed > MAX_WALK_SPEED_PERCENT) {
      throw new IllegalArgumentException(
        "WalkSpeed must be between %d and %d, but was %d.".formatted(
          MIN_WALK_SPEED_PERCENT,
          MAX_WALK_SPEED_PERCENT,
          speed
        )
      );
    }
    return speed;
  }

  private static List<MainAndSubMode> filterModes(
    OJPTripRequestStructure tr,
    Predicate<ModeAndModeOfOperationFilterStructure> filterPredicate
  ) {
    return modeFilter(tr)
      .stream()
      .flatMap(List::stream)
      .filter(filterPredicate)
      .flatMap(filter -> filter.getPtMode().stream())
      .map(PtModeMapper::map)
      .map(MainAndSubMode::new)
      .collect(Collectors.toList());
  }

  private static Optional<List<ModeAndModeOfOperationFilterStructure>> modeFilter(
    OJPTripRequestStructure tr
  ) {
    return Optional.ofNullable(tr.getParams()).map(
      TripParamStructure::getModeAndModeOfOperationFilter
    );
  }
}
