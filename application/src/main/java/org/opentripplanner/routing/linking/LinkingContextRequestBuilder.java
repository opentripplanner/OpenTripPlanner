package org.opentripplanner.routing.linking;

import java.util.List;
import org.opentripplanner.model.GenericLocation;
import org.opentripplanner.routing.api.request.via.ViaLocation;
import org.opentripplanner.street.model.StreetMode;

public class LinkingContextRequestBuilder {

  private final LinkingContextRequest original;
  private GenericLocation from;
  private GenericLocation to;
  private List<ViaLocation> viaLocations;
  private StreetMode accessMode;
  private StreetMode egressMode;
  private StreetMode directMode;
  private StreetMode transferMode;

  public LinkingContextRequestBuilder(LinkingContextRequest original) {
    this.original = original;
    this.from = original.from();
    this.to = original.to();
    this.viaLocations = original.viaLocations();
    this.accessMode = original.accessMode();
    this.egressMode = original.egressMode();
    this.directMode = original.directMode();
    this.transferMode = original.transferMode();
  }

  public LinkingContextRequestBuilder withFrom(GenericLocation from) {
    this.from = from;
    return this;
  }

  public LinkingContextRequestBuilder withTo(GenericLocation to) {
    this.to = to;
    return this;
  }

  public LinkingContextRequestBuilder withViaLocations(List<ViaLocation> viaLocations) {
    this.viaLocations = viaLocations;
    return this;
  }

  public LinkingContextRequestBuilder withAccessMode(StreetMode accessMode) {
    this.accessMode = accessMode;
    return this;
  }

  public LinkingContextRequestBuilder withEgressMode(StreetMode egressMode) {
    this.egressMode = egressMode;
    return this;
  }

  public LinkingContextRequestBuilder withDirectMode(StreetMode directMode) {
    this.directMode = directMode;
    return this;
  }

  public LinkingContextRequestBuilder withTransferMode(StreetMode transferMode) {
    this.transferMode = transferMode;
    return this;
  }

  public GenericLocation from() {
    return from;
  }

  public GenericLocation to() {
    return to;
  }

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

  public LinkingContextRequest build() {
    LinkingContextRequest request = new LinkingContextRequest(this);
    return original.equals(request) ? original : request;
  }
}
