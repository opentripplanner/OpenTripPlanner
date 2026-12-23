package org.opentripplanner.netex.mapping;

import org.entur.netex2.model.CarPoolingService;
import org.jspecify.annotations.Nullable;
import org.opentripplanner.core.model.i18n.NonLocalizedString;
import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.graph_builder.issue.api.DataImportIssueStore;
import org.opentripplanner.netex.mapping.support.FeedScopedIdFactory;
import org.opentripplanner.transit.model.basic.TransitMode;
import org.opentripplanner.transit.model.framework.EntityById;
import org.opentripplanner.transit.model.network.Route;
import org.opentripplanner.transit.model.organization.Agency;
import org.opentripplanner.transit.model.organization.Operator;

/**
 * Maps a NeTEx CarPoolingService to a Route with the mode carpool. The service takes the role of a
 * Line, which car pooling does not have.
 */
class CarPoolingServiceMapper {

  private final DataImportIssueStore issueStore;
  private final FeedScopedIdFactory idFactory;
  private final EntityById<Agency> agenciesById;
  private final EntityById<Operator> operatorsById;
  private final AuthorityToAgencyMapper authorityMapper;
  private final String timeZone;

  CarPoolingServiceMapper(
    DataImportIssueStore issueStore,
    FeedScopedIdFactory idFactory,
    EntityById<Agency> agenciesById,
    EntityById<Operator> operatorsById,
    String timeZone
  ) {
    this.issueStore = issueStore;
    this.idFactory = idFactory;
    this.agenciesById = agenciesById;
    this.operatorsById = operatorsById;
    this.authorityMapper = new AuthorityToAgencyMapper(idFactory, timeZone);
    this.timeZone = timeZone;
  }

  Route mapRoute(CarPoolingService service) {
    FeedScopedId organisationId = organisationId(service);
    Operator operator = organisationId == null ? null : operatorsById.get(organisationId);
    Agency agency = findOrCreateAgency(service, organisationId, operator);
    String name = MultilingualStringMapper.nullableValueOf(service.getName());

    return Route.of(idFactory.createId(service.getId()))
      .withAgency(agency)
      .withOperator(operator)
      .withLongName(new NonLocalizedString(name == null ? agency.getName() : name))
      .withMode(TransitMode.CARPOOL)
      .build();
  }

  @Nullable
  private FeedScopedId organisationId(CarPoolingService service) {
    var organisationRef = service.getOrganisationRef();
    return organisationRef == null ? null : idFactory.createId(organisationRef.getValue().getRef());
  }

  /** A route must have an agency, so an agency is made from the operator of a service. */
  private Agency findOrCreateAgency(
    CarPoolingService service,
    @Nullable FeedScopedId organisationId,
    @Nullable Operator operator
  ) {
    Agency agency = organisationId == null ? null : agenciesById.get(organisationId);
    if (agency == null && operator != null) {
      agency = Agency.of(operator.getId())
        .withName(operator.getName())
        .withUrl(operator.getUrl())
        .withPhone(operator.getPhone())
        .withTimezone(timeZone)
        .build();
      agenciesById.add(agency);
    }
    return agency != null ? agency : createOrGetDummyAgency(service);
  }

  private Agency createOrGetDummyAgency(CarPoolingService service) {
    issueStore.add(
      "CarPoolingServiceWithoutAuthorityOrOperator",
      "No authority or operator found for %s",
      service.getId()
    );
    Agency agency = agenciesById.get(idFactory.createId(authorityMapper.dummyAgencyId()));
    if (agency == null) {
      agency = authorityMapper.createDummyAgency();
      agenciesById.add(agency);
    }
    return agency;
  }
}
