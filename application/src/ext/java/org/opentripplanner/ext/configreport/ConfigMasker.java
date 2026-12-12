package org.opentripplanner.ext.configreport;

import java.util.regex.Pattern;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.StringNode;

/**
 * Last line of defence when reporting the configuration. The config model has already masked
 * sensitive and unknown parameters (see {@code NodeAdapter#toMaskedJson(String)}). This class masks
 * all URLs in the values that are left, no matter which parameter holds the URL. A URL can hold a
 * credential in the user-info, the query or the path, and even the host name is sensitive in some
 * deployments, so the whole value is masked.
 */
public class ConfigMasker {

  public static final String MASK = "********";

  /** A scheme followed by a slash, like {@code https://}, {@code gs://} or {@code file:/}. */
  private static final Pattern URL = Pattern.compile(
    "^[a-zA-Z][a-zA-Z0-9+.-]*:/.*",
    Pattern.DOTALL
  );

  /** Return a masked copy of the given node. */
  public JsonNode mask(JsonNode node) {
    if (node.isObject()) {
      var result = JsonNodeFactory.instance.objectNode();
      node.properties().forEach(e -> result.set(e.getKey(), mask(e.getValue())));
      return result;
    }
    if (node.isArray()) {
      var result = JsonNodeFactory.instance.arrayNode();
      node.forEach(e -> result.add(mask(e)));
      return result;
    }
    if (node.isString() && isUrl(node.asString())) {
      return StringNode.valueOf(MASK);
    }
    return node;
  }

  static boolean isUrl(String text) {
    return URL.matcher(text).matches();
  }
}
