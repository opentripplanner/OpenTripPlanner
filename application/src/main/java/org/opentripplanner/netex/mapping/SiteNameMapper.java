package org.opentripplanner.netex.mapping;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.entur.netex2.model.NameTypeEnumeration;
import org.entur.netex2.model.SiteElement_VersionStructure;
import org.opentripplanner.core.model.i18n.I18NString;
import org.opentripplanner.core.model.i18n.NonLocalizedString;
import org.opentripplanner.core.model.i18n.TranslatedString;

public class SiteNameMapper {

  static Optional<I18NString> map(SiteElement_VersionStructure stopPlace) {
    final Optional<I18NString> name;
    if (stopPlace.getName() == null) {
      name = Optional.empty();
    } else if (stopPlace.getAlternativeNames() != null) {
      Map<String, String> translations = new HashMap<>();
      translations.put(null, MultilingualStringMapper.getStringValue(stopPlace.getName()));
      for (var translation : stopPlace.getAlternativeNames().getAlternativeName()) {
        if (translation.getNameType() == NameTypeEnumeration.TRANSLATION) {
          String lang =
            translation.getLang() != null ? translation.getLang() : translation.getName().getLang();
          translations.put(lang, MultilingualStringMapper.getStringValue(translation.getName()));
        }
      }

      name = Optional.of(TranslatedString.getDeduplicatedI18NString(translations, false));
    } else {
      name = Optional.of(
        new NonLocalizedString(MultilingualStringMapper.getStringValue(stopPlace.getName()))
      );
    }
    return name;
  }
}
