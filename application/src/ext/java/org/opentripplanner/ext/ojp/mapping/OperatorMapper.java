package org.opentripplanner.ext.ojp.mapping;

import org.opentripplanner.api.model.transit.FeedScopedIdMapper;
import org.opentripplanner.ojp.schema.siri.AffectedOperatorStructure;
import org.opentripplanner.ojp.schema.siri.OperatorRefStructure;
import org.opentripplanner.transit.model.organization.Operator;

class OperatorMapper {

  private final FeedScopedIdMapper idMapper;

  OperatorMapper(FeedScopedIdMapper idMapper) {
    this.idMapper = idMapper;
  }

  AffectedOperatorStructure map(Operator op) {
    return new AffectedOperatorStructure()
      .withOperatorName(TextMapper.naturalLanguage(op.getName()))
      .withOperatorRef(new OperatorRefStructure().withValue(idMapper.mapToApi(op.getId())));
  }
}
