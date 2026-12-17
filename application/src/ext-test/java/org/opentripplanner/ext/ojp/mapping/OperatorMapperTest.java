package org.opentripplanner.ext.ojp.mapping;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.opentripplanner.core.model.id.FeedScopedIdForTestFactory.id;

import org.junit.jupiter.api.Test;
import org.opentripplanner.api.model.transit.DefaultFeedIdMapper;
import org.opentripplanner.transit.model.organization.Operator;

class OperatorMapperTest {

  private static final OperatorMapper MAPPER = new OperatorMapper(new DefaultFeedIdMapper());

  @Test
  void map() {
    var op = Operator.of(id("op1")).withName("Bus Company").build();

    var mapped = MAPPER.map(op);

    assertEquals("F:op1", mapped.getOperatorRef().getValue());
    assertEquals("Bus Company", mapped.getOperatorName().getFirst().getValue());
  }
}
