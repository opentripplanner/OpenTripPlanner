package org.opentripplanner.updater.elevator.siri;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.opentripplanner.service.elevatorstatus.model.ElevatorStatus;
import uk.org.siri.siri21.AccessFacilityEnumeration;
import uk.org.siri.siri21.AllFacilitiesFeatureStructure;
import uk.org.siri.siri21.FacilityConditionStructure;
import uk.org.siri.siri21.Siri;

/**
 * Maps the facility conditions of a SIRI-FM delivery to the status of the elevators.
 * <p>
 * The {@code FacilityRef} is the elevator id, see {@code ElevatorHopEdge#id()}. A condition whose
 * facility features are given, and do not include a lift, is not an elevator and is skipped. The
 * {@code FacilityStatus} is mapped like this:
 * <ul>
 *   <li>{@code available} and {@code added}: in service</li>
 *   <li>{@code notAvailable} and {@code removed}: out of service</li>
 *   <li>{@code unknown}, {@code partiallyAvailable} and a missing status: see
 *   {@link UnknownElevatorStatus}</li>
 * </ul>
 * A delivery that reports an error is not a snapshot of the elevators, and is not mapped: a
 * response without a {@code FacilityMonitoringDelivery}, or a service delivery or facility
 * monitoring delivery with an {@code ErrorCondition} or a {@code Status} of {@code false}.
 */
class SiriFmElevatorMapper {

  private final UnknownElevatorStatus unknownStatus;

  SiriFmElevatorMapper(UnknownElevatorStatus unknownStatus) {
    this.unknownStatus = unknownStatus;
  }

  /**
   * The status of the elevators in the delivery, empty if the delivery reports an error and is not
   * a snapshot of the elevators. With {@link UnknownElevatorStatus#KEEP_PREVIOUS}, an elevator
   * with an unknown status is left out, so it keeps the status it has.
   */
  Optional<List<ElevatorStatus>> map(Siri siri) {
    if (!isValidSnapshot(siri)) {
      return Optional.empty();
    }
    var result = new ArrayList<ElevatorStatus>();
    conditions(siri)
      .filter(SiriFmElevatorMapper::isElevator)
      .forEach(condition -> {
        var id = condition.getFacilityRef().getValue();
        inService(condition)
          .or(this::inServiceIfUnknown)
          .ifPresent(inService -> result.add(new ElevatorStatus(id, inService)));
      });
    return Optional.of(result);
  }

  private static boolean isValidSnapshot(Siri siri) {
    var serviceDelivery = siri.getServiceDelivery();
    if (
      serviceDelivery == null ||
      Boolean.FALSE.equals(serviceDelivery.isStatus()) ||
      serviceDelivery.getErrorCondition() != null
    ) {
      return false;
    }
    var deliveries = serviceDelivery.getFacilityMonitoringDeliveries();
    return (
      !deliveries.isEmpty() &&
      deliveries
        .stream()
        .allMatch(d -> !Boolean.FALSE.equals(d.isStatus()) && d.getErrorCondition() == null)
    );
  }

  /** Whether an elevator with an unknown status is in service, empty to keep its status. */
  private Optional<Boolean> inServiceIfUnknown() {
    return switch (unknownStatus) {
      case IN_SERVICE -> Optional.of(true);
      case OUT_OF_SERVICE -> Optional.of(false);
      case KEEP_PREVIOUS -> Optional.empty();
    };
  }

  private static Stream<FacilityConditionStructure> conditions(Siri siri) {
    return Stream.ofNullable(siri.getServiceDelivery())
      .flatMap(delivery -> delivery.getFacilityMonitoringDeliveries().stream())
      .flatMap(delivery -> delivery.getFacilityConditions().stream());
  }

  private static boolean isElevator(FacilityConditionStructure condition) {
    if (condition.getFacilityRef() == null || condition.getFacilityRef().getValue() == null) {
      return false;
    }
    var facility = condition.getFacility();
    if (
      facility == null ||
      facility.getFeatures() == null ||
      facility.getFeatures().getFeatures().isEmpty()
    ) {
      return true;
    }
    return facility
      .getFeatures()
      .getFeatures()
      .stream()
      .map(AllFacilitiesFeatureStructure::getAccessFacility)
      .anyMatch(AccessFacilityEnumeration.LIFT::equals);
  }

  /** Whether the elevator is in service, empty if the status is unknown. */
  private static Optional<Boolean> inService(FacilityConditionStructure condition) {
    var status =
      condition.getFacilityStatus() == null ? null : condition.getFacilityStatus().getStatus();
    if (status == null) {
      return Optional.empty();
    }
    return switch (status) {
      case AVAILABLE, ADDED -> Optional.of(true);
      case NOT_AVAILABLE, REMOVED -> Optional.of(false);
      case UNKNOWN, PARTIALLY_AVAILABLE -> Optional.empty();
    };
  }
}
