package org.opentripplanner.netex.mapping;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.opentripplanner.netex.NetexTestDataSupport.createQuay;

import java.util.List;
import java.util.Locale;
import org.entur.netex2.model.AlternativeName;
import org.entur.netex2.model.AlternativeNames_RelStructure;
import org.entur.netex2.model.MultilingualString;
import org.entur.netex2.model.NameTypeEnumeration;
import org.entur.netex2.model.Quay;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.opentripplanner.core.model.accessibility.Accessibility;
import org.opentripplanner.core.model.i18n.NonLocalizedString;
import org.opentripplanner.core.model.i18n.TranslatedString;
import org.opentripplanner.graph_builder.issue.api.DataImportIssueStore;
import org.opentripplanner.netex.mapping.support.FeedScopedIdFactory;
import org.opentripplanner.netex.mapping.support.NetexMainAndSubMode;
import org.opentripplanner.transit.model.basic.TransitMode;
import org.opentripplanner.transit.model.site.RegularStop;
import org.opentripplanner.transit.model.site.Station;
import org.opentripplanner.transit.service.SiteRepository;

class QuayMapperTest {

  private static final String PARENT_STATION_NAME = "Parent Station";

  private final FeedScopedIdFactory idFactory = new FeedScopedIdFactory("FEED_ID");

  private QuayMapper quayMapper;
  private Station parentStation;

  @BeforeEach
  void setUp() {
    quayMapper = new QuayMapper(idFactory, DataImportIssueStore.NOOP, SiteRepository.of());
    parentStation = Station.of(idFactory.createId("FEED_ID:StopPlace:1"))
      .withName(new NonLocalizedString(PARENT_STATION_NAME))
      .withCoordinate(59.909584, 10.755165)
      .build();
  }

  @Test
  void quayWithOwnNameUsesQuayName() {
    Quay quay = createQuay("FEED_ID:Quay:1", "Quay 1", "1", 59.909323, 10.756205, "a");

    RegularStop stop = map(quay);

    assertEquals("Quay 1", stop.getName().toString());
  }

  @Test
  void quayWithoutNameFallsBackToParentStationName() {
    Quay quay = createQuay("FEED_ID:Quay:1", "Quay 1", "1", 59.909323, 10.756205, "a");
    quay.withName(null);

    RegularStop stop = map(quay);

    assertEquals(PARENT_STATION_NAME, stop.getName().toString());
  }

  @Test
  void quayWithTranslationsUsesTranslatedName() {
    Quay quay = createQuay("FEED_ID:Quay:1", "Quay 1", "1", 59.909323, 10.756205, "a");
    quay.withAlternativeNames(
      new AlternativeNames_RelStructure().withAlternativeName(
        new AlternativeName()
          .withNameType(NameTypeEnumeration.TRANSLATION)
          .withLang("no")
          .withName(new MultilingualString().withContent("Perrong 1"))
      )
    );

    RegularStop stop = map(quay);

    assertThat(stop.getName()).isInstanceOf(TranslatedString.class);
    assertEquals("Quay 1", stop.getName().toString());
    assertEquals("Perrong 1", stop.getName().toString(Locale.forLanguageTag("no")));
  }

  private RegularStop map(Quay quay) {
    return quayMapper.mapQuayToStop(
      quay,
      parentStation,
      List.of(),
      new NetexMainAndSubMode(TransitMode.BUS),
      Accessibility.NO_INFORMATION
    );
  }
}
