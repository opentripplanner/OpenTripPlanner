package org.opentripplanner.standalone.config.framework.project;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.opentripplanner.standalone.config.framework.project.EnvironmentVariableReplacer.insertEnvironmentDirectives;
import static org.opentripplanner.standalone.config.framework.project.EnvironmentVariableReplacer.lookup;

import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.opentripplanner.framework.application.OtpAppException;
import org.opentripplanner.model.projectinfo.MavenProjectVersion;
import org.opentripplanner.model.projectinfo.OtpProjectInfo;
import org.opentripplanner.model.projectinfo.VersionControlInfo;
import org.opentripplanner.standalone.config.framework.file.ConfigFileLoader;

public class EnvironmentVariableReplacerTest {

  private String envName = "<not set>";
  private String envValue = "<not set>";

  /**
   * To test the system environment variable substitution we must have a name/value pair that exist
   * in the system environment variables. So to prepare for the test, we look up a random
   * environment variable and use it later to construct the test samples, and the expected results.
   * <p>
   * We search for a environment variable name containing only alphanumeric characters and a
   * value with less than 30 characters. We do this to make it easier for humans to see what is
   * going on, if a test fails. This constraint is just to make the text involved more readable.
   */
  @BeforeEach
  public void setup() {
    Map.Entry<String, String> envVar = System.getenv()
      .entrySet()
      .stream()
      .filter(e -> e.getKey().matches("\\w+") && e.getValue().length() < 30)
      .findFirst()
      .orElse(null);

    if (envVar == null) {
      throw new IllegalStateException("No environment variables for testing found.");
    }
    envName = envVar.getKey();
    envValue = envVar.getValue();
  }

  /**
   * Test replacing environment directives in a text. The {@link EnvironmentVariableReplacer} should
   * replace directives like '${env:ENV_NAME}' with the value of the system environment variable.
   */
  @Test
  public void insertEnvironmentDirectivesTest() {
    // Given: a text and a expected result
    String text = "Env.var: ${env:" + envName + "}, project branch: ${env:git.branch}.";
    String expectedResult =
      "Env.var: " +
      envValue +
      ", project branch: " +
      OtpProjectInfo.projectInfo().versionControl.branch +
      ".";

    // When:
    String result = insertEnvironmentDirectives(text, "test");

    // Then:
    assertEquals(expectedResult, result);
  }

  @Test
  public void verifyThatAEnvVariableMayExistMoreThanOnce() {
    // Given: a text and a expected result
    String text = "Env. var1: ${env:" + envName + "} and var2: ${env:" + envName + "}.";
    String expectedResult = "Env. var1: " + envValue + " and var2: " + envValue + ".";

    // When:
    String result = insertEnvironmentDirectives(text, "test");

    // Then:
    assertEquals(expectedResult, result);
  }

  @Test
  public void verifyProjectInfo() {
    // Given
    OtpProjectInfo p = OtpProjectInfo.projectInfo();
    MavenProjectVersion version = p.version;
    VersionControlInfo verControl = p.versionControl;

    // Expect
    assertEquals(p.version.version, insertEnvironmentDirectives("${env:maven.version}", "test"));
    assertEquals(
      p.version.unqualifiedVersion(),
      insertEnvironmentDirectives("${env:maven.version.short}", "test")
    );
    assertEquals(
      Integer.toString(version.major),
      insertEnvironmentDirectives("${env:maven.version.major}", "test")
    );
    assertEquals(
      Integer.toString(version.minor),
      insertEnvironmentDirectives("${env:maven.version.minor}", "test")
    );
    assertEquals(
      Integer.toString(version.patch),
      insertEnvironmentDirectives("${env:maven.version.patch}", "test")
    );
    assertEquals(
      version.qualifier,
      insertEnvironmentDirectives("${env:maven.version.qualifier}", "test")
    );
    assertEquals(verControl.branch, insertEnvironmentDirectives("${env:git.branch}", "test"));
    assertEquals(verControl.commit, insertEnvironmentDirectives("${env:git.commit}", "test"));
    assertEquals(
      verControl.commitTime,
      insertEnvironmentDirectives("${env:git.commit.timestamp}", "test")
    );
  }

  /**
   * Test replacing environment variable fails for unknown environment variable.
   */
  @Test
  public void testMissingEnvironmentVariable() {
    assertThrows(OtpAppException.class, () ->
      ConfigFileLoader.nodeFromString(
        "None existing env.var: '${env:none_existing_env_variable}'.",
        "test"
      )
    );
  }

  @Test
  void environmentDirectivesDoNotReplaceVariables() {
    assertEquals("${maven.version}", insertEnvironmentDirectives("${maven.version}", "test"));
  }

  @Test
  void containsVariable() {
    assertTrue(EnvironmentVariableReplacer.containsVariable("a ${b.c_D} e"));
    assertFalse(EnvironmentVariableReplacer.containsVariable("a ${env:b} e"));
    assertFalse(EnvironmentVariableReplacer.containsVariable("a $b {c}"));
  }

  @Test
  void insertVariables() {
    var vars = Map.of("a", "A", "b", "${a}");
    assertEquals(
      "A-${a}-<c>",
      EnvironmentVariableReplacer.insertVariables("${a}-${b}-${c}", vars::get, n -> "<" + n + ">")
    );
  }

  @Test
  void insertVariablesWithSpecialCharactersInValue() {
    var vars = Map.of("a", "$1\\x");
    assertEquals(
      "[$1\\x]",
      EnvironmentVariableReplacer.insertVariables("[${a}]", vars::get, n -> {
        throw new IllegalStateException(n);
      })
    );
  }

  @Test
  void lookupEnvironmentAndProjectInfo() {
    assertEquals(OtpProjectInfo.projectInfo().version.version, lookup("maven.version"));
    assertNull(lookup("none_existing_env_variable"));
  }
}
