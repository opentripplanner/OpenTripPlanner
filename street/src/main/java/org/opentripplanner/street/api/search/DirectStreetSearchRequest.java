package org.opentripplanner.street.api.search;

import java.time.Duration;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.opentripplanner.street.api.request.StreetSearchRequest;
import org.opentripplanner.street.model.vertex.Vertex;

/// The request of a [DirectStreetSearch].
///
/// Each location must be linked to at least one vertex. Linking the locations, and reporting the
/// ones which can't be linked to the user, is done before the search, by the caller.
public final class DirectStreetSearchRequest {

  private final StreetSearchRequest request;
  private final Set<Vertex> from;
  private final List<StreetVia> vias;
  private final Set<Vertex> to;
  private final Duration maxDuration;

  private DirectStreetSearchRequest(Builder builder) {
    this.request = Objects.requireNonNull(builder.request);
    this.from = requireLinked(builder.from, "origin");
    this.vias = List.copyOf(builder.vias);
    this.to = requireLinked(builder.to, "destination");
    this.maxDuration = Objects.requireNonNull(builder.maxDuration);
  }

  public static Builder of() {
    return new Builder();
  }

  /// Check that a location is linked to at least one vertex.
  static Set<Vertex> requireLinked(Set<Vertex> vertices, String location) {
    if (vertices.isEmpty()) {
      throw new IllegalArgumentException("The " + location + " is not linked to any vertex");
    }
    return Collections.unmodifiableSet(vertices);
  }

  /// The street request for the search from the origin. The search starts at its start time,
  /// which is the latest arrival time for arriveBy searches, and uses its mode.
  public StreetSearchRequest request() {
    return request;
  }

  /// The vertices of the origin.
  public Set<Vertex> from() {
    return from;
  }

  /// The locations to visit in order between the origin and the destination.
  public List<StreetVia> vias() {
    return vias;
  }

  /// The vertices of the destination.
  public Set<Vertex> to() {
    return to;
  }

  /// The maximum time spent traveling from the origin to the destination. Time spent waiting at
  /// via locations is not included.
  public Duration maxDuration() {
    return maxDuration;
  }

  public static final class Builder {

    private StreetSearchRequest request;
    private Set<Vertex> from = Set.of();
    private List<StreetVia> vias = List.of();
    private Set<Vertex> to = Set.of();
    private Duration maxDuration;

    private Builder() {}

    public Builder withRequest(StreetSearchRequest request) {
      this.request = request;
      return this;
    }

    public Builder withFrom(Set<Vertex> from) {
      this.from = from;
      return this;
    }

    public Builder withVias(List<StreetVia> vias) {
      this.vias = vias;
      return this;
    }

    public Builder withTo(Set<Vertex> to) {
      this.to = to;
      return this;
    }

    public Builder withMaxDuration(Duration maxDuration) {
      this.maxDuration = maxDuration;
      return this;
    }

    public DirectStreetSearchRequest build() {
      return new DirectStreetSearchRequest(this);
    }
  }
}
