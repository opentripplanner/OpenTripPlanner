package org.opentripplanner.street.model.vertex;

import java.util.List;
import java.util.function.Predicate;
import java.util.stream.Stream;
import org.opentripplanner.core.model.accessibility.Accessibility;
import org.opentripplanner.core.model.i18n.I18NString;
import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.street.geometry.WgsCoordinate;
import org.opentripplanner.street.model.edge.Edge;
import org.opentripplanner.street.model.edge.StreetTransitEntranceLink;

public class TransitEntranceVertex extends StationElementVertex {

  private static final Predicate<Edge> STREET_LINK = StreetTransitEntranceLink.class::isInstance;

  private final Accessibility wheelchairAccessibility;

  public TransitEntranceVertex(
    FeedScopedId id,
    WgsCoordinate coordinate,
    I18NString name,
    Accessibility accessibility
  ) {
    super(id, coordinate.longitude(), coordinate.latitude(), name);
    this.wheelchairAccessibility = accessibility;
  }

  public Accessibility getWheelchairAccessibility() {
    return wheelchairAccessibility;
  }

  /// The street linker creates links in pairs, so checking outgoing links is sufficient.
  public boolean isLinkedToStreet() {
    return hasAnyOutgoingMatching(STREET_LINK);
  }

  /// A snapshot of the street links in both directions, excluding station pathways.
  public List<Edge> streetLinks() {
    return Stream.concat(getOutgoing().stream(), getIncoming().stream())
      .filter(STREET_LINK)
      .toList();
  }
}
