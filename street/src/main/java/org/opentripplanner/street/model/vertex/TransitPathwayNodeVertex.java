package org.opentripplanner.street.model.vertex;

import org.opentripplanner.core.geometry.WgsCoordinate;
import org.opentripplanner.core.model.i18n.I18NString;
import org.opentripplanner.core.model.id.FeedScopedId;

public class TransitPathwayNodeVertex extends StationElementVertex {

  public TransitPathwayNodeVertex(FeedScopedId id, WgsCoordinate coordinate, I18NString name) {
    super(id, coordinate.longitude(), coordinate.latitude(), name);
  }
}
