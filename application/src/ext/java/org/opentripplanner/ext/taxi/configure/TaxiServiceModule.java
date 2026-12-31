package org.opentripplanner.ext.taxi.configure;

import dagger.Module;
import dagger.Provides;
import jakarta.inject.Singleton;
import org.jspecify.annotations.Nullable;
import org.opentripplanner.ext.dataoverlay.configuration.DataOverlayParameterBindings;
import org.opentripplanner.ext.taxi.TaxiRepository;
import org.opentripplanner.ext.taxi.TaxiService;
import org.opentripplanner.ext.taxi.internal.DefaultTaxiService;
import org.opentripplanner.framework.application.OTPFeature;
import org.opentripplanner.street.api.search.DirectStreetSearch;
import org.opentripplanner.street.graph.Graph;
import org.opentripplanner.street.service.streetdetails.StreetDetailsService;

@Module
public class TaxiServiceModule {

  @Provides
  @Nullable
  @Singleton
  public TaxiService provideTaxiService(
    @Nullable TaxiRepository taxiRepository,
    Graph graph,
    DirectStreetSearch directStreetSearch,
    StreetDetailsService streetDetailsService,
    @Nullable DataOverlayParameterBindings dataOverlayParameterBindings
  ) {
    if (OTPFeature.TaxiRouting.isOff() || taxiRepository == null) {
      return null;
    }
    return new DefaultTaxiService(
      taxiRepository.getRoutes(),
      graph,
      directStreetSearch,
      streetDetailsService,
      dataOverlayParameterBindings
    );
  }
}
