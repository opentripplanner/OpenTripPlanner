package org.opentripplanner.street.api.search;

import java.util.Optional;
import org.opentripplanner.street.api.path.StreetPath;

/// A street search from an origin to a destination, which stays on the street network for the
/// whole way, optionally visiting via locations in order.
public interface DirectStreetSearch {
  /// Find the path from the origin to the destination of the request. With via locations, the path
  /// is made up of one part for each search between two consecutive locations.
  ///
  /// @return the path, or empty if no path is found within the limits of the request
  Optional<StreetPath> findPath(DirectStreetSearchRequest request);
}
