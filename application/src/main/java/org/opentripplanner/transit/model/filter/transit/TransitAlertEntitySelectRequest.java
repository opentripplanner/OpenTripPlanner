package org.opentripplanner.transit.model.filter.transit;

import java.util.EnumSet;
import java.util.Set;
import org.opentripplanner.transit.api.model.FilterValues;
import org.opentripplanner.utils.tostring.ToStringBuilder;

/**
 * Selects the entities that alerts affect. An entity is selected if it is of one of the
 * {@link #entityTypes()}, has one of the {@link #resolutions()} and it is related to both the
 * {@link #routes()} and the {@link #stopsOrStations()}, if they are set. Within the route and stop
 * lists, the selectors are combined with OR logic.
 * <p>
 * If no entity types are given, only the types which directly refer to the selected routes and
 * stops are used, see {@link #entityTypes()}.
 */
public class TransitAlertEntitySelectRequest {

  private final Set<AlertEntityType> entityTypes;
  private final FilterValues<TransitAlertRouteSelectRequest> routes;
  private final FilterValues<TransitAlertStopOrStationSelectRequest> stopsOrStations;
  private final Set<AlertEntityResolution> resolutions;

  TransitAlertEntitySelectRequest(TransitAlertEntitySelectRequestBuilder builder) {
    this.routes = FilterValues.ofNullIsEverything("routes", builder.routes());
    this.stopsOrStations = FilterValues.ofNullIsEverything(
      "stopsOrStations",
      builder.stopsOrStations()
    );
    if (builder.resolutions() != null) {
      if (builder.resolutions().isEmpty()) {
        throw new IllegalArgumentException("'resolutions' must not be empty.");
      }
      this.resolutions = Set.copyOf(builder.resolutions());
    } else {
      this.resolutions = EnumSet.allOf(AlertEntityResolution.class);
    }
    if (builder.entityTypes() != null) {
      if (builder.entityTypes().isEmpty()) {
        throw new IllegalArgumentException("'entityTypes' must not be empty.");
      }
      this.entityTypes = Set.copyOf(builder.entityTypes());
    } else {
      this.entityTypes = defaultEntityTypes(
        !routes.includeEverything(),
        !stopsOrStations.includeEverything()
      );
    }
  }

  public static TransitAlertEntitySelectRequestBuilder of() {
    return new TransitAlertEntitySelectRequestBuilder();
  }

  /**
   * The types of entities to select. If not set explicitly, the default is based on which of the
   * routes and stops are set: {@link AlertEntityType#ROUTE} for routes,
   * {@link AlertEntityType#STOP} for stops and {@link AlertEntityType#STOP_ON_ROUTE} for both.
   */
  public Set<AlertEntityType> entityTypes() {
    return entityTypes;
  }

  /**
   * Whether to select entities which exist in the transit data, entities which don't or both. All
   * resolutions are selected by default.
   */
  public Set<AlertEntityResolution> resolutions() {
    return resolutions;
  }

  public FilterValues<TransitAlertRouteSelectRequest> routes() {
    return routes;
  }

  public FilterValues<TransitAlertStopOrStationSelectRequest> stopsOrStations() {
    return stopsOrStations;
  }

  private static Set<AlertEntityType> defaultEntityTypes(boolean hasRoutes, boolean hasStops) {
    if (hasRoutes && hasStops) {
      return EnumSet.of(AlertEntityType.STOP_ON_ROUTE);
    }
    if (hasRoutes) {
      return EnumSet.of(AlertEntityType.ROUTE);
    }
    if (hasStops) {
      return EnumSet.of(AlertEntityType.STOP);
    }
    throw new IllegalArgumentException(
      "At least one of 'entityTypes', 'routes' and 'stopsOrStations' must be set."
    );
  }

  @Override
  public String toString() {
    var builder = ToStringBuilder.ofEmbeddedType().addCol("entityTypes", entityTypes);
    if (!routes.includeEverything()) {
      builder.addCol("routes", routes.get());
    }
    if (!stopsOrStations.includeEverything()) {
      builder.addCol("stopsOrStations", stopsOrStations.get());
    }
    if (resolutions.size() < AlertEntityResolution.values().length) {
      builder.addCol("resolutions", resolutions);
    }
    return builder.toString();
  }
}
