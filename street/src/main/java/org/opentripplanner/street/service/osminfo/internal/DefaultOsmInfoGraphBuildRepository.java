package org.opentripplanner.street.service.osminfo.internal;

import com.carrotsearch.hppc.ObjectDoubleHashMap;
import jakarta.inject.Inject;
import java.io.Serializable;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import org.opentripplanner.street.model.TurnRestriction;
import org.opentripplanner.street.model.edge.Area;
import org.opentripplanner.street.model.edge.AreaEdge;
import org.opentripplanner.street.model.edge.AreaGroup;
import org.opentripplanner.street.model.edge.Edge;
import org.opentripplanner.street.service.osminfo.OsmInfoGraphBuildRepository;
import org.opentripplanner.street.service.osminfo.model.Platform;
import org.opentripplanner.utils.tostring.ToStringBuilder;

public class DefaultOsmInfoGraphBuildRepository
  implements OsmInfoGraphBuildRepository, Serializable
{

  private static final double MULTIPLE_LEVELS = Double.NaN;
  private final Map<Edge, Platform> platforms = new HashMap<>();
  private final Map<Area, Platform> areaPlatforms = new HashMap<>();
  private final Set<TurnRestriction> turnRestrictions = new LinkedHashSet<>();
  private final ObjectDoubleHashMap<Edge> levels = new ObjectDoubleHashMap<>();
  private final ObjectDoubleHashMap<AreaGroup> areaGroupLevels = new ObjectDoubleHashMap<>();

  @Inject
  public DefaultOsmInfoGraphBuildRepository() {}

  @Override
  public void addPlatform(Edge edge, Platform platform) {
    Objects.requireNonNull(edge);
    Objects.requireNonNull(platform);
    this.platforms.put(edge, platform);
  }

  @Override
  public void addPlatform(Area area, Platform platform) {
    Objects.requireNonNull(area);
    Objects.requireNonNull(platform);
    this.areaPlatforms.put(area, platform);
  }

  @Override
  public void addLevel(Edge edge, double level) {
    Objects.requireNonNull(edge);
    if (level != 0) {
      this.levels.put(edge, level);
    }
  }

  @Override
  public void addLevel(AreaGroup areaGroup, double level) {
    Objects.requireNonNull(areaGroup);
    if (level != 0) {
      this.areaGroupLevels.put(areaGroup, level);
    }
  }

  @Override
  public void recordAsMultiLevel(AreaGroup areaGroup) {
    Objects.requireNonNull(areaGroup);
    this.areaGroupLevels.put(areaGroup, MULTIPLE_LEVELS);
  }

  @Override
  public void recordAsMultiLevel(Edge edge) {
    Objects.requireNonNull(edge);
    this.levels.put(edge, MULTIPLE_LEVELS);
  }

  @Override
  public OptionalDouble findSingleLevel(Edge edge) {
    double level = rawLevel(edge);
    // NaN marks an edge spanning several levels: it has no single level.
    return Double.isNaN(level) ? OptionalDouble.empty() : OptionalDouble.of(level);
  }

  @Override
  public void splitEdge(Edge original, Iterable<? extends Edge> halves) {
    double level = rawLevel(original);
    levels.remove(original);
    // NaN != 0, so the multilevel marker carries over to the halves as well.
    if (level != 0) {
      halves.forEach(half -> levels.put(half, level));
    }
  }

  private double rawLevel(Edge edge) {
    if (edge instanceof AreaEdge areaEdge) {
      return areaGroupLevels.getOrDefault(areaEdge.getArea(), 0);
    }
    return levels.getOrDefault(edge, 0);
  }

  @Override
  public void addTurnRestriction(TurnRestriction turnRestriction) {
    Objects.requireNonNull(turnRestriction);
    this.turnRestrictions.add(turnRestriction);
  }

  @Override
  public Optional<Platform> findPlatform(Edge edge) {
    return Optional.ofNullable(platforms.get(edge));
  }

  @Override
  public Optional<Platform> findPlatform(Area area) {
    return Optional.ofNullable(areaPlatforms.get(area));
  }

  @Override
  public Collection<TurnRestriction> listTurnRestrictions() {
    return turnRestrictions;
  }

  @Override
  public String toString() {
    return ToStringBuilder.of(DefaultOsmInfoGraphBuildRepository.class)
      .addNum("Linear platforms", platforms.size())
      .addNum("Area platforms", areaPlatforms.size())
      .addNum("Edges with a level", levels.size())
      .addNum("Area groups with a level", areaGroupLevels.size())
      .toString();
  }
}
