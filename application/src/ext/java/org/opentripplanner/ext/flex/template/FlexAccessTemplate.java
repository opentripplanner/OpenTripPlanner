package org.opentripplanner.ext.flex.template;

import java.util.Collection;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.ext.flex.FlexParameters;
import org.opentripplanner.ext.flex.FlexPathDurations;
import org.opentripplanner.ext.flex.flexpathcalculator.FlexPathCalculator;
import org.opentripplanner.ext.flex.path.FlexStreetPath;
import org.opentripplanner.ext.flex.trip.FlexTrip;
import org.opentripplanner.place.api.NearbyStop;
import org.opentripplanner.street.api.path.StreetPath;
import org.opentripplanner.street.api.path.VertexArrival;
import org.opentripplanner.street.model.edge.Edge;
import org.opentripplanner.street.model.vertex.Vertex;
import org.opentripplanner.transfer.regular.model.PathTransfer;
import org.opentripplanner.transit.model.site.RegularStop;
import org.opentripplanner.transit.model.site.StopLocation;

class FlexAccessTemplate extends AbstractFlexTemplate {

  FlexAccessTemplate(
    FlexTrip<?, ?> trip,
    NearbyStop boardStop,
    int boardStopPosition,
    StopLocation alightStop,
    int alightStopPosition,
    FlexServiceDate date,
    FlexPathCalculator calculator,
    FlexParameters flexParameters
  ) {
    super(
      trip,
      boardStop,
      alightStop,
      boardStopPosition,
      alightStopPosition,
      date,
      calculator,
      flexParameters
    );
  }

  protected RegularStop getFinalStop(PathTransfer transfer) {
    return transfer.to instanceof RegularStop ? (RegularStop) transfer.to : null;
  }

  protected Collection<PathTransfer> getTransfersFromTransferStop(
    FlexAccessEgressCallbackAdapter callback
  ) {
    return callback.getTransfersFromStop(transferStop);
  }

  protected Vertex getFlexVertex(List<Edge> transferEdges) {
    return transferEdges.getFirst().getFromVertex();
  }

  protected FlexPathDurations calculateFlexPathDurations(FlexStreetPath flexPath, StreetPath path) {
    int preFlexTime = (int) accessEgress.duration().toSeconds();
    int flexTimeInSeconds = (int) flexPath.duration().toSeconds();
    int postFlexTime = (int) path.duration().toSeconds() - preFlexTime - flexTimeInSeconds;
    return new FlexPathDurations(
      preFlexTime,
      flexTimeInSeconds,
      postFlexTime,
      secondsFromStartOfTime
    );
  }

  protected FlexStreetPath getFlexPath(Vertex flexToVertex, FeedScopedId transferStopId) {
    var flexPath = calculator.calculateFlexPath(
      accessEgress.state().getVertex(),
      flexToVertex,
      boardStopPosition,
      alightStopPosition
    );

    if (flexPath == null) {
      return null;
    }

    return new FlexStreetPath(
      accessEgress.state().getVertex(),
      flexToVertex,
      accessEgress.stopId(),
      transferStopId,
      trip,
      boardStopPosition,
      alightStopPosition,
      serviceDate,
      flexPath,
      flexParameters,
      vertexArrival(accessEgress).endTime(),
      false
    );
  }

  protected StreetPath combinePaths(FlexStreetPath flexPath, @Nullable VertexArrival transferPath) {
    return transferPath == null
      ? StreetPath.concat(vertexArrival(accessEgress), flexPath.toVertexArrival())
      : StreetPath.concat(vertexArrival(accessEgress), flexPath.toVertexArrival(), transferPath);
  }
}
