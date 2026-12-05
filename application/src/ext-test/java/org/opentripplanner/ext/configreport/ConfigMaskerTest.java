package org.opentripplanner.ext.configreport;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;

class ConfigMaskerTest {

  private final ConfigMasker subject = new ConfigMasker();

  @ParameterizedTest
  @ValueSource(
    strings = {
      "https://example.com/feed.pb",
      "https://user:pw@example.com/a?key=abc#f",
      "mqtt://broker:1883",
      "gs://my_bucket/file.zip",
      "file:/data/osm.pbf",
      "https://example.com/a b?key=secret",
    }
  )
  void urlsAreMaskedEntirely(String url) {
    assertEquals(
      "********",
      subject.mask(JsonMapper.builder().build().valueToTree(url)).asString()
    );
  }

  @ParameterizedTest
  @ValueSource(strings = { "not-a-url", "Europe/Oslo", "F:1234", "relative/path.zip", "" })
  void otherTextIsKept(String text) {
    assertEquals(text, subject.mask(JsonMapper.builder().build().valueToTree(text)).asString());
  }

  @Test
  void urlsAreMaskedAtAnyLevel() {
    var json = JsonMapper.builder()
      .build()
      .readTree("{\"a\":{\"b\":[{\"url\":\"https://x.com/y\",\"ok\":\"v\",\"n\":1}]}}");
    assertEquals(
      "{\"a\":{\"b\":[{\"url\":\"********\",\"ok\":\"v\",\"n\":1}]}}",
      subject.mask(json).toString()
    );
  }
}
