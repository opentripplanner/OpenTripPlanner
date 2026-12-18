package org.opentripplanner.netex.mapping;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Locale;
import org.entur.netex2.model.AlternativeName;
import org.entur.netex2.model.AlternativeNames_RelStructure;
import org.entur.netex2.model.MultilingualString;
import org.entur.netex2.model.NameTypeEnumeration;
import org.entur.netex2.model.StopPlace;
import org.junit.jupiter.api.Test;
import org.opentripplanner.core.model.i18n.NonLocalizedString;
import org.opentripplanner.core.model.i18n.TranslatedString;

class SiteNameMapperTest {

  @Test
  void mapReturnsEmptyWhenNameIsMissing() {
    var stopPlace = new StopPlace();
    assertThat(SiteNameMapper.map(stopPlace)).isEmpty();
  }

  @Test
  void mapReturnsNonLocalizedStringForPlainName() {
    var stopPlace = new StopPlace().withName(multilingualString("Oslo S"));

    var name = SiteNameMapper.map(stopPlace);

    assertTrue(name.isPresent());
    assertThat(name.get()).isInstanceOf(NonLocalizedString.class);
    assertThat(name.get().toString()).isEqualTo("Oslo S");
  }

  @Test
  void mapReturnsTranslatedStringForAlternativeTranslations() {
    var stopPlace = new StopPlace()
      .withName(multilingualString("Oslo S"))
      .withAlternativeNames(
        new AlternativeNames_RelStructure().withAlternativeName(
          translation("no", multilingualString("Oslo Sentralstasjon")),
          translation("en", multilingualString("Oslo Central Station"))
        )
      );

    var name = SiteNameMapper.map(stopPlace);

    assertTrue(name.isPresent());
    assertThat(name.get()).isInstanceOf(TranslatedString.class);
    assertThat(name.get().toString()).isEqualTo("Oslo S");
    assertThat(name.get().toString(Locale.forLanguageTag("no"))).isEqualTo("Oslo Sentralstasjon");
    assertThat(name.get().toString(Locale.forLanguageTag("en"))).isEqualTo("Oslo Central Station");
  }

  @Test
  void mapFallsBackToNameLangWhenTranslationHasNoLang() {
    var stopPlace = new StopPlace()
      .withName(multilingualString("Oslo S"))
      .withAlternativeNames(
        new AlternativeNames_RelStructure().withAlternativeName(
          new AlternativeName()
            .withNameType(NameTypeEnumeration.TRANSLATION)
            .withName(multilingualString("Oslo Sentralstasjon").withLang("no"))
        )
      );

    var name = SiteNameMapper.map(stopPlace);

    assertTrue(name.isPresent());
    assertThat(name.get().toString(Locale.forLanguageTag("no"))).isEqualTo("Oslo Sentralstasjon");
  }

  @Test
  void mapIgnoresAlternativeNamesThatAreNotTranslations() {
    var stopPlace = new StopPlace()
      .withName(multilingualString("Oslo S"))
      .withAlternativeNames(
        new AlternativeNames_RelStructure().withAlternativeName(
          new AlternativeName()
            .withNameType(NameTypeEnumeration.ALIAS)
            .withLang("en")
            .withName(multilingualString("Central Station"))
        )
      );

    var name = SiteNameMapper.map(stopPlace);

    // With no TRANSLATION entries the single default value deduplicates to a NonLocalizedString
    assertTrue(name.isPresent());
    assertThat(name.get()).isInstanceOf(NonLocalizedString.class);
    assertThat(name.get().toString()).isEqualTo("Oslo S");
  }

  private static MultilingualString multilingualString(String value) {
    return new MultilingualString().withContent(value);
  }

  private static AlternativeName translation(String lang, MultilingualString name) {
    return new AlternativeName()
      .withNameType(NameTypeEnumeration.TRANSLATION)
      .withLang(lang)
      .withName(name);
  }
}
