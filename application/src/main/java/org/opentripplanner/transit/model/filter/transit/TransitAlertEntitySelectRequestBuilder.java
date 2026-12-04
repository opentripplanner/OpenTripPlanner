package org.opentripplanner.transit.model.filter.transit;

import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Builder for {@link TransitAlertEntitySelectRequest}.
 */
public class TransitAlertEntitySelectRequestBuilder {

  @Nullable
  private List<AlertEntityType> entityTypes;

  @Nullable
  private List<TransitAlertRouteSelectRequest> routes;

  @Nullable
  private List<TransitAlertStopOrStationSelectRequest> stopsOrStations;

  @Nullable
  private List<AlertEntityResolution> resolutions;

  public TransitAlertEntitySelectRequestBuilder withEntityTypes(
    @Nullable List<AlertEntityType> entityTypes
  ) {
    this.entityTypes = entityTypes;
    return this;
  }

  public TransitAlertEntitySelectRequestBuilder withRoutes(
    @Nullable List<TransitAlertRouteSelectRequest> routes
  ) {
    this.routes = routes;
    return this;
  }

  public TransitAlertEntitySelectRequestBuilder withStopsOrStations(
    @Nullable List<TransitAlertStopOrStationSelectRequest> stopsOrStations
  ) {
    this.stopsOrStations = stopsOrStations;
    return this;
  }

  public TransitAlertEntitySelectRequestBuilder withResolutions(
    @Nullable List<AlertEntityResolution> resolutions
  ) {
    this.resolutions = resolutions;
    return this;
  }

  public TransitAlertEntitySelectRequest build() {
    return new TransitAlertEntitySelectRequest(this);
  }

  @Nullable
  List<AlertEntityType> entityTypes() {
    return entityTypes;
  }

  @Nullable
  List<TransitAlertRouteSelectRequest> routes() {
    return routes;
  }

  @Nullable
  List<TransitAlertStopOrStationSelectRequest> stopsOrStations() {
    return stopsOrStations;
  }

  @Nullable
  List<AlertEntityResolution> resolutions() {
    return resolutions;
  }
}
