package org.opentripplanner.raptor.rangeraptor.multicriteria.arrivals.stop;

import org.opentripplanner.raptor.api.model.RaptorAccessEgress;
import org.opentripplanner.raptor.api.view.PatternRideView;
import org.opentripplanner.raptor.spi.RaptorTransfer;
import org.opentripplanner.raptor.spi.RaptorTripSchedule;

/**
 * This class is responsible for creating StopArrivals which support accumulated criteria ONE.
 */
public class StopArrivalFactoryC1<T extends RaptorTripSchedule> implements McStopArrivalFactory<T> {

  @Override
  public McStopArrival<T> createAccessStopArrival(
    int departureTime,
    RaptorAccessEgress accessPath
  ) {
    return new AccessStopArrival<>(departureTime, accessPath);
  }

  @Override
  public McStopArrival<T> createTransitStopArrival(
    PatternRideView<T, McStopArrival<T>> ride,
    int alightStop,
    int stopArrivalTime,
    int c1
  ) {
    return new TransitStopArrival<>(
      ride.prevArrival(),
      alightStop,
      stopArrivalTime,
      c1,
      ride.boardStopPosition(),
      ride.trip()
    );
  }

  @Override
  public McStopArrival<T> createTransferStopArrival(
    McStopArrival<T> previous,
    RaptorTransfer transfer,
    int arrivalTime
  ) {
    return new TransferStopArrival<>(previous, transfer.stop(), arrivalTime, transfer.c1());
  }

  @Override
  public McStopArrival<T> createViaTransferStopArrival(
    McStopArrival<T> previous,
    RaptorTransfer viaTransfer,
    int arrivalTime,
    int viaWaitTime
  ) {
    return ViaStopArrival.ofViaTransfer(previous, viaTransfer, arrivalTime, viaWaitTime);
  }
}
