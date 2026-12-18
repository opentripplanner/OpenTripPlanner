package org.opentripplanner.routing.algorithm.mapping;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.opentripplanner.core.model.basic.Cost;
import org.opentripplanner.ext.flex.FlexibleTransitLeg;
import org.opentripplanner.ext.flex.edgetype.FlexTripEdge;
import org.opentripplanner.framework.time.ZoneIdFallback;
import org.opentripplanner.model.plan.Itinerary;
import org.opentripplanner.model.plan.Leg;
import org.opentripplanner.model.plan.Place;
import org.opentripplanner.model.plan.walkstep.WalkStep;
import org.opentripplanner.model.plan.walkstep.verticaltransportation.VerticalTransportationUseMapper;
import org.opentripplanner.routing.api.request.RouteRequest;
import org.opentripplanner.routing.api.request.via.ViaLocation;
import org.opentripplanner.service.vehiclerental.street.VehicleRentalPlaceVertex;
import org.opentripplanner.street.api.path.ElevationChange;
import org.opentripplanner.street.api.path.ExternalEdgeLeg;
import org.opentripplanner.street.api.path.StreetLeg;
import org.opentripplanner.street.api.path.StreetLegPlace;
import org.opentripplanner.street.api.path.StreetPath;
import org.opentripplanner.street.api.path.step.StepEntrance;
import org.opentripplanner.street.api.path.step.StreetStep;
import org.opentripplanner.street.geometry.WgsCoordinate;
import org.opentripplanner.street.model.vertex.TemporaryStreetLocation;
import org.opentripplanner.street.model.vertex.TransitStopVertex;
import org.opentripplanner.street.model.vertex.VehicleParkingEntranceVertex;
import org.opentripplanner.street.service.streetdetails.StreetDetailsService;
import org.opentripplanner.transit.SiteResolver;
import org.opentripplanner.transit.model.site.Entrance;

/**
 * Maps the legs of a {@link StreetPath} to the {@link Leg}s returned by the OTP HTTP APIs. This only
 * produces itineraries for non-transit searches, as well as the non-transit parts of itineraries
 * containing transit.
 */
public class StreetLegMapper {

  private final SiteResolver siteResolver;
  private final ZoneId timeZone;
  private final StreetDetailsService streetDetailsService;
  private final double ellipsoidToGeoidDifference;

  public StreetLegMapper(
    SiteResolver siteResolver,
    ZoneId timeZone,
    StreetDetailsService streetDetailsService,
    double ellipsoidToGeoidDifference
  ) {
    this.siteResolver = siteResolver;
    this.timeZone = ZoneIdFallback.zoneId(timeZone);
    this.streetDetailsService = streetDetailsService;
    this.ellipsoidToGeoidDifference = ellipsoidToGeoidDifference;
  }

  /**
   * Generates {@link Leg}s from a {@link StreetPath}. The legs are returned in the order they are
   * traversed in the path.
   */
  public List<Leg> map(StreetPath path, RouteRequest request) {
    return map(path, request, null);
  }

  /**
   * Generates {@link Leg}s from a {@link StreetPath}. The legs are returned in the order they are
   * traversed in the path.
   *
   * @param startTime The legs are time shifted to so that the first leg starts at this time and the
   *                  next legs have the same delay as the first leg. If this is null, no time
   *                  shifting happens.
   */
  public List<Leg> map(StreetPath path, RouteRequest request, @Nullable ZonedDateTime startTime) {
    return map(path, request.listViaLocations(), startTime);
  }

  public List<Leg> map(
    StreetPath path,
    List<ViaLocation> viaLocations,
    @Nullable ZonedDateTime startTime
  ) {
    return mapLegs(
      path.computeLegs(ellipsoidToGeoidDifference, streetDetailsService),
      viaLocations,
      startTime
    );
  }

  /**
   * Generates an {@link Itinerary} consisting only of the legs of a {@link StreetPath}.
   *
   * @param startTime See {@link #map(StreetPath, RouteRequest, ZonedDateTime)}
   * @return Empty if the path has no legs
   */
  public Optional<Itinerary> mapToItinerary(
    List<StreetPath> paths,
    RouteRequest request,
    @Nullable ZonedDateTime startTime
  ) {
    var legs = paths
      .stream()
      .flatMap(path -> map(path, request, startTime).stream())
      .toList();
    if (legs.isEmpty()) {
      return Optional.empty();
    }
    var cost = Cost.costOfSeconds(legs.stream().mapToDouble(Leg::generalizedCost).sum());
    var builder = Itinerary.ofDirect(legs)
      .withGeneralizedCost(cost)
      .withArrivedAtDestinationWithRentedVehicle(
        paths.getLast().arrivesWithRentedVehicleFromStation()
      );
    var elevationProfile = new ElevationChange(
      paths
        .stream()
        .map(StreetPath::elevationChange)
        .mapToDouble(ElevationChange::elevationGainedMeters)
        .sum(),
      paths
        .stream()
        .map(StreetPath::elevationChange)
        .mapToDouble(ElevationChange::elevationLostMeters)
        .sum()
    );
    builder.addElevationChange(elevationProfile);
    return Optional.of(builder.build());
  }

  /**
   * Generates an {@link Itinerary} consisting only of the legs of a {@link StreetPath}.
   *
   * @param startTime See {@link #map(StreetPath, RouteRequest, ZonedDateTime)}
   * @return Empty if the path has no legs
   */
  public Optional<Itinerary> mapToItinerary(
    StreetPath path,
    RouteRequest request,
    @Nullable ZonedDateTime startTime
  ) {
    var legs = map(path, request, startTime);
    if (legs.isEmpty()) {
      return Optional.empty();
    }
    var cost = Cost.costOfSeconds(legs.stream().mapToDouble(Leg::generalizedCost).sum());
    var builder = Itinerary.ofDirect(legs)
      .withGeneralizedCost(cost)
      .withArrivedAtDestinationWithRentedVehicle(path.arrivesWithRentedVehicleFromStation());
    builder.addElevationChange(path.elevationChange());
    return Optional.of(builder.build());
  }

  private List<Leg> mapLegs(
    List<StreetLeg> pathLegs,
    List<ViaLocation> viaLocations,
    @Nullable ZonedDateTime startTime
  ) {
    if (pathLegs.isEmpty()) {
      return List.of();
    }
    var delay =
      startTime != null
        ? Duration.between(pathLegs.getFirst().startTime(), startTime.toInstant())
        : null;

    List<Leg> legs = new ArrayList<>();
    for (var pathLeg : pathLegs) {
      legs.add(mapLeg(pathLeg, viaLocations, delay));
    }
    return legs;
  }

  private Leg mapLeg(StreetLeg pathLeg, List<ViaLocation> viaLocations, @Nullable Duration delay) {
    if (pathLeg instanceof ExternalEdgeLeg externalEdgeLeg) {
      return mapFlexLeg(externalEdgeLeg, delay);
    }
    return mapStreetLeg(pathLeg, viaLocations, delay);
  }

  private org.opentripplanner.model.plan.leg.StreetLeg mapStreetLeg(
    StreetLeg leg,
    List<ViaLocation> viaLocations,
    @Nullable Duration delay
  ) {
    var builder = org.opentripplanner.model.plan.leg.StreetLeg.of()
      .withMode(leg.computeMode())
      .withStartTime(timeWithDelay(leg.startTime(), delay))
      .withEndTime(timeWithDelay(leg.endTime(), delay))
      .withFrom(mapPlace(leg.from(), viaLocations))
      .withTo(mapPlace(leg.to(), viaLocations))
      .withDistanceMeters(leg.distanceMeters())
      .withGeneralizedCost(leg.generalizedCost())
      .withGeometry(leg.geometry())
      .withElevationProfile(leg.elevationProfile())
      .withWalkSteps(leg.computeSteps().stream().map(this::mapStep).toList())
      .withRentedVehicle(leg.rentedVehicle())
      .withWheelchairAccessible(leg.isWheelchairAccessible());

    leg.maxSlope().ifPresent(builder::withMaxSlope);

    if (leg.vehicleRentalNetwork() != null) {
      builder.withVehicleRentalNetwork(leg.vehicleRentalNetwork());
    }
    return builder.build();
  }

  private Leg mapFlexLeg(ExternalEdgeLeg leg, @Nullable Duration delay) {
    if (!(leg.edge() instanceof FlexTripEdge flexEdge)) {
      throw new IllegalArgumentException("Unknown external edge: " + leg.edge());
    }
    return FlexibleTransitLeg.of()
      .withFlexTripEdge(flexEdge)
      .withFromStop(siteResolver.getStopLocation(flexEdge.fromStopId()))
      .withToStop(siteResolver.getStopLocation(flexEdge.toStopId()))
      .withStartTime(timeWithDelay(leg.startTime(), delay))
      .withEndTime(timeWithDelay(leg.endTime(), delay))
      .withGeneralizedCost(leg.generalizedCost())
      .build();
  }

  private Place mapPlace(StreetLegPlace place, List<ViaLocation> viaLocations) {
    return switch (place.vertex()) {
      case TransitStopVertex tsv -> {
        var stop = Objects.requireNonNull(siteResolver.getStop(tsv.getId()));
        yield Place.forStop(stop, ViaLocationTypeMapper.map(viaLocations, stop));
      }
      case VehicleRentalPlaceVertex v -> Place.forVehicleRentalPlace(v);
      case VehicleParkingEntranceVertex v -> Place.forVehicleParkingEntrance(
        v,
        place.realTimeVehicleParking()
      );
      case TemporaryStreetLocation v -> Place.normal(
        v,
        place.name(),
        ViaLocationTypeMapper.map(viaLocations, v)
      );
      default -> Place.normal(place.vertex(), place.name());
    };
  }

  private WalkStep mapStep(StreetStep step) {
    var builder = WalkStep.builder()
      .withStartLocation(step.startLocation())
      .withRelativeDirection(step.relativeDirection())
      .withAbsoluteDirection(step.absoluteDirection())
      .withDirectionText(step.directionText())
      .withExit(step.highwayExit())
      .withEntrance(mapEntrance(step.entrance()))
      .withVerticalTransportationUse(
        VerticalTransportationUseMapper.map(step.verticalTransportation())
      )
      .addElevation(step.elevationProfile())
      .withNameIsDerived(step.nameIsDerived())
      .withWalkingBike(step.walkingBike())
      .withArea(step.area())
      .withStayOn(step.stayOn())
      .withAngle(step.angle())
      .addDistance(step.distance());
    return builder.build();
  }

  @Nullable
  private Entrance mapEntrance(@Nullable StepEntrance entrance) {
    return switch (entrance) {
      case null -> null;
      case StepEntrance.TransitEntrance e -> siteResolver.getEntrance(e.id());
      case StepEntrance.StationEntrance e -> Entrance.of(e.vertex().id())
        .withCode(e.vertex().code())
        .withCoordinate(new WgsCoordinate(e.vertex().getCoordinate()))
        .withWheelchairAccessibility(e.vertex().wheelchairAccessibility())
        .build();
    };
  }

  private ZonedDateTime timeWithDelay(Instant time, @Nullable Duration delay) {
    var zonedTime = time.atZone(timeZone);
    return delay == null ? zonedTime : zonedTime.plus(delay);
  }
}
