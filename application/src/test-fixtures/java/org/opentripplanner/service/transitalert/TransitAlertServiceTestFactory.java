package org.opentripplanner.service.transitalert;

import java.util.Collection;
import java.util.List;
import java.util.stream.Collectors;
import org.opentripplanner.routing.alertpatch.TransitAlert;
import org.opentripplanner.service.transitalert.internal.DefaultTransitAlertRepository;
import org.opentripplanner.service.transitalert.internal.DefaultTransitAlertService;

/**
 * Creates read-only {@link TransitAlertService}s for tests, without going through the
 * transaction framework.
 */
public final class TransitAlertServiceTestFactory {

  private TransitAlertServiceTestFactory() {}

  /** A service without any alerts. */
  public static TransitAlertService empty() {
    return of(List.of());
  }

  /** A service containing the given alerts, grouped into feeds by the feed id of the alert id. */
  public static TransitAlertService of(Collection<TransitAlert> alerts) {
    var repository = new DefaultTransitAlertRepository();
    alerts
      .stream()
      .collect(Collectors.groupingBy(alert -> alert.getId().getFeedId()))
      .forEach(repository::replaceAlerts);
    return new DefaultTransitAlertService(repository.freeze());
  }
}
