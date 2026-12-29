package org.opentripplanner.raptor.data.transfers.regular.streetadapter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;
import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.core.model.id.FeedScopedIdForTestFactory;
import org.opentripplanner.raptor.spi.RaptorConstants;
import org.opentripplanner.street.geometry.GeometryUtils;
import org.opentripplanner.street.geometry.WgsCoordinate;
import org.opentripplanner.transfer.streetadapter.RaptorStopIndexAdaptor;
import org.opentripplanner.transit.service.SiteRepository;

class RaptorStopIndexAdaptorTest {

  private static final WgsCoordinate COORDINATE = new WgsCoordinate(60.0, 11.0);
  private static final FeedScopedId STOP_ID = FeedScopedIdForTestFactory.id("STOP");
  private static final FeedScopedId AREA_STOP_ID = FeedScopedIdForTestFactory.id("AREA");

  private final SiteRepository siteRepository;
  private final int stopIndex;
  private final int areaStopIndex;
  private final RaptorStopIndexAdaptor subject;

  RaptorStopIndexAdaptorTest() {
    var builder = SiteRepository.of();
    var stop = builder.regularStop(STOP_ID).withCoordinate(COORDINATE).build();
    var areaStop = builder
      .areaStop(AREA_STOP_ID)
      .withGeometry(GeometryUtils.getGeometryFactory().createPoint(COORDINATE.asJtsCoordinate()))
      .build();
    siteRepository = builder.withRegularStop(stop).withAreaStop(areaStop).build();
    stopIndex = stop.getIndex();
    areaStopIndex = areaStop.getIndex();
    subject = new RaptorStopIndexAdaptor(siteRepository);
  }

  @Test
  void sizeIsTheSizeOfTheSharedIndexSpace() {
    assertEquals(siteRepository.stopIndexSize(), subject.size());
  }

  @Test
  void mapsRegularStopBetweenIdAndIndex() {
    assertEquals(stopIndex, subject.toStopIndex(STOP_ID));
    assertEquals(STOP_ID, subject.toStopId(stopIndex));
  }

  @Test
  void unknownIdIsNotFound() {
    assertEquals(
      RaptorConstants.NOT_FOUND,
      subject.toStopIndex(FeedScopedIdForTestFactory.id("UNKNOWN"))
    );
  }

  @Test
  void flexStopsAreNotInTheIndex() {
    assertEquals(RaptorConstants.NOT_FOUND, subject.toStopIndex(AREA_STOP_ID));
    assertNull(subject.toStopId(areaStopIndex));
  }

  @Test
  void indexOutOfRangeHasNoId() {
    assertNull(subject.toStopId(-1));
    assertNull(subject.toStopId(subject.size()));
  }
}
