package org.opentripplanner.ext.ojp.mapping;

import org.opentripplanner.api.model.transit.FeedScopedIdMapper;
import org.opentripplanner.ojp.schema.siri.AffectedOperatorStructure;
import org.opentripplanner.transit.model.organization.Operator;

class OperatorMapper {

  private final FeedScopedIdMapper idMapper;

  OperatorMapper(FeedScopedIdMapper idMapper) {
    this.idMapper = idMapper;
  }

  AffectedOperatorStructure map(Operator op) {
    new AffectedOperatorStructure()
      .withOperatorName(TextMapper.internationalText(op.getName()))
      .withOperatorRef(idMapper.mapToApi(op.getId()));
  }
}
