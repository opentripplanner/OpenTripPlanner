package org.opentripplanner.standalone.config.framework.json;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.opentripplanner.standalone.config.framework.json.JsonSupport.newNodeAdapterForTest;

import java.util.List;
import org.junit.jupiter.api.Test;

class NodeAdapterMaskingTest {

  private static final String MASK = "***";

  @Test
  void sensitiveParametersAreMasked() {
    var a = newNodeAdapterForTest("{ user: 'u', password: 'p', headers: { a: 'b' } }");
    a.of("user").since(OtpVersion.V2_0).summary("S").asString();
    a.of("password").since(OtpVersion.V2_0).sensitive().summary("S").asString();
    a.of("headers").since(OtpVersion.V2_0).sensitive().summary("S").asStringMap();

    assertEquals(
      "{\"user\":\"u\",\"password\":\"***\",\"headers\":\"***\"}",
      a.toMaskedJson(MASK).toString()
    );
  }

  @Test
  void unknownParametersAreMasked() {
    var a = newNodeAdapterForTest("{ known: 1, unknown: 'secret', nested: { x: 'secret' } }");
    a.of("known").since(OtpVersion.V2_0).summary("S").asInt();
    var nested = a.of("nested").since(OtpVersion.V2_0).summary("S").asObject();

    assertEquals(
      "{\"known\":1,\"unknown\":\"***\",\"nested\":{\"x\":\"***\"}}",
      a.toMaskedJson(MASK).toString()
    );
    assertEquals("***", nested.toMaskedJson(MASK).get("x").asString());
  }

  @Test
  void nestedObjectsAndArraysOfObjectsAreMaskedRecursively() {
    var a = newNodeAdapterForTest(
      "{ list: [ { url: 'a', key: 'k' }, { url: 'b', key: 'l' } ], tags: ['x', 'y'] }"
    );
    a.of("list")
      .since(OtpVersion.V2_0)
      .summary("S")
      .asObjects(c -> {
        c.of("url").since(OtpVersion.V2_0).summary("S").asString();
        c.of("key").since(OtpVersion.V2_0).sensitive().summary("S").asString();
        return null;
      });
    a.of("tags").since(OtpVersion.V2_0).summary("S").asStringList(List.of());

    assertEquals(
      "{\"list\":[{\"url\":\"a\",\"key\":\"***\"},{\"url\":\"b\",\"key\":\"***\"}],\"tags\":[\"x\",\"y\"]}",
      a.toMaskedJson(MASK).toString()
    );
  }

  @Test
  void rawNodesAreMasked() {
    var a = newNodeAdapterForTest("{ raw: { x: 'secret' } }");
    a.of("raw").since(OtpVersion.V2_0).summary("S").asObject().rawNode();

    assertEquals("{\"raw\":\"***\"}", a.toMaskedJson(MASK).toString());
  }
}
