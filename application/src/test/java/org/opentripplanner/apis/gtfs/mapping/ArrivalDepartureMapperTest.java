package org.opentripplanner.apis.gtfs.mapping;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.opentripplanner.apis.gtfs.generated.GraphQLTypes.GraphQLArrivalDeparture;
import org.opentripplanner.transit.service.ArrivalDeparture;

class ArrivalDepartureMapperTest {

  @Test
  void mapAllValues() {
    assertEquals(
      ArrivalDeparture.ARRIVALS,
      ArrivalDepartureMapper.map(GraphQLArrivalDeparture.ARRIVALS)
    );
    assertEquals(
      ArrivalDeparture.DEPARTURES,
      ArrivalDepartureMapper.map(GraphQLArrivalDeparture.DEPARTURES)
    );
    assertEquals(ArrivalDeparture.BOTH, ArrivalDepartureMapper.map(GraphQLArrivalDeparture.EITHER));
  }

  @Test
  void nullDefaultsToBoth() {
    assertEquals(ArrivalDeparture.BOTH, ArrivalDepartureMapper.map(null));
  }
}
