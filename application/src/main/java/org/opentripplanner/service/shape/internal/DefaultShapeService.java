package org.opentripplanner.service.shape.internal;

import org.opentripplanner.core.model.deduplicator.DeduplicatorService;
import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.service.shape.ShapeRepositorySnapshot;
import org.opentripplanner.service.shape.ShapeService;
import org.opentripplanner.service.shape.model.CompactLineStringSequence;
import org.opentripplanner.service.shape.model.TripShapeFactory;
import org.opentripplanner.transit.model.network.TripPattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * A service over the given {@link ShapeRepositorySnapshot}. What it sees depends on what it is
 * created over:
 * <ul>
 *   <li>In request scope, create one per request over the snapshot of the request's transaction
 *       scope, so that the whole request sees one consistent view.</li>
 *   <li>On the writer thread, it can be created over the mutable {@code ShapeRepository}, which also
 *       implements the snapshot interface, to see the shapes added by the ongoing update. Such an
 *       instance must never be given to request threads.</li>
 * </ul>
 */
public class DefaultShapeService implements ShapeService {

  private static final Logger LOG = LoggerFactory.getLogger(DefaultShapeService.class);

  private final ShapeRepositorySnapshot shapes;

  public DefaultShapeService(ShapeRepositorySnapshot shapes) {
    this.shapes = shapes;
  }

  @Override
  public CompactLineStringSequence getTripPatternShape(TripPattern tripPattern) {
    var tripPatternShape = shapes.getTripPatternShape(tripPattern.getId());
    if (tripPatternShape == null) {
      LOG.warn("No shape found for trip pattern {}. Using straight lines.", tripPattern.getId());
      return TripShapeFactory.straightLines(tripPattern.getStopPattern(), DeduplicatorService.NOOP);
    }
    return tripPatternShape;
  }

  @Override
  public CompactLineStringSequence getTripShape(TripPattern tripPattern, FeedScopedId tripId) {
    var tripShape = shapes.getScheduledTripShape(tripPattern.getId(), tripId);
    if (tripShape != null) {
      return tripShape;
    }
    return getTripPatternShape(tripPattern);
  }
}
