package org.opentripplanner.standalone.config.framework.project;

import static java.util.Map.entry;
import static org.opentripplanner.model.projectinfo.OtpProjectInfo.projectInfo;

import java.util.Map;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import org.opentripplanner.framework.application.OtpAppException;

/**
 * Replaces variable placeholders in config text with the current system environment variable
 * values. There are two kinds of placeholders:
 * <ul>
 *   <li>{@code ${env:NAME}} is a directive. It is replaced in the config text before the JSON is
 *       parsed, see {@link #insertEnvironmentDirectives(String, String)}. It can be used anywhere
 *       in the text, also in JSON keys and outside quotes.</li>
 *   <li>{@code ${NAME}} is a variable. It is replaced in a parameter value when the value is
 *       read, see {@link #insertVariables(String, Function, Function)}. The parsed config keeps
 *       the placeholder, so the value is not stored in the graph or reported.</li>
 * </ul>
 * The name must consist of only alphanumerical characters (a-z, A-Z, 0-9), dot `.` and
 * underscore '_'.
 * <p>
 * The following OTP Project info is also available in addition to system environment variables:
 *
 * <ul>
 *   <li>{@code maven.version} - Full Maven version string, including the SNAPSHOT qualifier if
 *       present.</li>
 *   <li>{@code maven.version.short} - Maven version without the SNAPSHOT qualifier</li>
 *   <li>{@code maven.version.major} - Major version number</li>
 *   <li>{@code maven.version.minor} - Minor version number</li>
 *   <li>{@code maven.version.patch} - Patch version number</li>
 *   <li>{@code maven.version.qualifier} - Maven SNAPSHOT qualifier.</li>
 *   <li>{@code git.branch} - Git branch</li>
 *   <li>{@code git.commit} - Git commit hash</li>
 *   <li>{@code git.commit.timestamp} - Timestamp for the Git commit.</li>
 * </ul>
 */
public class EnvironmentVariableReplacer {

  /** A directive like {@code ${env:NAME}}. */
  private static final Pattern ENV_DIRECTIVE = Pattern.compile("\\$\\{env:([.\\w]+)}");

  /** A variable like {@code ${NAME}}. */
  private static final Pattern VARIABLE = Pattern.compile("\\$\\{([.\\w]+)}");

  private static final Map<String, String> PROJECT_INFO = Map.ofEntries(
    entry("maven.version", projectInfo().version.version),
    entry("maven.version.short", projectInfo().version.unqualifiedVersion()),
    entry("maven.version.major", Integer.toString(projectInfo().version.major)),
    entry("maven.version.minor", Integer.toString(projectInfo().version.minor)),
    entry("maven.version.patch", Integer.toString(projectInfo().version.patch)),
    entry("maven.version.qualifier", projectInfo().version.qualifier),
    entry("graph.file.header", projectInfo().graphFileHeaderInfo.asString()),
    entry(
      "otp.serialization.version.id",
      projectInfo().graphFileHeaderInfo.otpSerializationVersionId()
    ),
    entry("git.branch", projectInfo().versionControl.branch),
    entry("git.commit", projectInfo().versionControl.commit),
    entry("git.commit.timestamp", projectInfo().versionControl.commitTime)
  );

  /**
   * Replace each directive like '${env:NAME}' in the given config text with the value of the
   * environment variable or project info with the same name.
   *
   * @param source is used only to generate a human friendly error message in case the text contains
   *               a directive which cannot be found.
   * @throws OtpAppException if a directive exists in the {@code text}, but the environment variable
   *                         does not exist.
   */
  public static String insertEnvironmentDirectives(String text, String source) {
    return replace(ENV_DIRECTIVE.matcher(text), EnvironmentVariableReplacer::lookup, name -> {
      throw new OtpAppException(
        "Environment variable name '%s' in config '%s' not found in the system environment variables.",
        name,
        source
      );
    });
  }

  /** Return {@code true} if the text contains a variable like '${NAME}'. */
  public static boolean containsVariable(String text) {
    return VARIABLE.matcher(text).find();
  }

  /**
   * Return {@code true} if the text contains a variable like '${NAME}' for which the given
   * {@code lookup} returns {@code null}.
   */
  public static boolean containsMissingVariable(String text, Function<String, String> lookup) {
    var matcher = VARIABLE.matcher(text);
    while (matcher.find()) {
      if (lookup.apply(matcher.group(1)) == null) {
        return true;
      }
    }
    return false;
  }

  /**
   * Replace each variable like '${NAME}' in the given text. The text is only scanned once; a
   * placeholder in an inserted value is not replaced.
   *
   * @param lookup returns the value of a variable, or {@code null} if it does not exist.
   * @param missingValue is called for a variable which does not exist. It returns the text to
   *                     insert, or throws an exception.
   */
  public static String insertVariables(
    String text,
    Function<String, String> lookup,
    Function<String, String> missingValue
  ) {
    return replace(VARIABLE.matcher(text), lookup, missingValue);
  }

  /**
   * Return the value of the system environment variable with the given name, or the project info
   * if no environment variable exists. Return {@code null} if neither exists.
   */
  @Nullable
  public static String lookup(String name) {
    String value = System.getenv(name);
    if (value == null) {
      return PROJECT_INFO.get(name);
    }
    return value;
  }

  private static String replace(
    Matcher matcher,
    Function<String, String> lookup,
    Function<String, String> missingValue
  ) {
    var buf = new StringBuilder();
    while (matcher.find()) {
      String name = matcher.group(1);
      String value = lookup.apply(name);
      if (value == null) {
        value = missingValue.apply(name);
      }
      matcher.appendReplacement(buf, Matcher.quoteReplacement(value));
    }
    matcher.appendTail(buf);
    return buf.toString();
  }
}
