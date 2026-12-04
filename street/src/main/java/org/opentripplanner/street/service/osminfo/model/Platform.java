package org.opentripplanner.street.service.osminfo.model;

import java.util.Set;
import org.locationtech.jts.geom.Geometry;
import org.opentripplanner.core.model.i18n.I18NString;

public record Platform(I18NString name, Geometry geometry, Set<String> references) {}
