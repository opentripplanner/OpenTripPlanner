package org.opentripplanner.standalone.config.framework.json;

import java.util.function.Function;
import org.jspecify.annotations.Nullable;
import org.opentripplanner.framework.application.OtpAppException;
import org.opentripplanner.standalone.config.framework.project.EnvironmentVariableReplacer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.StringNode;

/**
 * Resolve variables like {@code ${NAME}} in config values when the value is read. The parsed
 * config keeps the placeholders, so the values are not stored in the serialized graph.
 * <p>
 * A config file read at startup fails if a variable does not exist, see {@link #FAIL_ON_MISSING}.
 * A config embedded in the graph may be loaded in another environment than the one it was built
 * in. Then a missing variable is kept as is and logged, see {@link #KEEP_MISSING}. A string
 * parameter which is used and needs the value then fails, for example when OTP connects to a
 * service with a missing credential. An optional parameter of another type, like a number or a
 * duration, cannot hold the placeholder, so it gets its default value.
 */
public final class ConfigVariableResolver {

  private static final Logger LOG = LoggerFactory.getLogger(ConfigVariableResolver.class);

  /** Resolve environment variables and project info, fail if a variable does not exist. */
  public static final ConfigVariableResolver FAIL_ON_MISSING = new ConfigVariableResolver(
    EnvironmentVariableReplacer::lookup,
    true
  );

  /**
   * Resolve environment variables and project info, keep the placeholder and log a warning if a
   * variable does not exist.
   */
  public static final ConfigVariableResolver KEEP_MISSING = new ConfigVariableResolver(
    EnvironmentVariableReplacer::lookup,
    false
  );

  private final Function<String, String> lookup;
  private final boolean failOnMissing;

  private ConfigVariableResolver(Function<String, String> lookup, boolean failOnMissing) {
    this.lookup = lookup;
    this.failOnMissing = failOnMissing;
  }

  /**
   * Resolve variables with the given {@code lookup}, and fail if it returns {@code null}. Use this
   * in tests.
   */
  public static ConfigVariableResolver of(Function<String, String> lookup) {
    return new ConfigVariableResolver(lookup, true);
  }

  /**
   * Return a node where all variables are replaced. The given node is returned as is if it is not a
   * string, or if it has no variables.
   */
  JsonNode resolve(JsonNode node, NodeAdapter context, @Nullable String paramName) {
    if (!node.isString()) {
      return node;
    }
    String text = node.asString();
    if (!EnvironmentVariableReplacer.containsVariable(text)) {
      return node;
    }
    return StringNode.valueOf(
      EnvironmentVariableReplacer.insertVariables(text, lookup, name ->
        missingValue(name, context, paramName)
      )
    );
  }

  /**
   * Return {@code true} if the given value has a variable which does not exist, and is kept as is.
   * This is only possible with {@link #KEEP_MISSING}.
   */
  boolean keepsMissingVariable(JsonNode node) {
    return (
      !failOnMissing &&
      node.isString() &&
      EnvironmentVariableReplacer.containsMissingVariable(node.asString(), lookup)
    );
  }

  private String missingValue(String name, NodeAdapter context, @Nullable String paramName) {
    String path = paramName == null ? context.contextPath() : context.fullPath(paramName);
    if (failOnMissing) {
      throw new OtpAppException(
        "Environment variable '%s' not found in the system environment variables. Parameter: %s. Source: %s.",
        name,
        path,
        context.source()
      );
    }
    LOG.warn(
      "Environment variable '{}' not found, the placeholder is kept. Parameter: {}. Source: {}.",
      name,
      path,
      context.source()
    );
    return "${" + name + "}";
  }
}
