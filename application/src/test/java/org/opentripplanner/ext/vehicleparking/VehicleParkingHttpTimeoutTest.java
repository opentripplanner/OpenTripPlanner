package org.opentripplanner.ext.vehicleparking;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.opentripplanner.standalone.config.framework.json.JsonSupport.newNodeAdapterForTest;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.opentripplanner.ext.vehicleparking.bikeep.BikeepUpdater;
import org.opentripplanner.ext.vehicleparking.bikeep.BikeepUpdaterParameters;
import org.opentripplanner.ext.vehicleparking.bikely.BikelyUpdater;
import org.opentripplanner.ext.vehicleparking.bikely.BikelyUpdaterParameters;
import org.opentripplanner.framework.io.OtpHttpClientException;
import org.opentripplanner.service.vehicleparking.model.VehicleParking;
import org.opentripplanner.standalone.config.routerconfig.updaters.VehicleParkingUpdaterConfig;
import org.opentripplanner.test.support.ResourceLoader;
import org.opentripplanner.updater.spi.DataSource;
import org.opentripplanner.updater.spi.GenericJsonDataSource;
import org.slf4j.LoggerFactory;

class VehicleParkingHttpTimeoutTest {

  private static final Duration SHORT_TIMEOUT = Duration.ofMillis(750);
  private static final Duration LONG_TIMEOUT = Duration.ofSeconds(5);
  private static final Duration RESPONSE_DELAY = Duration.ofSeconds(2);

  private final AtomicBoolean slowResponse = new AtomicBoolean(true);

  private HttpServer server;

  private final AtomicBoolean slowBody = new AtomicBoolean(false);

  @BeforeEach
  void setUp() throws IOException {
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);

    registerEndpoint("/bikeep", ResourceLoader.of(BikeepUpdater.class).fileToString("bikeep.json"));

    registerEndpoint("/bikely", ResourceLoader.of(BikelyUpdater.class).fileToString("bikely.json"));

    server.start();
  }

  @AfterEach
  void tearDown() {
    if (server != null) {
      server.stop(0);
    }
  }

  @ParameterizedTest
  @ValueSource(strings = { "bikeep", "bikely" })
  void updateSucceedsWithLongTimeout(String sourceType) {
    var updater = createUpdater(sourceType, LONG_TIMEOUT);

    assertTrue(updater.update());

    int expectedSize = sourceType.equals("bikeep") ? 9 : 2;

    assertEquals(expectedSize, updater.getUpdates().size());
  }

  @ParameterizedTest
  @ValueSource(strings = { "bikeep", "bikely" })
  void timeoutPreservesPreviousUpdates(String sourceType) {
    slowResponse.set(false);

    var updater = createUpdater(sourceType, SHORT_TIMEOUT);

    assertTrue(updater.update());

    var previousUpdates = updater.getUpdates();

    int expectedSize = sourceType.equals("bikeep") ? 9 : 2;

    assertEquals(expectedSize, previousUpdates.size());

    slowResponse.set(true);

    if (sourceType.equals("bikeep")) {
      assertFalse(updater.update());
    } else {
      assertThrows(OtpHttpClientException.class, updater::update);
    }

    assertEquals(previousUpdates, updater.getUpdates());
  }

  @ParameterizedTest
  @ValueSource(strings = { "bikeep", "bikely" })
  void bodyTimeoutPreservesPreviousUpdates(String sourceType) {
    slowResponse.set(false);

    var updater = createUpdater(sourceType, SHORT_TIMEOUT);

    assertTrue(updater.update());

    var previousUpdates = updater.getUpdates();

    assertFalse(previousUpdates.isEmpty());

    var logger = (Logger) LoggerFactory.getLogger(
      sourceType.equals("bikeep") ? GenericJsonDataSource.class : BikelyUpdater.class
    );

    var appender = new ListAppender<ILoggingEvent>();
    appender.start();
    logger.addAppender(appender);

    try {
      slowBody.set(true);

      if (sourceType.equals("bikeep")) {
        assertFalse(updater.update());
      } else {
        assertThrows(OtpHttpClientException.class, updater::update);
      }

      assertEquals(previousUpdates, updater.getUpdates());

      assertTrue(
        appender.list
          .stream()
          .anyMatch(
            event ->
              event.getLevel() == Level.WARN &&
              event.getFormattedMessage().startsWith("HTTP request timed out") &&
              event.getFormattedMessage().contains("request timeout: " + SHORT_TIMEOUT)
          ),
        "Expected a timeout warning while reading the response body"
      );
    } finally {
      logger.detachAppender(appender);
      appender.stop();
    }
  }

  private void registerEndpoint(String path, String response) {
    byte[] body = response.getBytes(StandardCharsets.UTF_8);

    server.createContext(path, exchange -> {
      try {
        exchange.getRequestBody().readAllBytes();

        if (slowResponse.get()) {
          Thread.sleep(RESPONSE_DELAY);
        }

        exchange.getResponseHeaders().set("Content-Type", "application/json");

        exchange.sendResponseHeaders(200, body.length);

        if (slowBody.get()) {
          exchange.getResponseBody().write(body, 0, 1);
          exchange.getResponseBody().flush();

          Thread.sleep(RESPONSE_DELAY);

          exchange.getResponseBody().write(body, 1, body.length - 1);
        } else {
          exchange.getResponseBody().write(body);
        }
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
      } finally {
        exchange.close();
      }
    });
  }

  private DataSource<VehicleParking> createUpdater(String sourceType, Duration timeout) {
    var parameters = VehicleParkingUpdaterConfig.create(
      "ref",
      newNodeAdapterForTest(
        """
        {
          "sourceType": "%s",
          "feedId": "%s",
          "url": "http://127.0.0.1:%d/%s",
          "timeout": "%s"
        }
        """.formatted(sourceType, sourceType, server.getAddress().getPort(), sourceType, timeout)
      )
    );

    return switch (parameters) {
      case BikeepUpdaterParameters p -> new BikeepUpdater(p);
      case BikelyUpdaterParameters p -> new BikelyUpdater(p);
      default -> throw new IllegalArgumentException("Unsupported source type: " + sourceType);
    };
  }
}
