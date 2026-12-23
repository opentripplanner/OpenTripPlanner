package org.opentripplanner.transit.model;

import static org.opentripplanner.core.model.id.FeedScopedIdForTestFactory.id;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.concurrent.ExecutionException;
import org.opentripplanner.LocalTimeParser;
import org.opentripplanner.core.framework.transaction.configure.TransactionFactory;
import org.opentripplanner.core.model.deduplicator.DeduplicatorService;
import org.opentripplanner.core.model.id.FeedScopedIdForTestFactory;
import org.opentripplanner.core.model.transaction.RepositoryHandle;
import org.opentripplanner.core.model.transaction.RepositoryRegistry;
import org.opentripplanner.core.model.transaction.UpdateManager;
import org.opentripplanner.model.PickDrop;
import org.opentripplanner.routing.algorithm.raptoradapter.transit.RaptorTransitData;
import org.opentripplanner.routing.algorithm.raptoradapter.transit.mappers.RaptorTransitDataMapper;
import org.opentripplanner.routing.algorithm.raptoradapter.transit.request.DefaultTransitDataProviderFilterBuilder;
import org.opentripplanner.routing.algorithm.raptoradapter.transit.request.RaptorRoutingRequestTransitData;
import org.opentripplanner.routing.api.request.RouteRequest;
import org.opentripplanner.service.shape.ScheduledShapeData;
import org.opentripplanner.service.shape.ShapeRepository;
import org.opentripplanner.service.shape.ShapeRepositorySnapshot;
import org.opentripplanner.service.shape.ShapeService;
import org.opentripplanner.service.shape.internal.DefaultShapeRepository;
import org.opentripplanner.service.shape.internal.DefaultShapeService;
import org.opentripplanner.service.shape.internal.ShapeRepositoryLifecycle;
import org.opentripplanner.transit.model.network.StopPattern;
import org.opentripplanner.transit.model.network.TripPattern;
import org.opentripplanner.transit.model.network.grouppriority.TransitGroupPriorityService;
import org.opentripplanner.transit.model.site.StopLocation;
import org.opentripplanner.transit.model.timetable.RealTimeTripUpdate;
import org.opentripplanner.transit.repository.DefaultTimetableRepository;
import org.opentripplanner.transit.repository.ScheduledTimetableData;
import org.opentripplanner.transit.repository.TimetableRepository;
import org.opentripplanner.transit.repository.TimetableRepositoryLifecycle;
import org.opentripplanner.transit.repository.TimetableRepositorySnapshot;
import org.opentripplanner.transit.service.DefaultTransitService;
import org.opentripplanner.transit.service.TransitRepository;
import org.opentripplanner.transit.service.TransitService;
import org.opentripplanner.transit.transfer.regular.NoRegularTransfers;
import org.opentripplanner.updater.trip.TripUpdateApplier;
import org.opentripplanner.updater.trip.shape.RealTimeTripShapeFactory;
import org.opentripplanner.updater.trip.shape.RealTimeTripShapeWriter;
import org.opentripplanner.utils.time.ServiceDateUtils;

/**
 * A helper class for setting up and interacting with transit data for tests.
 * <p>
 * The builder is used to create a SiteRepository and a TransitRepository that can then be
 * queried by a TransitService.
 */
public final class TransitTestEnvironment {

  private final TransitRepository transitRepository;
  private final ScheduledTimetableData scheduledTimetableData;
  private final RepositoryRegistry repositoryRegistry;
  private final RepositoryHandle<TimetableRepositorySnapshot, TimetableRepository> timetableHandle;
  private final RepositoryHandle<ShapeRepositorySnapshot, ShapeRepository> shapeHandle;
  private final UpdateManager updateManager;
  private final LocalDate defaultServiceDate;

  public static TransitTestEnvironmentBuilder of() {
    return new TransitTestEnvironmentBuilder(ZoneId.of("Europe/Paris"), LocalDate.of(2024, 5, 7));
  }

  public static TransitTestEnvironmentBuilder of(LocalDate serviceDate) {
    return new TransitTestEnvironmentBuilder(ZoneId.of("Europe/Paris"), serviceDate);
  }

  public static TransitTestEnvironmentBuilder of(LocalDate serviceDate, ZoneId timeZone) {
    return new TransitTestEnvironmentBuilder(timeZone, serviceDate);
  }

  TransitTestEnvironment(
    TransitRepository transitRepository,
    ScheduledTimetableData scheduledTimetableData,
    ScheduledShapeData scheduledShapeData,
    LocalDate defaultServiceDate
  ) {
    this.transitRepository = transitRepository;
    this.scheduledTimetableData = scheduledTimetableData;
    this.defaultServiceDate = defaultServiceDate;

    this.transitRepository.index();
    var scheduledRaptorData = RaptorTransitDataMapper.map(
      new TestTransitTuningParameters(),
      transitRepository,
      scheduledTimetableData
    );
    this.transitRepository.initRaptorTransitData(scheduledRaptorData);

    this.repositoryRegistry = TransactionFactory.createRepositoryRegistry();
    var timetableSnapshot = new DefaultTimetableRepository(
      new RaptorTransitData(transitRepository.getRaptorTransitData()),
      scheduledTimetableData
    );
    this.timetableHandle = repositoryRegistry.registerRepositorySnapshot(
      timetableSnapshot,
      new TimetableRepositoryLifecycle(timetableSnapshot, false, () -> defaultServiceDate)
    );
    var shapeRepository = new DefaultShapeRepository(scheduledShapeData);
    this.shapeHandle = repositoryRegistry.registerRepository(
      shapeRepository,
      new ShapeRepositoryLifecycle(shapeRepository)
    );
    var threadFactory = Thread.ofPlatform().name("test-commit").factory();
    // Use atomic commits (commit immediately after each task) so test assertions see results right away
    this.updateManager = TransactionFactory.createUpdateManagerWithAtomicCommits(
      "test",
      repositoryRegistry,
      threadFactory
    );
  }

  /**
   * The default service date is the same as the date used by the builder when creating trips when
   * no explicit date is specified.
   */
  public LocalDate defaultServiceDate() {
    return defaultServiceDate;
  }

  /**
   * Get the timezone of the timetable repository
   */
  public ZoneId timeZone() {
    return transitRepository.getTimeZone();
  }

  /**
   * Returns a new fresh TransitService backed by the current snapshot.
   */
  public TransitService transitService() {
    return new DefaultTransitService(transitRepository, timetableSnapshot());
  }

  /**
   * Returns a new fresh ShapeService backed by the current shape snapshot.
   */
  public ShapeService shapeService() {
    return new DefaultShapeService(shapeHandle.repositorySnapshot(repositoryRegistry.scope()));
  }

  /**
   * Applies a real-time update through the transaction framework, committing it to the timetable
   * repository backing {@link #transitService()}, so that a subsequent call to that method returns
   * a snapshot reflecting the update. The method will wait for the update to be applied before
   * returning.
   * <p>
   * The update is applied by {@link TripUpdateApplier}, like the GTFS-RT and SIRI updaters do. It
   * therefore also reverts previous real-time changes and hides the trip in its scheduled pattern
   * if the update asks for it.
   */
  public void applyUpdate(RealTimeTripUpdate update) {
    try {
      var task = updateManager.submit(ctx -> {
        TimetableRepository repository = ctx.repository(timetableHandle);
        var shapeWriter = new RealTimeTripShapeWriter(
          () -> ctx.repository(shapeHandle),
          new RealTimeTripShapeFactory(DeduplicatorService.NOOP)
        );
        TripUpdateApplier.apply(repository, shapeWriter, update);
      });
      // Wait for task to commit - this allows us to proceed with the test
      task.get();
    } catch (InterruptedException | ExecutionException e) {
      throw new RuntimeException(e);
    }
  }

  /**
   * Applies a real-time update that makes the trip call at the given stops on the default service
   * date, instead of the stops of its schedule. The scheduled times are kept, so there must be as
   * many stops as in the schedule. The real-time pattern refers to the scheduled pattern as its
   * original, and can be fetched with {@link #tripData(String)} after the update. Like the GTFS-RT
   * and SIRI updaters do, the trip is marked as deleted in its scheduled pattern.
   */
  public void applyStopPatternUpdate(String tripId, StopLocation... stops) {
    var stopPattern = StopPattern.create(stops.length);
    for (int i = 0; i < stops.length; i++) {
      stopPattern.stops.with(i, stops[i]);
      stopPattern.pickups.with(i, PickDrop.SCHEDULED);
      stopPattern.dropoffs.with(i, PickDrop.SCHEDULED);
    }
    applyStopPatternUpdate(tripId, stopPattern.build());
  }

  /**
   * Applies a real-time update that makes the trip follow the given stop pattern on the default
   * service date, for example one with changed pick-up or drop-off types. Otherwise the same as
   * {@link #applyStopPatternUpdate(String, StopLocation...)}.
   */
  public void applyStopPatternUpdate(String tripId, StopPattern stopPattern) {
    var tripData = tripData(tripId);
    var scheduledPattern = tripData.scheduledTripPattern();
    var realTimePattern = TripPattern.of(id(tripId + "RealTimePattern"))
      .withRoute(scheduledPattern.getRoute())
      .withMode(scheduledPattern.getMode())
      .withStopPattern(stopPattern)
      .withRealTimeStopPatternModified()
      .withOriginalTripPattern(scheduledPattern)
      .build();
    var tripTimes = tripData.scheduledTripTimes().createRealTimeFromScheduledTimes().build();
    applyUpdate(
      RealTimeTripUpdate.of(realTimePattern, tripTimes, defaultServiceDate)
        .withRevertPreviousRealTimeUpdates(true)
        .withHideTripInScheduledPattern(scheduledPattern)
        .build()
    );
  }

  public String feedId() {
    return FeedScopedIdForTestFactory.FEED_ID;
  }

  public TransitRepository transitRepository() {
    return transitRepository;
  }

  public ScheduledTimetableData scheduledTimetableData() {
    return scheduledTimetableData;
  }

  /**
   * A new timetable repository (write buffer) with the environment's scheduled data and no
   * real-time updates. It is not registered with the environment and never committed.
   */
  public TimetableRepository newTimetableRepository() {
    return new DefaultTimetableRepository(
      new RaptorTransitData(transitRepository.getRaptorTransitData()),
      scheduledTimetableData
    );
  }

  public RepositoryHandle<TimetableRepositorySnapshot, TimetableRepository> timetableHandle() {
    return timetableHandle;
  }

  public RepositoryHandle<ShapeRepositorySnapshot, ShapeRepository> shapeHandle() {
    return shapeHandle;
  }

  public UpdateManager updateManager() {
    return updateManager;
  }

  public TimetableRepositorySnapshot timetableSnapshot() {
    return timetableHandle.repositorySnapshot(repositoryRegistry.scope());
  }

  /**
   * A parser for converting local times into absolute times on the default service date in the
   * TransitService timezone.
   */
  public LocalTimeParser localTimeParser() {
    return localTimeParser(defaultServiceDate);
  }

  public LocalTimeParser localTimeParser(LocalDate serviceDate) {
    return new LocalTimeParser(transitRepository.getTimeZone(), serviceDate);
  }

  /**
   * Get a data fetcher for the given trip id on the default service date
   */
  public TripOnDateDataFetcher tripData(String tripId) {
    return new TripOnDateDataFetcher(transitService(), id(tripId), defaultServiceDate);
  }

  /**
   * Get a data fetcher for the given trip id on the given service date
   */
  public TripOnDateDataFetcher tripData(String tripId, LocalDate serviceDate) {
    return new TripOnDateDataFetcher(transitService(), id(tripId), serviceDate);
  }

  /**
   * Returns a fetcher for the given service date. By default it also includes cancelled trips.
   */
  public RaptorTransitDataFetcher raptorData(LocalDate serviceDate) {
    return new RaptorTransitDataFetcher(transitService(), serviceDate);
  }

  /**
   * Returns a fetcher for the default service date. By default it also includes cancelled trips.
   */
  public RaptorTransitDataFetcher raptorData() {
    return raptorData(defaultServiceDate);
  }

  /**
   * Returns {@link RaptorRoutingRequestTransitData} for the given service date.
   */
  public RaptorRoutingRequestTransitData raptorRoutingRequestTransitData(LocalDate serviceDate) {
    var transitSearchTimeZero = ServiceDateUtils.asStartOfService(
      serviceDate,
      transitRepository.getTimeZone()
    );
    return new RaptorRoutingRequestTransitData(
      transitRepository.getRaptorTransitData(),
      NoRegularTransfers.service(),
      TransitGroupPriorityService.empty(),
      transitSearchTimeZero,
      0,
      0,
      new DefaultTransitDataProviderFilterBuilder().build(),
      RouteRequest.defaultValue()
    );
  }

  /**
   * Returns {@link RaptorRoutingRequestTransitData} for the default service date.
   */
  public RaptorRoutingRequestTransitData raptorRoutingRequestTransitData() {
    return raptorRoutingRequestTransitData(defaultServiceDate);
  }
}
