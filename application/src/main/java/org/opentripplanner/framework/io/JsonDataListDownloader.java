package org.opentripplanner.framework.io;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Scanner;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

public class JsonDataListDownloader<T> {

  private static final Logger LOG = LoggerFactory.getLogger(JsonDataListDownloader.class);
  private final String jsonParsePath;
  private final HttpHeaders headers;
  private final Function<JsonNode, T> elementParser;
  private final String url;
  private final OtpHttpClient otpHttpClient;

  public JsonDataListDownloader(
    String url,
    String jsonParsePath,
    Function<JsonNode, T> elementParser,
    HttpHeaders headers
  ) {
    this(url, jsonParsePath, elementParser, headers, new OtpHttpClientFactory().create(LOG));
  }

  public JsonDataListDownloader(
    String url,
    String jsonParsePath,
    Function<JsonNode, T> elementParser,
    HttpHeaders headers,
    OtpHttpClient OtpHttpClient
  ) {
    this.url = Objects.requireNonNull(url);
    this.jsonParsePath = Objects.requireNonNull(jsonParsePath);
    this.headers = Objects.requireNonNull(headers);
    this.elementParser = Objects.requireNonNull(elementParser);
    this.otpHttpClient = Objects.requireNonNull(OtpHttpClient);
  }

  public List<T> download() {
    if (url == null) {
      LOG.warn("Cannot download updates, because url is null!");
      return null;
    }
    try {
      return otpHttpClient.getAndMap(URI.create(url), headers, response -> {
        try {
          return parseJSON(response.body());
        } catch (IllegalArgumentException e) {
          LOG.warn("Error parsing feed from {}", url, e);
        } catch (JacksonException e) {
          LOG.warn("Error parsing feed from {} (bad JSON of some sort)", url, e);
        } catch (IOException e) {
          if (OtpHttpClientException.isTimeout(e)) {
            throw e;
          }

          LOG.warn("Error reading feed from {}", url, e);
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

  private List<T> parseJSON(InputStream dataStream) throws IllegalArgumentException, IOException {
    ArrayList<T> out = new ArrayList<>();

    String rentalString = convertStreamToString(dataStream);

    ObjectMapper mapper = new JsonMapper();
    JsonNode rootNode = mapper.readTree(rentalString);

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
      try {
        T parsedElement = elementParser.apply(node);
        if (parsedElement != null) {
          out.add(parsedElement);
        }
      } catch (Exception e) {
        LOG.error("Could not process element in JSON list downloaded from {}", url, e);
      }
    }
    return out;
  }
}
