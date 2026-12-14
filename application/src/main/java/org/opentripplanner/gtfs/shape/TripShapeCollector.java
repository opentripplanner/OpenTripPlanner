package org.opentripplanner.gtfs.shape;

import com.google.common.collect.ArrayListMultimap;
import com.google.common.collect.ListMultimap;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.opentripplanner.core.model.deduplicator.DeduplicatorService;
import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.graph_builder.module.geometry.GeometryProcessor;
import org.opentripplanner.model.StopTime;
import org.opentripplanner.model.impl.TransitDataImportBuilder;
import org.opentripplanner.service.shape.model.CompactLineStringSequence;
import org.opentripplanner.service.shape.model.TripShapeFactory;
import org.opentripplanner.transit.model.network.TripPattern;
import org.opentripplanner.transit.model.site.StopLocation;
import org.opentripplanner.transit.model.timetable.Trip;

/**
 * Collects the shape of each trip while the trip patterns are generated, and chooses the shape of
 * each trip pattern from the shapes of its trips.
 */
public final class TripShapeCollector {

  private final GeometryProcessor geometryProcessor;
  private final DeduplicatorService deduplicator;

  private final Map<TripShapeKey, CompactLineStringSequence> tripShapeCache = new HashMap<>();

  private final Map<
    FeedScopedId,
    ListMultimap<CompactLineStringSequence, FeedScopedId>
  > tripIdsByShapeInPattern = new HashMap<>();

  private int numberOfTripsWithDifferentShape = 0;
  private int numberOfTripPatternsWithDifferentTripShapes = 0;

  public TripShapeCollector(GeometryProcessor geometryProcessor, DeduplicatorService deduplicator) {
    this.geometryProcessor = geometryProcessor;
    this.deduplicator = deduplicator;
  }

  public int numberOfTripsWithDifferentShape() {
    return numberOfTripsWithDifferentShape;
  }

  public int numberOfTripPatternsWithDifferentTripShapes() {
    return numberOfTripPatternsWithDifferentTripShapes;
  }

  public int numberOfComputedTripShapes() {
    return tripShapeCache.size();
  }

  public void addTrip(FeedScopedId tripPatternId, Trip trip, List<StopTime> stopTimes) {
    CompactLineStringSequence tripShape = tripShapeCache.computeIfAbsent(
      new TripShapeKey(trip.getShapeId(), stops(stopTimes), shapeDistTraveled(stopTimes)),
      key -> TripShapeFactory.fromLineStrings(geometryProcessor.createHopShapes(trip), deduplicator)
    );
    tripIdsByShapeInPattern
      .computeIfAbsent(tripPatternId, id -> ArrayListMultimap.create())
      .put(tripShape, trip.getId());
  }

  /**
   * Add the shape used by most trips of the pattern, and the shapes of the trips that differ from
   * it, to the data import.
   */
  public void addShapesToDataImport(TripPattern tripPattern, TransitDataImportBuilder dataImport) {
    FeedScopedId tripPatternId = tripPattern.getId();
    ListMultimap<CompactLineStringSequence, FeedScopedId> tripIdsByShape =
      tripIdsByShapeInPattern.get(tripPatternId);
    CompactLineStringSequence tripPatternShape = mostUsedShape(tripIdsByShape);
    dataImport.getShapesByTripPattern().put(tripPatternId, tripPatternShape);

    Map<FeedScopedId, CompactLineStringSequence> differingShapesByTrip = shapesByTripExcept(
      tripIdsByShape,
      tripPatternShape
    );
    if (!differingShapesByTrip.isEmpty()) {
      dataImport.getTripShapesByTripPattern().put(tripPatternId, differingShapesByTrip);
      numberOfTripsWithDifferentShape += differingShapesByTrip.size();
      numberOfTripPatternsWithDifferentTripShapes++;
    }
  }

  /**
   * The shape followed by most trips. If several shapes are followed by the same number of trips,
   * the shape of the trip with the lowest id wins so the result is reproducible.
   */
  private static CompactLineStringSequence mostUsedShape(
    ListMultimap<CompactLineStringSequence, FeedScopedId> tripIdsByShape
  ) {
    var entries = tripIdsByShape.asMap().entrySet().iterator();
    var mostUsed = entries.next();
    while (entries.hasNext()) {
      var entry = entries.next();
      if (isMoreUsed(entry.getValue(), mostUsed.getValue())) {
        mostUsed = entry;
      }
    }
    return mostUsed.getKey();
  }

  private static boolean isMoreUsed(
    Collection<FeedScopedId> tripIds,
    Collection<FeedScopedId> otherTripIds
  ) {
    return (
      tripIds.size() > otherTripIds.size() ||
      (tripIds.size() == otherTripIds.size() &&
        Collections.min(tripIds).compareTo(Collections.min(otherTripIds)) < 0)
    );
  }

  private static Map<FeedScopedId, CompactLineStringSequence> shapesByTripExcept(
    ListMultimap<CompactLineStringSequence, FeedScopedId> tripIdsByShape,
    CompactLineStringSequence excludedShape
  ) {
    Map<FeedScopedId, CompactLineStringSequence> shapesByTrip = new HashMap<>();
    for (var entry : tripIdsByShape.entries()) {
      CompactLineStringSequence tripShape = entry.getKey();
      if (!tripShape.equals(excludedShape)) {
        shapesByTrip.put(entry.getValue(), tripShape);
      }
    }
    return shapesByTrip;
  }

  private static List<StopLocation> stops(List<StopTime> stopTimes) {
    return stopTimes.stream().map(StopTime::getStop).toList();
  }

  @Nullable
  private static List<Double> shapeDistTraveled(List<StopTime> stopTimes) {
    if (!stopTimes.getFirst().isShapeDistTraveledSet()) {
      return null;
    }
    return stopTimes.stream().map(StopTime::getShapeDistTraveled).toList();
  }

  /**
   * The inputs that determine the hop shapes of a trip, see
   * {@link GeometryProcessor#createHopShapes(Trip)}. The shape id alone is not enough: the same
   * GTFS shape can be shared by trips that stop at different stops or have different
   * {@code shape_dist_traveled} values, and a trip without a shape id gets straight lines between
   * its stops.
   */
  private record TripShapeKey(
    @Nullable FeedScopedId shapeId,
    List<StopLocation> stops,
    @Nullable List<Double> shapeDistTraveled
  ) {}
}
