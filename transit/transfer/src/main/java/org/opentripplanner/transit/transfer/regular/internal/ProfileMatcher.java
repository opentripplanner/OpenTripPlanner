package org.opentripplanner.transit.transfer.regular.internal;

import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.opentripplanner.transit.transfer.regular.api.parameters.TransferProfileType;
import org.opentripplanner.transit.transfer.regular.api.preferences.AbstractUserPreferences;

/**
 * Finds the profile whose stored paths the Raptor transfers for some user preferences are created
 * from: the profile with the closest user preferences, see
 * {@link OverlaidTemplatePaths#closestProfile}. A warmup entry is matched like any other
 * preferences, so the transfers created for it when the server starts are made from the same paths
 * as a request with these preferences gets.
 * <p>
 * This class is immutable and thread-safe.
 */
final class ProfileMatcher {

  private final Comparator<AbstractUserPreferences<?>> declarationOrder;
  private final Set<TransferProfileType> configuredTypes;

  /**
   * If two profiles are the same distance from the user preferences, the one that is declared first
   * in the configuration is chosen.
   *
   * @param declaredProfiles the user preferences of the profiles in the order they are declared in
   */
  ProfileMatcher(List<AbstractUserPreferences<?>> declaredProfiles) {
    var order = new HashMap<AbstractUserPreferences<?>, Integer>();
    for (var profile : declaredProfiles) {
      order.putIfAbsent(profile, order.size());
    }
    this.declarationOrder = Comparator.comparingInt(p -> order.getOrDefault(p, Integer.MAX_VALUE));
    this.configuredTypes = typesOf(declaredProfiles);
  }

  /**
   * The profile the paths for {@code userPreferences} are read from: the profile with the closest
   * user preferences, {@code null} if there are no paths for the type of the preferences.
   *
   * @throws IllegalArgumentException if paths are stored, but none for the type of the preferences,
   *                                  and the type is not configured. A request can only use the
   *                                  transfers of a configured type.
   */
  @Nullable
  AbstractUserPreferences<?> closestProfile(
    OverlaidTemplatePaths<?> paths,
    AbstractUserPreferences<?> userPreferences
  ) {
    var profile = paths.closestProfile(userPreferences, declarationOrder);
    if (
      profile == null &&
      !paths.profiles().isEmpty() &&
      !configuredTypes.contains(userPreferences.type())
    ) {
      throw new IllegalArgumentException(
        "There is no transfer profile of the type " +
          userPreferences.type() +
          ", the transfers of that type are not configured."
      );
    }
    return profile;
  }

  /** The configured types that no paths were generated for at graph build. */
  Set<TransferProfileType> configuredTypesWithoutPaths(OverlaidTemplatePaths<?> paths) {
    var result = EnumSet.noneOf(TransferProfileType.class);
    result.addAll(configuredTypes);
    result.removeAll(typesOf(List.copyOf(paths.profiles())));
    return result;
  }

  private static Set<TransferProfileType> typesOf(List<AbstractUserPreferences<?>> profiles) {
    return profiles
      .stream()
      .map(AbstractUserPreferences::type)
      .collect(Collectors.toCollection(() -> EnumSet.noneOf(TransferProfileType.class)));
  }
}
