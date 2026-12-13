package org.opentripplanner.framework.io;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

class OtpHttpClientTimeoutTest {

  private static final Duration SHORT_TIMEOUT = Duration.ofMillis(100);
  private static final Duration LONG_TIMEOUT = Duration.ofSeconds(5);

  private final Logger log = (Logger) LoggerFactory.getLogger(OtpHttpClientTimeoutTest.class);

  private final ListAppender<ILoggingEvent> logAppender = new ListAppender<>();

  private HttpServer server;
  private URI endpoint;

  @BeforeEach
  void setUp() throws IOException {
    logAppender.start();
    log.addAppender(logAppender);

    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);

    server.createContext("/slow", exchange -> {
      try {
        Thread.sleep(1000);

        byte[] body = "OK".getBytes(StandardCharsets.UTF_8);

        exchange.sendResponseHeaders(200, body.length);
        exchange.getResponseBody().write(body);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
      } finally {
        exchange.close();
      }
    });

    server.start();

    endpoint = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/slow");
  }

  @AfterEach
  void tearDown() {
    log.detachAppender(logAppender);
    logAppender.stop();

    if (server != null) {
      server.stop(0);
    }
  }

  @Test
  void requestFailsWithShortTimeout() {
    try (var factory = new OtpHttpClientFactory(SHORT_TIMEOUT)) {
      var client = factory.create(log);

      assertThrows(OtpHttpClientException.class, () ->
        client.getAndMap(endpoint, HttpHeaders.empty(), response -> response.body().readAllBytes())
      );

      assertTimeoutLogged(SHORT_TIMEOUT, SHORT_TIMEOUT);
    }
  }

  @Test
  void requestSucceedsWithLongTimeout() {
    try (var factory = new OtpHttpClientFactory(LONG_TIMEOUT)) {
      var client = factory.create(log);

      var result = client.getAndMap(endpoint, HttpHeaders.empty(), response ->
        new String(response.body().readAllBytes(), StandardCharsets.UTF_8)
      );

      assertEquals("OK", result);

      assertTrue(
        logAppender.list
          .stream()
          .noneMatch(event -> event.getFormattedMessage().startsWith("HTTP request timed out"))
      );
    }
  }

  @Test
  void requestTimeoutOverridesClientTimeout() {
    try (var factory = new OtpHttpClientFactory(LONG_TIMEOUT)) {
      var client = factory.create(log);

      var uri = URI.create(endpoint + "?token=secret");

      assertThrows(OtpHttpClientException.class, () ->
        client.getAndMap(uri, SHORT_TIMEOUT, HttpHeaders.empty(), response ->
          response.body().readAllBytes()
        )
      );

      assertTimeoutLogged(SHORT_TIMEOUT, LONG_TIMEOUT);

      assertTrue(
        logAppender.list
          .stream()
          .noneMatch(event -> event.getFormattedMessage().contains("token=secret"))
      );
    }
  }

  private void assertTimeoutLogged(Duration requestTimeout, Duration clientTimeout) {
    String expected =
      "HTTP request timed out for %s (request timeout: %s, client timeout: %s)".formatted(
        endpoint,
        requestTimeout,
        clientTimeout
      );

    assertTrue(
      logAppender.list
        .stream()
        .anyMatch(
          event -> event.getLevel() == Level.WARN && event.getFormattedMessage().equals(expected)
        ),
      "Expected timeout warning: " + expected
    );
  }
}
