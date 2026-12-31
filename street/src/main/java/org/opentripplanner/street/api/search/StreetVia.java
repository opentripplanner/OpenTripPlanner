package org.opentripplanner.street.api.search;

import java.time.Duration;
import java.util.Objects;
import java.util.Set;
import org.opentripplanner.street.model.vertex.Vertex;
import org.opentripplanner.utils.tostring.ToStringBuilder;

/// A location which a [DirectStreetSearchRequest] visits between the origin and the destination.
public final class StreetVia {

  private final Set<Vertex> vertices;
  private final Duration minimumWaitTime;

  /// @param vertices        the vertices the location is linked to, at least one
  /// @param minimumWaitTime the minimum time spent at the location before continuing
  public StreetVia(Set<Vertex> vertices, Duration minimumWaitTime) {
    this.vertices = DirectStreetSearchRequest.requireLinked(vertices, "via location");
    this.minimumWaitTime = Objects.requireNonNull(minimumWaitTime);
    if (minimumWaitTime.isNegative()) {
      throw new IllegalArgumentException("Negative minimum wait time: " + minimumWaitTime);
    }
  }

  /// The vertices the location is linked to.
  public Set<Vertex> vertices() {
    return vertices;
  }

  /// The minimum time spent at the location before continuing.
  public Duration minimumWaitTime() {
    return minimumWaitTime;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (o == null || getClass() != o.getClass()) {
      return false;
    }
    StreetVia that = (StreetVia) o;
    return vertices.equals(that.vertices) && minimumWaitTime.equals(that.minimumWaitTime);
  }

  @Override
  public int hashCode() {
    return Objects.hash(vertices, minimumWaitTime);
  }

  @Override
  public String toString() {
    return ToStringBuilder.of(StreetVia.class)
      .addCol("vertices", vertices)
      .addDuration("minimumWaitTime", minimumWaitTime)
      .toString();
  }
}
