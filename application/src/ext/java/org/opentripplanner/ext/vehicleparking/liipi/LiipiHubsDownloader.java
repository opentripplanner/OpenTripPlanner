package org.opentripplanner.ext.vehicleparking.liipi;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.util.HashMap;
import java.util.Map;
import java.util.Scanner;
import java.util.function.Function;
import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.framework.io.HttpHeaders;
import org.opentripplanner.framework.io.OtpHttpClient;
import org.opentripplanner.framework.io.OtpHttpClientException;
import org.opentripplanner.framework.io.OtpHttpClientFactory;
import org.opentripplanner.service.vehicleparking.model.VehicleParkingGroup;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

public class LiipiHubsDownloader {

  private static final Logger LOG = LoggerFactory.getLogger(LiipiHubsDownloader.class);
  private static final ObjectMapper MAPPER = new JsonMapper();

  private final String jsonParsePath;
  private final Function<JsonNode, Map<FeedScopedId, VehicleParkingGroup>> hubsParser;
  private final String url;
  private final OtpHttpClient otpHttpClient;

  public LiipiHubsDownloader(
    String url,
    String jsonParsePath,
    Function<JsonNode, Map<FeedScopedId, VehicleParkingGroup>> hubsParser,
    OtpHttpClientFactory otpHttpClientFactory
  ) {
    this.url = url;
    this.jsonParsePath = jsonParsePath;
    this.hubsParser = hubsParser;
    otpHttpClient = otpHttpClientFactory.create(LOG);
  }

  public Map<FeedScopedId, VehicleParkingGroup> downloadHubs() {
    if (url == null) {
      LOG.warn("Cannot download updates, because url is null!");
      return null;
    }
    try {
      return otpHttpClient.getAndMap(URI.create(url), HttpHeaders.empty(), response -> {
        try {
          return parseJSON(response.body());
        } catch (IllegalArgumentException e) {
          LOG.warn("Error parsing hubs from {}", url, e);
        } catch (JacksonException e) {
          LOG.warn("Error parsing hubs from {} (bad JSON of some sort)", url, e);
        } catch (IOException e) {
          if (OtpHttpClientException.isTimeout(e)) {
            throw e;
          }

          LOG.warn("Error reading hubs from {}", url, e);
        }
        return null;
      });
    } catch (OtpHttpClientException e) {
      LOG.warn("Failed to get data from url {}", url);
      return null;
    }
  }

  private static String convertStreamToString(InputStream is) throws IOException {
    try (Scanner scanner = new Scanner(is).useDelimiter("\\A")) {
      String content = scanner.hasNext() ? scanner.next() : "";

      if (scanner.ioException() != null) {
        throw scanner.ioException();
      }

      return content;
    }
  }

  private Map<FeedScopedId, VehicleParkingGroup> parseJSON(InputStream dataStream)
    throws IllegalArgumentException, IOException {
    Map<FeedScopedId, VehicleParkingGroup> out = new HashMap<>();

    String hubsString = convertStreamToString(dataStream);

    JsonNode rootNode = MAPPER.readTree(hubsString);

    if (!jsonParsePath.isEmpty()) {
      String delimiter = "/";
      String[] parseElement = jsonParsePath.split(delimiter);
      for (String s : parseElement) {
        rootNode = rootNode.path(s);
      }

      if (rootNode.isMissingNode()) {
        throw new IllegalArgumentException("Could not find jSON elements " + jsonParsePath);
      }
    }

    for (JsonNode node : rootNode) {
      if (node == null) {
        continue;
      }
      Map<FeedScopedId, VehicleParkingGroup> parsedElement = hubsParser.apply(node);
      if (parsedElement != null) {
        out.putAll(parsedElement);
      }
    }
    return out;
  }
}
