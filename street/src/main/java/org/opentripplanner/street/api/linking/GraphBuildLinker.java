package org.opentripplanner.street.api.linking;

import java.util.Set;
import org.opentripplanner.street.model.edge.AreaGroup;
import org.opentripplanner.street.model.edge.StreetEdge;
import org.opentripplanner.street.model.vertex.IntersectionVertex;
import org.opentripplanner.street.model.vertex.OsmBoardingLocationVertex;
import org.opentripplanner.street.model.vertex.StationCentroidVertex;
import org.opentripplanner.street.model.vertex.StreetVertex;
import org.opentripplanner.street.model.vertex.TransitEntranceVertex;
import org.opentripplanner.street.model.vertex.TransitStopVertex;
import org.opentripplanner.street.model.vertex.VehicleParkingEntranceVertex;

/// Links the vertices created during the graph build permanently into the street network.
///
/// Each method covers one kind of link: it decides which street edges are eligible (walkable,
/// drivable) and which edges are created between the vertex and the street network. Linking may
/// split existing street edges; the split is permanent and becomes part of the serialized graph.
///
/// ## Levels
///
/// Some methods have a variant that takes the level of the vertex: the 0-based floor number, where
/// 0 is the ground level and negative numbers are below ground, as in GTFS `levels.txt` and the
/// OSM `level` tag. Such a vertex is linked to street edges on the same level if there are any
/// within the search radius, otherwise to the nearest edges regardless of their level. This keeps
/// an underground stop from being linked to the street above it, or a stop at street level from
/// being linked to a tunnel or bridge. Use the variant without a level if the level isn't known:
/// the vertex is then linked to the nearest edges, whatever their level.
///
/// This is the API for graph build modules. Linking temporary vertices at request time or for
/// real-time updates is not covered here.
///
/// We intend to hide this interface from the runtime code in the future, so that it is available
/// only to the graph builder. Don't use it outside the graph build.
public interface GraphBuildLinker {
  /// Link a transit stop to the nearest walkable street edges. This is what most stops need, since
  /// passengers reach them on foot.
  void linkTransitStop(TransitStopVertex stop);

  /// Like [#linkTransitStop(TransitStopVertex)], preferring street edges on the stop's level.
  ///
  /// @param level the level of the stop, see [Levels](#levels)
  void linkTransitStop(TransitStopVertex stop, double level);

  /// Link a transit stop to the nearest walkable street edges and make sure it is also connected to
  /// a drivable one. This is needed for stops used by flex trips or trips that carry cars, where
  /// routing must be able to reach the stop by car. If the walkable street edge isn't drivable, an
  /// additional link to the nearest drivable edge is created.
  void linkTransitStopForWalkAndCar(TransitStopVertex stop);

  /// Like [#linkTransitStopForWalkAndCar(TransitStopVertex)], preferring street edges on the
  /// stop's level.
  ///
  /// @param level the level of the stop, see [Levels](#levels)
  void linkTransitStopForWalkAndCar(TransitStopVertex stop, double level);

  /// Link a station entrance to the nearest walkable street edges.
  void linkTransitEntrance(TransitEntranceVertex entrance);

  /// Like [#linkTransitEntrance(TransitEntranceVertex)], preferring street edges on the entrance's
  /// level.
  ///
  /// @param level the level of the entrance, see [Levels](#levels)
  void linkTransitEntrance(TransitEntranceVertex entrance, double level);

  /// Link a station centroid to the nearest walkable street edges, so that the station can be used
  /// as a routing origin or destination.
  void linkStationCentroid(StationCentroidVertex centroid);

  /// Link a vehicle parking entrance to the nearest walkable street edges if it is walk-accessible,
  /// and to the nearest drivable street edges if it is car-accessible.
  void linkVehicleParkingEntrance(VehicleParkingEntranceVertex entrance);

  /// Link a boarding location, for example a tagged OSM node, to the nearest walkable street edges
  /// with platform connector edges.
  void linkBoardingLocation(OsmBoardingLocationVertex boardingLocation);

  /// Split the given edges of a platform mapped as a linear way where the boarding location meets
  /// them. Unlike the other methods, no edges between the boarding location and the platform are
  /// created: the caller decides how to connect to the returned attachment points.
  ///
  /// @return the vertices where the platform edges were split, or existing vertices if the boarding
  ///        location is close to an edge endpoint. Empty if the boarding location couldn't be
  ///        attached.
  Set<StreetVertex> linkToPlatformEdges(
    OsmBoardingLocationVertex boardingLocation,
    Set<StreetEdge> platformEdges
  );

  /// Add a vertex to a platform mapped as an area, connecting it to the visible vertices of the
  /// area with area edges.
  void linkToPlatformArea(IntersectionVertex vertex, AreaGroup areaGroup);
}
