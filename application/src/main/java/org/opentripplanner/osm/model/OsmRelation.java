package org.opentripplanner.osm.model;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.opentripplanner.osm.OsmProvider;

public class OsmRelation extends OsmEntity {

  /** The networks of cycling routes, see https://wiki.openstreetmap.org/wiki/Key:network */
  private static final Set<String> BICYCLE_NETWORKS = Set.of("icn", "ncn", "rcn", "lcn");

  private final List<OsmRelationMember> members;

  OsmRelation(
    long id,
    Map<String, String> tags,
    OsmProvider osmProvider,
    List<OsmRelationMember> members
  ) {
    super(id, tags, osmProvider);
    this.members = Collections.unmodifiableList(members);
  }

  public static OsmRelationBuilder of() {
    return new OsmRelationBuilder();
  }

  public OsmRelationBuilder copy() {
    return new OsmRelationBuilder(this);
  }

  public List<OsmRelationMember> getMembers() {
    return members;
  }

  public String toString() {
    return "osm relation " + id;
  }

  @Override
  public String url() {
    return String.format("https://www.openstreetmap.org/relation/%d", getId());
  }

  /**
   * Whether this is a route for bicycles. It may be shared with other modes, for example
   * {@code route=bicycle;foot}.
   */
  public boolean isBicycleRoute() {
    return (
      isRoute() &&
      (isTag("route", "bicycle") ||
        (isList("route") && getMultiTagValues(Set.of("route")).contains("bicycle")))
    );
  }

  /**
   * The networks this bicycle route belongs to, never empty. A route without a network is treated
   * like a local one, {@code lcn}.
   * <p>
   * A route can have several networks, also those of other modes that share it, for example
   * {@code network=rcn;rwn}. Only the cycling networks are returned, or {@code lcn} if there are
   * none.
   * <p>
   * If a route is just for bicycles, its single network is returned unchanged, even if it isn't a
   * cycling network, so that values like {@code lcn-old} don't count as {@code lcn}.
   */
  public Set<String> bicycleNetworks() {
    if (isTag("route", "bicycle") && !isList("network")) {
      return Set.of(getTagOpt("network").orElse("lcn"));
    }
    var networks = getMultiTagValues(Set.of("network"));
    networks.retainAll(BICYCLE_NETWORKS);
    return networks.isEmpty() ? Set.of("lcn") : networks;
  }

  public boolean isRoute() {
    return isType("route");
  }

  public boolean isRoadRoute() {
    return isRoute() && isTag("route", "road");
  }

  public boolean isRestriction() {
    return isType("restriction");
  }

  public boolean isPublicTransport() {
    return isType("public_transport");
  }

  public boolean isMultiPolygon() {
    return isType("multipolygon");
  }

  public boolean isStopArea() {
    return isPublicTransport() && isTag("public_transport", "stop_area");
  }

  private boolean isType(String type) {
    return isTag("type", type);
  }

  /** Whether the value of the tag is a list like {@code bicycle;foot}. */
  private boolean isList(String tag) {
    var value = getTag(tag);
    return value != null && value.contains(";");
  }
}
