package org.opentripplanner.apis.transmodel.model.scalars;

import static org.junit.jupiter.api.Assertions.assertEquals;

import graphql.schema.Coercing;
import java.time.LocalTime;
import org.junit.jupiter.api.Test;

class LocalTimeScalarFactoryTest {

  private final Coercing<?, ?> subject =
    LocalTimeScalarFactory.createLocalTimeScalar().getCoercing();

  @Test
  void serialize() {
    assertEquals("18:47:29", subject.serialize(LocalTime.of(18, 47, 29, 932_000_000)));
  }

  @Test
  void parse() {
    assertEquals(LocalTime.of(18, 47, 29), subject.parseValue("18:47:29"));
  }
}
