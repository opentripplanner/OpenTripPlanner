package org.opentripplanner.ext.configreport;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.opentripplanner.standalone.config.BuildConfig;
import org.opentripplanner.standalone.config.OtpConfigLoader;
import org.opentripplanner.standalone.config.framework.json.JsonSupport;
import org.opentripplanner.standalone.config.framework.json.NodeAdapter;
import org.opentripplanner.standalone.config.framework.json.NodeInfo;

class ConfigReportServiceTest {

  /**
   * Parameters with a name like these probably hold a secret, and must be marked sensitive.
   * <p>
   * If this test fails for a new parameter, add {@code .sensitive()} to the parameter. If the
   * parameter is not a secret, add it to {@link #NOT_SECRET}.
   */
  private static final Pattern SECRET_LIKE_NAME = Pattern.compile(
    "(?i).*(passw|^host$|cloudServiceHost|fullyQualifiedNamespace|secret|token|credential|api-?key|access-?key|private|connection(string|url)|authorization|client-?id|servicebus|headers|^user$).*"
  );

  private static final List<String> NOT_SECRET = List.of(
    "credentialFile",
    "tracingHeaderTags",
    "httpRequestHeader",
    "httpResponseHeader",
    "clientHeader"
  );

  @Test
  void secretsAreMasked() {
    var loader = OtpConfigLoader.fromString(
      """
      {
        updaters: [
          {
            type: "real-time-alerts",
            feedId: "f",
            url: "https://user:pw@example.com/alerts?apikey=KEY",
            headers: { Authorization: "Bearer TOKEN" }
          },
          {
            type: "siri-azure-et-updater",
            topic: "t",
            feedId: "f",
            "servicebus-url": "Endpoint=sb://x/;SharedAccessKey=KEY"
          },
          { type: "stop-time-updater", feedId: "f", url: "https://example.com", unknownSecret: "SECRET" }
        ]
      }
      """
    );
    var router = loader.loadRouterConfig();
    var service = new ConfigReportService(loader.loadOtpConfig(), BuildConfig.DEFAULT, router);
    var text = service.routerConfig().toString();

    for (var secret : List.of("example.com", "user", "pw", "KEY", "TOKEN", "SECRET")) {
      assertFalse(text.contains(secret), secret + " leaked in: " + text);
    }
    assertFalse(text.contains("example.com"), text);
    assertTrue(text.contains("real-time-alerts"), text);
  }

  @Test
  void parametersWithSecretLikeNamesAreSensitive() {
    var router = OtpConfigLoader.fromString(
      withoutEnvVars("standalone/config/router-config.json")
    ).loadRouterConfig();
    var build = OtpConfigLoader.fromString(
      withoutEnvVars("standalone/config/build-config.json")
    ).loadBuildConfig();

    var violations = new ArrayList<String>();
    collectViolations(router.asNodeAdapter(), violations);
    collectViolations(build.asNodeAdapter(), violations);
    assertEquals(List.of(), violations);
  }

  private static String withoutEnvVars(String resource) {
    return JsonSupport.jsonNodeFromResource(resource).toString().replaceAll("\\$\\{[^}]+}", "x");
  }

  private static void collectViolations(NodeAdapter node, List<String> violations) {
    for (NodeInfo info : node.parametersSorted()) {
      if (
        !info.skipChild() &&
        SECRET_LIKE_NAME.matcher(info.name()).matches() &&
        !info.sensitive() &&
        !NOT_SECRET.contains(info.name())
      ) {
        violations.add(node.fullPath(info.name()));
      }
    }
    for (var name : node.listChildrenByName()) {
      collectViolations(node.child(name), violations);
    }
  }
}
