package org.opentripplanner.standalone.config.framework.json;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.opentripplanner.standalone.config.framework.json.JsonSupport.jsonNodeForTest;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.opentripplanner.framework.application.OtpAppException;

class ConfigVariableResolverTest {

  private static final Map<String, String> VALUES = Map.of(
    "HOST",
    "example.com",
    "PORT",
    "8080",
    "ON",
    "true",
    "TOKEN",
    "secret",
    "TIMEOUT",
    "3s",
    "MODE",
    "B"
  );

  private static final ConfigVariableResolver VARIABLES = ConfigVariableResolver.of(VALUES::get);

  enum AB {
    A,
    B,
  }

  @Test
  void resolveString() {
    var subject = adapter("{ url : 'https://${HOST}:${PORT}/path', plain : 'no-${variables' }");
    assertEquals("https://example.com:8080/path", subject.of("url").asString());
    assertEquals("no-${variables", subject.of("plain").asString());
  }

  @Test
  void resolveTypedValues() {
    var subject = adapter(
      "{ port : '${PORT}', on : '${ON}', timeout : '${TIMEOUT}', mode : '${MODE}' }"
    );
    assertEquals(8080, subject.of("port").asInt());
    assertTrue(subject.of("on").asBoolean());
    assertEquals(Duration.ofSeconds(3), subject.of("timeout").asDuration());
    assertEquals(AB.B, subject.of("mode").asEnum(AB.A));
  }

  @Test
  void resolveArrayAndMapElements() {
    var subject = adapter(
      "{ hosts : ['${HOST}', 'b'], headers : { Authorization : 'Bearer ${TOKEN}' } }"
    );
    assertEquals(List.of("example.com", "b"), subject.of("hosts").asStringList(List.of()));
    assertEquals(Map.of("Authorization", "Bearer secret"), subject.of("headers").asStringMap());
  }

  @Test
  void resolveNestedObject() {
    var subject = adapter("{ a : { b : { host : '${HOST}' } } }");
    var b = subject.of("a").asObject().of("b").asObject();
    assertEquals("example.com", b.of("host").asString());
  }

  @Test
  void resolveAsText() {
    var subject = adapter("{ a : '${HOST}' }");
    assertEquals("example.com", subject.of("a").asObject().asText());
  }

  /** The tree keeps the placeholder, so it is serialized with the graph. */
  @Test
  void theTreeIsNotChanged() {
    var subject = adapter("{ a : '${TOKEN}' }");
    subject.of("a").asString();
    assertEquals("{\"a\":\"${TOKEN}\"}", subject.toJson());
  }

  @Test
  void missingVariableFails() {
    var subject = adapter("{ a : { b : 'x-${MISSING}' } }");
    var a = subject.of("a").asObject();
    var ex = assertThrows(OtpAppException.class, () -> a.of("b").asString());
    assertTrue(ex.getMessage().contains("'MISSING'"), ex.getMessage());
    assertTrue(ex.getMessage().contains("a.b"), ex.getMessage());
  }

  @Test
  void missingVariableIsKept() {
    var subject = new NodeAdapter(
      jsonNodeForTest("{ a : 'x-${NONE_EXISTING_ENV_VARIABLE}' }"),
      "Test",
      ConfigVariableResolver.KEEP_MISSING
    );
    assertEquals("x-${NONE_EXISTING_ENV_VARIABLE}", subject.of("a").asString());
  }

  /**
   * A config loaded from the graph keeps a missing variable. An optional parameter which is not a
   * string cannot hold the placeholder, so the default value is used.
   */
  @Test
  void missingVariableInOptionalTypedParameterGivesDefault() {
    var subject = new NodeAdapter(
      jsonNodeForTest(
        "{ i : '${NONE_EXISTING_ENV_VARIABLE}', d : 'PT${NONE_EXISTING_ENV_VARIABLE}' }"
      ),
      "Test",
      ConfigVariableResolver.KEEP_MISSING
    );
    assertEquals(7, subject.of("i").asInt(7));
    assertEquals(Duration.ofMinutes(3), subject.of("d").asDuration(Duration.ofMinutes(3)));
  }

  @Test
  void missingVariableInRequiredTypedParameterFails() {
    var subject = new NodeAdapter(
      jsonNodeForTest("{ i : '${NONE_EXISTING_ENV_VARIABLE}' }"),
      "Test",
      ConfigVariableResolver.KEEP_MISSING
    );
    assertThrows(OtpAppException.class, () -> subject.of("i").asInt());
  }

  /** A wrong value is still an error, also when the variables are kept. */
  @Test
  void wrongTypeFailsWhenTheVariableExists() {
    var subject = new NodeAdapter(
      jsonNodeForTest("{ i : 'x-${maven.version}' }"),
      "Test",
      ConfigVariableResolver.KEEP_MISSING
    );
    assertThrows(OtpAppException.class, () -> subject.of("i").asInt(7));
  }

  /** The error message has the value before the variables are resolved, not the secret. */
  @Test
  void wrongTypeDoesNotReportTheValue() {
    var subject = adapter("{ a : '${TOKEN}' }");
    var ex = assertThrows(OtpAppException.class, () -> subject.of("a").asInt());
    assertTrue(ex.getMessage().contains("${TOKEN}"), ex.getMessage());
    assertFalse(ex.getMessage().contains("secret"), ex.getMessage());
  }

  private static NodeAdapter adapter(String json) {
    return new NodeAdapter(jsonNodeForTest(json), "Test", VARIABLES);
  }
}
