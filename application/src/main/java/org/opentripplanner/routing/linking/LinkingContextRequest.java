package org.opentripplanner.routing.linking;

import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.opentripplanner.model.GenericLocation;
import org.opentripplanner.routing.api.request.via.ViaLocation;
import org.opentripplanner.street.model.StreetMode;
import org.opentripplanner.utils.tostring.ToStringBuilder;

public class LinkingContextRequest {

  private static final LinkingContextRequest DEFAULT = new LinkingContextRequest();

  private final GenericLocation from;
  private final GenericLocation to;
  private final List<ViaLocation> viaLocations;
  private final StreetMode accessMode;
  private final StreetMode egressMode;
  private final StreetMode directMode;
  private final StreetMode transferMode;

  private LinkingContextRequest() {
    this.from = null;
    this.to = null;
    this.viaLocations = List.of();
    this.accessMode = StreetMode.NOT_SET;
    this.egressMode = StreetMode.NOT_SET;
    this.directMode = StreetMode.NOT_SET;
    this.transferMode = StreetMode.NOT_SET;
  }

  public LinkingContextRequest(LinkingContextRequestBuilder builder) {
    this.from = Objects.requireNonNull(builder.from());
    this.to = builder.to();
    this.viaLocations = List.copyOf(builder.viaLocations());
    this.accessMode = builder.accessMode();
    this.egressMode = builder.egressMode();
    this.directMode = builder.directMode();
    this.transferMode = builder.transferMode();
  }

  public static LinkingContextRequestBuilder of() {
    return new LinkingContextRequestBuilder(DEFAULT);
  }

  public LinkingContextRequestBuilder copyOf() {
    return new LinkingContextRequestBuilder(this);
  }

  public GenericLocation from() {
    return from;
  }

  @Nullable
  public GenericLocation to() {
    return to;
  }

  /**
   * All via locations in the order they should be visited. Only the visit via locations with a
   * coordinate are linked to the street graph, but the other via locations are still needed to
   * know which of the linked locations are adjacent to each other in the trip.
   */
  public List<ViaLocation> viaLocations() {
    return viaLocations;
  }

  public StreetMode accessMode() {
    return accessMode;
  }

  public StreetMode egressMode() {
    return egressMode;
  }

  public StreetMode directMode() {
    return directMode;
  }

  public StreetMode transferMode() {
    return transferMode;
  }

  @Override
  public boolean equals(Object o) {
    if (o == null || getClass() != o.getClass()) {
      return false;
    }
    var other = (LinkingContextRequest) o;
    return (
      Objects.equals(from, other.from) &&
      Objects.equals(to, other.to) &&
      Objects.equals(viaLocations, other.viaLocations) &&
      accessMode == other.accessMode &&
      egressMode == other.egressMode &&
      directMode == other.directMode &&
      transferMode == other.transferMode
    );
  }

  @Override
  public int hashCode() {
    return Objects.hash(from, to, viaLocations, accessMode, egressMode, directMode, transferMode);
  }

  @Override
  public String toString() {
    return ToStringBuilder.of(LinkingContextRequest.class)
      .addObj("from", from, DEFAULT.from)
      .addObj("to", to, DEFAULT.to)
      .addCol("viaLocations", viaLocations)
      .addEnum("accessMode", accessMode, DEFAULT.accessMode)
      .addEnum("egressMode", egressMode, DEFAULT.egressMode)
      .addEnum("directMode", directMode, DEFAULT.directMode)
      .addEnum("transferMode", transferMode, DEFAULT.transferMode)
      .toString();
  }
}
