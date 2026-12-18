package org.opentripplanner.standalone.config.framework.file;

import static org.opentripplanner.standalone.config.framework.file.IncludeFileDirective.includeFileDirective;
import static org.opentripplanner.standalone.config.framework.project.EnvironmentVariableReplacer.insertEnvironmentDirectives;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.jspecify.annotations.Nullable;
import org.opentripplanner.framework.application.OtpAppException;
import org.opentripplanner.standalone.config.framework.project.EnvironmentVariableReplacer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.core.JacksonException;
import tools.jackson.core.json.JsonReadFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.MissingNode;

/**
 * Generic config file loader. This is used to load all configuration files.
 * <p>
 * This class is also provide logging when a config file is loaded. We load and parse config
 * files early to reveal syntax errors without waiting for graph build.
 */
public class ConfigFileLoader {

  private static final Logger LOG = LoggerFactory.getLogger(ConfigFileLoader.class);

  private final ObjectMapper mapper = JsonMapper.builder()
    // Configure mapper
    .enable(JsonReadFeature.ALLOW_JAVA_COMMENTS)
    .enable(JsonReadFeature.ALLOW_UNQUOTED_PROPERTY_NAMES)
    .build();

  @Nullable
  private File configDir = null;

  @Nullable
  private String jsonFallback = null;

  private ConfigFileLoader() {}

  public static ConfigFileLoader of() {
    return new ConfigFileLoader();
  }

  public ConfigFileLoader withConfigDir(File configDir) {
    this.configDir = assertConfigDirExist(configDir);
    return this;
  }

  public ConfigFileLoader withJsonFallback(String jsonFallback) {
    this.jsonFallback = jsonFallback;
    return this;
  }

  /**
   * Generic method to parse the given json and return a JsonNode tree. The {@code source} is used
   * to generate a proper error message in case the string is not a proper JSON document. The
   * directives {@code ${file:NAME}} and {@code ${env:NAME}} are replaced before the text is
   * parsed.
   */
  public static JsonNode nodeFromString(String json, String source) {
    return of().stringToJsonNode(json, source);
  }

  /**
   * Parse a config serialized with the graph. The directives were replaced when the config was
   * first loaded, so they are not replaced again. Variables like {@code ${NAME}} are kept in the
   * tree, and resolved when the values are read.
   */
  public static JsonNode nodeFromSerializedString(String json, String source) {
    if (json == null || json.isBlank()) {
      return MissingNode.getInstance();
    }
    try {
      return of().mapper.readTree(json);
    } catch (JacksonException e) {
      LOG.error("Error while parsing config '{}'.", source, e);
      throw new OtpAppException("Failed to load config: " + source);
    }
  }

  /**
   * Load the configuration file as a JsonNode tree. An empty node is returned if the given
   * {@code configDir} is {@code null} or config file is NOT found.
   * <p>
   * This is public to allow loading configuration files from tests like the SpeedTest.
   *
   * @see #loadJsonFile for more details.
   */
  public JsonNode loadFromFile(String filename) {
    // Use default parameters if no configDir is available.
    if (configDir == null) {
      if (jsonFallback != null) {
        return stringToJsonNode(jsonFallback, filename);
      }
      LOG.warn("Config '{}' not loaded, using defaults. Config directory not set.", filename);
      return MissingNode.getInstance();
    }
    return loadJsonFile(new File(configDir, filename));
  }

  /**
   * Open and parse the JSON file at the given path into a Jackson JSON tree. Comments and unquoted
   * keys are allowed. Returns an empty node if the file does not exist. Throws an exception if the
   * file contains syntax errors or cannot be parsed for some other reason.
   * <p>
   * We do not require any JSON config files to be present because that would get in the way of
   * the simplest rapid deployment workflow. Therefore we return an empty JSON node when the file is
   * missing, causing us to fall back on all the default values as if there was a JSON file present
   * with no fields defined.
   */
  private JsonNode loadJsonFile(File file) {
    try (var is = new FileInputStream(file)) {
      String configString = new String(is.readAllBytes(), StandardCharsets.UTF_8);
      JsonNode node = stringToJsonNode(configString, file.toString());
      LOG.info("Load JSON configuration file '{}'", file.getPath());
      LOG.info("Summarizing '{}': {}", file.getName(), ConfigFileRedactor.toRedactedString(node));
      return node;
    } catch (FileNotFoundException ex) {
      LOG.info("File '{}' is not present. Using default configuration.", file);
      return MissingNode.getInstance();
    } catch (IOException e) {
      LOG.error("Error while parsing JSON config file '{}': {}", file, e.getMessage());
      throw new RuntimeException(e.getLocalizedMessage(), e);
    }
  }

  /**
   * Convert a String into JsonNode. Comments and unquoted fields are allowed in the given {@code
   * jsonAsString} input. The {@code ${file:NAME}} and {@code ${env:NAME}} directives are replaced
   * in the text before it is parsed. Variables like {@code ${NAME}} are kept in the tree, and
   * resolved when the values are read.
   *
   * @param source is used only to generate a human friendly error message in case of an error
   *               parsing the JSON or inserting environment variables.
   */
  private JsonNode stringToJsonNode(String jsonAsString, String source) {
    if (jsonAsString == null || jsonAsString.isBlank()) {
      return MissingNode.getInstance();
    }
    jsonAsString = includeFileDirective(configDir, jsonAsString, source);
    jsonAsString = insertEnvironmentDirectives(jsonAsString, source);
    try {
      var node = mapper.readTree(jsonAsString);
      assertNoVariablesInKeys(node, source);
      return node;
    } catch (JacksonException ie) {
      LOG.error("Error while parsing config '{}'.", source, ie);
      if (EnvironmentVariableReplacer.containsVariable(jsonAsString)) {
        throw new OtpAppException(
          "Failed to load config: %s. A variable like '${NAME}' is only replaced inside a " +
            "JSON string value. Use '${env:NAME}' to insert an environment variable anywhere " +
            "in the config text.",
          source
        );
      }
      throw new OtpAppException("Failed to load config: " + source);
    }
  }

  /**
   * Variables are resolved in values only. A variable in a key used to be replaced, before the
   * text was parsed. Fail with a helpful message, instead of reporting an unknown parameter.
   */
  private static void assertNoVariablesInKeys(JsonNode node, String source) {
    if (node.isObject()) {
      for (var e : node.properties()) {
        if (EnvironmentVariableReplacer.containsVariable(e.getKey())) {
          throw new OtpAppException(
            "The JSON key '%s' in config '%s' contains a variable. Variables like '${NAME}' are " +
              "only replaced in values, use '${env:NAME}' to insert an environment variable in a key.",
            e.getKey(),
            source
          );
        }
        assertNoVariablesInKeys(e.getValue(), source);
      }
    } else if (node.isArray()) {
      for (var it : node) {
        assertNoVariablesInKeys(it, source);
      }
    }
  }

  public static File assertConfigDirExist(File configDir) {
    // Config dir not set, using defaults
    if (configDir == null) {
      return null;
    }
    if (!configDir.isDirectory()) {
      throw new IllegalArgumentException(configDir + " is not a readable configuration directory.");
    }
    return configDir;
  }
}
