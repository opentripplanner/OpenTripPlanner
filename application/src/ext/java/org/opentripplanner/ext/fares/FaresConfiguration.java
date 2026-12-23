package org.opentripplanner.ext.fares;

import static org.opentripplanner.ext.fares.service.gtfs.v1.custom.HighestFareInFreeTransferWindowFareServiceFactory.DEFAULT_FREE_TRANSFER_WINDOW;
import static org.opentripplanner.standalone.config.framework.json.OtpVersion.V2_0;

import java.util.Locale;
import org.opentripplanner.ext.fares.FaresConfig.FareServiceType;
import org.opentripplanner.ext.fares.service.NoopFareServiceFactory;
import org.opentripplanner.ext.fares.service.gtfs.v1.GtfsFareServiceFactory;
import org.opentripplanner.ext.fares.service.gtfs.v1.custom.AtlantaFareServiceFactory;
import org.opentripplanner.ext.fares.service.gtfs.v1.custom.CombineInterlinedLegsFactory;
import org.opentripplanner.ext.fares.service.gtfs.v1.custom.CombinedInterlinedLegsFareService.CombinationMode;
import org.opentripplanner.ext.fares.service.gtfs.v1.custom.HSLFareServiceFactory;
import org.opentripplanner.ext.fares.service.gtfs.v1.custom.HighestFareInFreeTransferWindowFareServiceFactory;
import org.opentripplanner.ext.fares.service.gtfs.v1.custom.OrcaFareFactory;
import org.opentripplanner.ext.fares.service.gtfs.v2.custom.OregonHopFareFactory;
import org.opentripplanner.framework.application.OtpAppException;
import org.opentripplanner.routing.fares.FareServiceFactory;
import org.opentripplanner.standalone.config.framework.json.EnumMapper;
import org.opentripplanner.standalone.config.framework.json.NodeAdapter;

/** Reads fare options and creates the selected calculator factory. */
public final class FaresConfiguration {

  private FaresConfiguration() {}

  /** Read the short string form or the object form of the fare configuration. */
  public static FaresConfig fromConfig(NodeAdapter root, String parameterName) {
    var fareParameter = root.of(parameterName).summary("Fare configuration.").since(V2_0);
    if (root.isString(parameterName)) {
      var type = fareParameter.asCustomStringType(FareServiceType.OFF, "off", value ->
        parseType(value, parameterName)
      );
      return new FaresConfig(type, DEFAULT_FREE_TRANSFER_WINDOW, false, CombinationMode.ALWAYS);
    }

    var fares = fareParameter.asObject();
    var type = fares
      .of("type")
      .since(V2_0)
      .summary("Fare calculator for this graph.")
      .asCustomStringType(FareServiceType.OFF, "off", value ->
        fares.isNull("type") ? FareServiceType.OFF : parseType(value, parameterName + ".type")
      );

    var window = DEFAULT_FREE_TRANSFER_WINDOW;
    var analyzeInterlined = false;
    var mode = CombinationMode.ALWAYS;
    switch (type) {
      case HIGHEST_FARE_IN_FREE_TRANSFER_WINDOW -> {
        window = fares
          .of("freeTransferWindow")
          .since(V2_0)
          .summary("Time after boarding the first leg during which transfers may be free.")
          .asDuration(window);
        analyzeInterlined = fares
          .of("analyzeInterlinedTransfers")
          .since(V2_0)
          .summary("Treat stay-seated transfers as transfers for fare calculation.")
          .asBoolean(analyzeInterlined);
      }
      case COMBINE_INTERLINED_LEGS -> mode = fares
        .of("mode")
        .since(V2_0)
        .summary("When to combine stay-seated legs for fare calculation.")
        .asEnum(mode);
      default -> {
      }
    }
    return new FaresConfig(type, window, analyzeInterlined, mode);
  }

  /** Create the factory for the parsed fare calculator. */
  public static FareServiceFactory createFactory(FaresConfig config) {
    return switch (config.type()) {
      case OFF -> new NoopFareServiceFactory();
      case GTFS -> new GtfsFareServiceFactory();
      case HIGHEST_FARE_IN_FREE_TRANSFER_WINDOW -> new HighestFareInFreeTransferWindowFareServiceFactory(
        config.freeTransferWindow(),
        config.analyzeInterlinedTransfers()
      );
      case HSL -> new HSLFareServiceFactory();
      case ATLANTA -> new AtlantaFareServiceFactory();
      case ORCA -> new OrcaFareFactory();
      case HOP -> new OregonHopFareFactory();
      case COMBINE_INTERLINED_LEGS -> new CombineInterlinedLegsFactory(config.combinationMode());
    };
  }

  private static FareServiceType parseType(String name, String path) {
    if ("highestFareInFreeTransferWindow".equals(name)) {
      return FareServiceType.HIGHEST_FARE_IN_FREE_TRANSFER_WINDOW;
    }
    return EnumMapper.mapToEnum(name.toUpperCase(Locale.ROOT), FareServiceType.class).orElseThrow(
      () ->
        new OtpAppException(
          "Unknown fare type at '%s'. See the fare configuration reference for permitted types.".formatted(
            path
          )
        )
    );
  }
}
