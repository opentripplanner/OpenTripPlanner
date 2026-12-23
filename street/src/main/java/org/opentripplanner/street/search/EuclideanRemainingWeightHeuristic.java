package org.opentripplanner.street.search;

import java.util.Comparator;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;
import org.opentripplanner.astar.spi.RemainingWeightHeuristic;
import org.opentripplanner.street.api.request.BikeRequest;
import org.opentripplanner.street.api.request.ScooterRequest;
import org.opentripplanner.street.api.request.StreetSearchRequest;
import org.opentripplanner.street.api.request.TimeSlopeSafetyTriangle;
import org.opentripplanner.street.api.request.WalkRequest;
import org.opentripplanner.street.geometry.SphericalDistanceLibrary;
import org.opentripplanner.street.model.VehicleRoutingOptimizeType;
import org.opentripplanner.street.model.edge.Edge;
import org.opentripplanner.street.model.edge.FreeEdge;
import org.opentripplanner.street.model.vertex.Vertex;
import org.opentripplanner.street.search.state.State;
import org.opentripplanner.street.search.state.VehicleRentalState;
import org.opentripplanner.street.service.StreetLimitationParametersService;

/**
 * A Euclidean remaining weight strategy.
 * <p>
 * Generates an admissible heuristic by simply calculating the direct distance to the target, and
 * calculating the minimum possible weight for that. Any path which diverts from the straight line
 * or does not travel at the maximum possible "speed" for the given modes will have a larger weight.
 * "Speed" is in scare quotes because we have to consider the effect of safety on the cost for
 * non-car modes, so instead of maximum speed we actually use minimum cost per distance, where cost
 * is calculated in a mode-appropriate way.
 */
public class EuclideanRemainingWeightHeuristic implements RemainingWeightHeuristic<State> {

  private double[] lats;
  private double[] lons;
  private double minimumCostPerDistance;
  private double walkingCostPerDistance;

  private boolean arriveBy;
  private final StreetLimitationParametersService streetLimitationParametersService;

  public EuclideanRemainingWeightHeuristic() {
    this(StreetLimitationParametersService.DEFAULT);
  }

  public EuclideanRemainingWeightHeuristic(
    StreetLimitationParametersService streetLimitationParametersService
  ) {
    this.streetLimitationParametersService = streetLimitationParametersService;
  }

  public void initialize(Set<Vertex> toVertices, StreetSearchRequest req) {
    minimumCostPerDistance = getMinimumCostPerDistance(req);
    walkingCostPerDistance = getWalkingCostPerDistance(req.walk());
    this.arriveBy = req.arriveBy();

    lats = new double[toVertices.size()];
    lons = new double[toVertices.size()];
    int i = 0;
    for (Vertex toVertex : toVertices) {
      var target = resolveTarget(toVertex);
      lats[i] = target.getLat();
      lons[i] = target.getLon();
      i++;
    }
  }

  private static Vertex resolveTarget(Vertex target) {
    if (target.getDegreeIn() == 1) {
      Edge edge = target.getIncoming().iterator().next();
      if (edge instanceof FreeEdge) {
        return edge.getFromVertex();
      }
    }
    return target;
  }

  /** The distance to the closest target, so that the estimate is a lower bound for all of them. */
  private double distanceToClosestTarget(Vertex vertex) {
    double min = Double.MAX_VALUE;
    for (int i = 0; i < lats.length; i++) {
      min = Math.min(
        min,
        SphericalDistanceLibrary.fastDistance(vertex.getLat(), vertex.getLon(), lats[i], lons[i])
      );
    }
    return min;
  }

  /**
   * On a non-transit trip, the remaining weight is simply distance / street speed.
   */
  @Override
  public double estimateRemainingWeight(State s) {
    double euclideanDistance = distanceToClosestTarget(s.getVertex());

    // After parking or finishing the rental of a vehicle, you can't ever move faster than walking speed.
    boolean useWalkSpeed;
    if (arriveBy) {
      useWalkSpeed = s.getVehicleRentalState() == VehicleRentalState.BEFORE_RENTING;
    } else {
      useWalkSpeed =
        s.isVehicleParked() || s.getVehicleRentalState() == VehicleRentalState.HAVE_RENTED;
    }

    final double costPerDistance = useWalkSpeed ? walkingCostPerDistance : minimumCostPerDistance;
    return euclideanDistance * costPerDistance;
  }

  /**
   * @return the minimum of the lower limits of pace for the applicable modes
   */
  private double getMinimumCostPerDistance(StreetSearchRequest req) {
    var streetMode = req.mode();
    double drivingPace = streetMode.includesDriving()
      ? 1.0 / streetLimitationParametersService.maxCarSpeed()
      : Double.MAX_VALUE;
    double cyclingPace = streetMode.includesBiking()
      ? getCyclingCostPerDistance(req.bike())
      : Double.MAX_VALUE;
    double scooterPace = streetMode.includesScooter()
      ? getScooterCostPerDistance(req.scooter())
      : Double.MAX_VALUE;
    double walkingPace = streetMode.includesWalking()
      ? getWalkingCostPerDistance(req.walk())
      : Double.MAX_VALUE;
    return Stream.of(drivingPace, cyclingPace, scooterPace, walkingPace)
      .min(Comparator.comparingDouble(x -> x))
      .orElseThrow();
  }

  private double getWalkingCostPerDistance(WalkRequest walkRequest) {
    return getCostPerDistance(
      walkRequest.speed(),
      walkRequest.reluctance(),
      scaleSafety(streetLimitationParametersService.getBestWalkSafety(), walkRequest.safetyFactor())
    );
  }

  private double getCyclingCostPerDistance(BikeRequest bikeRequest) {
    return getCostPerDistance(
      bikeRequest.speed(),
      bikeRequest.reluctance(),
      getEffectiveSafetyForOptimizeType(
        bikeRequest.optimizeType(),
        bikeRequest.optimizeTriangle(),
        streetLimitationParametersService.getBestBikeSafety()
      )
    );
  }

  private double getScooterCostPerDistance(ScooterRequest scooterRequest) {
    return getCostPerDistance(
      scooterRequest.speed(),
      scooterRequest.reluctance(),
      getEffectiveSafetyForOptimizeType(
        scooterRequest.optimizeType(),
        scooterRequest.optimizeTriangle(),
        streetLimitationParametersService.getBestBikeSafety()
      )
    );
  }

  private double getEffectiveSafetyForOptimizeType(
    VehicleRoutingOptimizeType optimizeType,
    TimeSlopeSafetyTriangle triangle,
    double safety
  ) {
    return switch (optimizeType) {
      case SHORTEST_DURATION -> 1.0;
      case SAFE_STREETS -> safety;
      case FLAT_STREETS -> 1.0;
      case TRIANGLE -> scaleSafety(
        safety,
        Objects.requireNonNull(
          triangle,
          "triangle must not be null if vehicleRoutingOptimizeType is TRIANGLE."
        ).safety()
      );
    };
  }

  private static double scaleSafety(double safety, double safetyFactor) {
    return 1 + (safety - 1) * safetyFactor;
  }

  private static double getCostPerDistance(
    double speed,
    double reluctance,
    double effectiveMinimumSafety
  ) {
    return (1.0 / speed) * reluctance * effectiveMinimumSafety;
  }
}
