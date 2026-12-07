package org.opentripplanner.transit.api.request;

import java.time.Instant;
import java.util.Collection;
import org.opentripplanner.transit.model.site.StopLocation;
import org.opentripplanner.transit.service.ArrivalDeparture;

public class StopCallsRequestBuilder {

  private final Collection<StopLocation> stopLocations;
  private final Instant startTime;
  private final Instant endTime;
  private ArrivalDeparture arrivalDeparture = ArrivalDeparture.BOTH;
  private int numberOfCalls = Integer.MAX_VALUE;
  private CancellationPolicy cancellationPolicy = CancellationPolicy.INCLUDE_CANCELLATIONS;

  StopCallsRequestBuilder(
    Collection<StopLocation> stopLocations,
    Instant startTime,
    Instant endTime
  ) {
    this.stopLocations = stopLocations;
    this.startTime = startTime;
    this.endTime = endTime;
  }

  public StopCallsRequestBuilder withArrivalDeparture(ArrivalDeparture arrivalDeparture) {
    this.arrivalDeparture = arrivalDeparture;
    return this;
  }

  /** Limit the number of calls returned. By default, all calls in the time window are returned. */
  public StopCallsRequestBuilder withNumberOfCalls(int numberOfCalls) {
    this.numberOfCalls = numberOfCalls;
    return this;
  }

  public StopCallsRequestBuilder withCancellationPolicy(CancellationPolicy cancellationPolicy) {
    this.cancellationPolicy = cancellationPolicy;
    return this;
  }

  public StopCallsRequest build() {
    return new StopCallsRequest(
      stopLocations,
      startTime,
      endTime,
      arrivalDeparture,
      numberOfCalls,
      cancellationPolicy
    );
  }
}
