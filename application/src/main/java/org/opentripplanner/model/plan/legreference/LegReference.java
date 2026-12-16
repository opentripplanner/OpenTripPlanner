package org.opentripplanner.model.plan.legreference;

import org.jspecify.annotations.Nullable;
import org.opentripplanner.model.plan.Leg;
import org.opentripplanner.service.shape.ShapeService;
import org.opentripplanner.service.transitalert.TransitAlertService;
import org.opentripplanner.transit.service.TransitService;

/**
 * Marker interface for various types of leg references
 */
public interface LegReference {
  @Nullable
  Leg getLeg(
    TransitService transitService,
    ShapeService shapeService,
    TransitAlertService transitAlertService
  );
}
