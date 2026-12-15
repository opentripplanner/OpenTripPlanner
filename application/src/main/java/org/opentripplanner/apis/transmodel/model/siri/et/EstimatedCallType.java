package org.opentripplanner.apis.transmodel.model.siri.et;

import static org.opentripplanner.model.PickDrop.COORDINATE_WITH_DRIVER;

import graphql.Scalars;
import graphql.schema.DataFetchingEnvironment;
import graphql.schema.GraphQLFieldDefinition;
import graphql.schema.GraphQLList;
import graphql.schema.GraphQLNonNull;
import graphql.schema.GraphQLObjectType;
import graphql.schema.GraphQLOutputType;
import graphql.schema.GraphQLScalarType;
import graphql.schema.GraphQLTypeReference;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import java.util.function.ToIntFunction;
import org.jspecify.annotations.Nullable;
import org.opentripplanner.apis.transmodel.mapping.OccupancyStatusMapper;
import org.opentripplanner.apis.transmodel.mapping.RealtimeStateMapper;
import org.opentripplanner.apis.transmodel.model.EnumTypes;
import org.opentripplanner.apis.transmodel.model.TransmodelRealTimeState;
import org.opentripplanner.apis.transmodel.model.framework.TransmodelDirectives;
import org.opentripplanner.apis.transmodel.model.framework.TransmodelScalars;
import org.opentripplanner.apis.transmodel.model.timetable.EmpiricalDelayType;
import org.opentripplanner.apis.transmodel.model.timetable.TransmodelRealTimeTripStateModel;
import org.opentripplanner.apis.transmodel.support.GqlUtil;
import org.opentripplanner.core.model.id.FeedScopedId;
import org.opentripplanner.core.model.time.TimePeriod;
import org.opentripplanner.routing.alertpatch.StopCondition;
import org.opentripplanner.routing.alertpatch.TransitAlert;
import org.opentripplanner.routing.services.TransitAlertService;
import org.opentripplanner.transit.model.site.StopLocation;
import org.opentripplanner.transit.model.timetable.Trip;
import org.opentripplanner.transit.model.timetable.TripIdAndServiceDate;
import org.opentripplanner.transit.model.timetable.TripTimeOnDate;

public class EstimatedCallType {

  private static final String NAME = "EstimatedCall";
  public static final GraphQLTypeReference REF = new GraphQLTypeReference(NAME);

  public static GraphQLObjectType create(
    GraphQLOutputType bookingArrangementType,
    GraphQLOutputType noticeType,
    GraphQLOutputType quayType,
    GraphQLOutputType destinationDisplayType,
    GraphQLOutputType ptSituationElementType,
    GraphQLOutputType serviceJourneyType,
    GraphQLOutputType sjEstimatedCallType,
    GraphQLOutputType datedServiceJourneyType,
    GraphQLOutputType empiricalDelayType,
    GraphQLOutputType replacedByType,
    GraphQLScalarType dateTimeScalar,
    GraphQLOutputType realTimeJourneyStateType
  ) {
    return (
      GraphQLObjectType.newObject()
        .name("EstimatedCall")
        .description(
          "List of calls on quays as part of vehicle journeys. Updated with real time information where available"
        )
        .field(
          GraphQLFieldDefinition.newFieldDefinition()
            .name("quay")
            .type(new GraphQLNonNull(quayType))
            .dataFetcher(env -> ((TripTimeOnDate) env.getSource()).getStop())
            .build()
        )
        .field(
          GraphQLFieldDefinition.newFieldDefinition()
            .name("scheduledQuay")
            .description(
              "The scheduled quay for this call. Equal to 'quay' unless the quay has been changed by a real time update"
            )
            .type(new GraphQLNonNull(quayType))
            .dataFetcher(env -> {
              TripTimeOnDate tripTimeOnDate = env.getSource();
              return tripTimeOnDate.getScheduledStop(
                GqlUtil.getTransitService(env).findPattern(tripTimeOnDate.getTrip())
              );
            })
            .build()
        )
        .field(
          GraphQLFieldDefinition.newFieldDefinition()
            .name("aimedArrivalTime")
            .description("Scheduled time of arrival at quay. Not affected by read time updated")
            .type(new GraphQLNonNull(dateTimeScalar))
            .dataFetcher(env -> calcTime(env, TripTimeOnDate::getScheduledArrival))
            .build()
        )
        .field(
          GraphQLFieldDefinition.newFieldDefinition()
            .name("expectedArrivalTime")
            .type(new GraphQLNonNull(dateTimeScalar))
            .description(
              "Expected time of arrival at quay. Updated with real time information if available."
            )
            .dataFetcher(env -> calcTime(env, TripTimeOnDate::getRealtimeArrival))
            .build()
        )
        .field(
          GraphQLFieldDefinition.newFieldDefinition()
            .name("actualArrivalTime")
            .type(dateTimeScalar)
            .description(
              "Actual time of arrival at quay. Updated from real time information if available."
            )
            .dataFetcher(env -> calcTimeOptional(env, TripTimeOnDate::getActualArrival))
            .build()
        )
        .field(
          GraphQLFieldDefinition.newFieldDefinition()
            .name("aimedDepartureTime")
            .description("Scheduled time of departure from quay. Not affected by read time updated")
            .type(new GraphQLNonNull(dateTimeScalar))
            .dataFetcher(env -> calcTime(env, TripTimeOnDate::getScheduledDeparture))
            .build()
        )
        .field(
          GraphQLFieldDefinition.newFieldDefinition()
            .name("expectedDepartureTime")
            .type(new GraphQLNonNull(dateTimeScalar))
            .description(
              "Expected time of departure from quay. Updated with real time information if available."
            )
            .dataFetcher(env -> calcTime(env, TripTimeOnDate::getRealtimeDeparture))
            .build()
        )
        .field(
          GraphQLFieldDefinition.newFieldDefinition()
            .name("actualDepartureTime")
            .type(dateTimeScalar)
            .description(
              "Actual time of departure from quay. Updated with real time information if available."
            )
            .dataFetcher(env -> calcTimeOptional(env, TripTimeOnDate::getActualDeparture))
            .build()
        )
        .field(
          GraphQLFieldDefinition.newFieldDefinition()
            .name("empiricalDelay")
            .type(empiricalDelayType)
            .description(
              "The typical delay for this trip on this day for this stop based on historical data."
            )
            .dataFetcher(EmpiricalDelayType::dataFetcherForTripTimeOnDate)
            .build()
        )
        .field(
          GraphQLFieldDefinition.newFieldDefinition()
            .name("timingPoint")
            .type(new GraphQLNonNull(Scalars.GraphQLBoolean))
            .description(
              "Whether this is a timing point or not. Boarding and alighting is not allowed at timing points."
            )
            .dataFetcher(env -> ((TripTimeOnDate) env.getSource()).isTimepoint())
            .build()
        )
        .field(
          GraphQLFieldDefinition.newFieldDefinition()
            .name("realtime")
            .type(new GraphQLNonNull(Scalars.GraphQLBoolean))
            .description("Whether this call has been updated with real time information.")
            .dataFetcher(env -> ((TripTimeOnDate) env.getSource()).isRealtime())
            .build()
        )
        .field(
          GraphQLFieldDefinition.newFieldDefinition()
            .name("realTimeJourneyState")
            .description("The real-time state of the dated service journey this call belongs to.")
            .type(new GraphQLNonNull(realTimeJourneyStateType))
            .dataFetcher(env -> {
              var realtimeState = ((TripTimeOnDate) env.getSource()).realtimeTripState();

              if (realtimeState.deleted()) {
                throw new RuntimeException(
                  "Trip has been deleted. this should not be exposed to the API and is probably a bug"
                );
              }
              return TransmodelRealTimeTripStateModel.of(realtimeState);
            })
        )
        .field(
          GraphQLFieldDefinition.newFieldDefinition()
            .name("predictionInaccurate")
            .type(new GraphQLNonNull(Scalars.GraphQLBoolean))
            .description("Whether the updated estimates are expected to be inaccurate.")
            .dataFetcher(env -> ((TripTimeOnDate) env.getSource()).isPredictionInaccurate())
            .build()
        )
        .field(
          GraphQLFieldDefinition.newFieldDefinition()
            .name("realtimeState")
            .type(new GraphQLNonNull(EnumTypes.REALTIME_STATE))
            .deprecate(
              "Use realTimeJourneyState for the journey's real-time state, or the individual boolean fields (cancellation, predictionInaccurate, extraCall) for the quay's state."
            )
            .dataFetcher(EstimatedCallType::getRealtimeStateOnStop)
            .build()
        )
        .field(
          GraphQLFieldDefinition.newFieldDefinition()
            .name("occupancyStatus")
            .type(new GraphQLNonNull(EnumTypes.OCCUPANCY_STATUS))
            .dataFetcher(env ->
              OccupancyStatusMapper.mapStatus(
                ((TripTimeOnDate) env.getSource()).getOccupancyStatus()
              )
            )
            .build()
        )
        .field(
          GraphQLFieldDefinition.newFieldDefinition()
            .name("stopPositionInPattern")
            .type(new GraphQLNonNull(Scalars.GraphQLInt))
            .dataFetcher(env -> ((TripTimeOnDate) env.getSource()).getStopPosition())
            .build()
        )
        .field(
          GraphQLFieldDefinition.newFieldDefinition()
            .name("forBoarding")
            .type(new GraphQLNonNull(Scalars.GraphQLBoolean))
            .description("Whether vehicle may be boarded at quay.")
            .dataFetcher(env -> ((TripTimeOnDate) env.getSource()).getPickupType().isRoutable())
            .build()
        )
        .field(
          GraphQLFieldDefinition.newFieldDefinition()
            .name("forAlighting")
            .type(new GraphQLNonNull(Scalars.GraphQLBoolean))
            .description("Whether vehicle may be alighted at quay.")
            .dataFetcher(env -> ((TripTimeOnDate) env.getSource()).getDropoffType().isRoutable())
            .build()
        )
        .field(
          GraphQLFieldDefinition.newFieldDefinition()
            .name("requestStop")
            .type(new GraphQLNonNull(Scalars.GraphQLBoolean))
            .description("Whether vehicle will only stop on request.")
            .dataFetcher(
              env -> ((TripTimeOnDate) env.getSource()).getDropoffType() == COORDINATE_WITH_DRIVER
            )
            .build()
        )
        .field(
          GraphQLFieldDefinition.newFieldDefinition()
            .name("cancellation")
            .type(new GraphQLNonNull(Scalars.GraphQLBoolean))
            .description(
              "Whether stop is cancelled. This means that either the " +
                "ServiceJourney has a planned cancellation, the ServiceJourney has been " +
                "cancelled by real-time data, or this particular StopPoint has been " +
                "cancelled. This also means that both boarding and alighting has been " +
                "cancelled."
            )
            .dataFetcher(env -> ((TripTimeOnDate) env.getSource()).isCanceledEffectively())
            .build()
        )
        .field(
          GraphQLFieldDefinition.newFieldDefinition()
            .name("extraCall")
            .type(new GraphQLNonNull(Scalars.GraphQLBoolean))
            .description("Whether this call is an extra call introduced by real-time data")
            .dataFetcher(env -> ((TripTimeOnDate) env.getSource()).isExtraCall())
            .build()
        )
        .field(
          GraphQLFieldDefinition.newFieldDefinition()
            .name("notExpectedArrival")
            .type(new GraphQLNonNull(Scalars.GraphQLBoolean))
            .description(
              "Whether the real-time data reports that the vehicle is not expected to arrive at this quay, for example at an on-demand stop that has not been booked yet. " +
                "Unlike cancellation, the call is still part of the planned service and may be served if it is booked. Always false when no real-time data says so."
            )
            .dataFetcher(env -> ((TripTimeOnDate) env.getSource()).isNotExpectedArrival())
            .build()
        )
        .field(
          GraphQLFieldDefinition.newFieldDefinition()
            .name("notExpectedDeparture")
            .type(new GraphQLNonNull(Scalars.GraphQLBoolean))
            .description(
              "Whether the real-time data reports that the vehicle is not expected to depart from this quay, for example at an on-demand stop that has not been booked yet. " +
                "Unlike cancellation, the call is still part of the planned service and may be served if it is booked. Always false when no real-time data says so."
            )
            .dataFetcher(env -> ((TripTimeOnDate) env.getSource()).isNotExpectedDeparture())
            .build()
        )
        .field(
          GraphQLFieldDefinition.newFieldDefinition()
            .name("date")
            .type(new GraphQLNonNull(TransmodelScalars.DATE_SCALAR))
            .description("The date the estimated call is valid for.")
            .dataFetcher(env -> ((TripTimeOnDate) env.getSource()).getServiceDay())
            .build()
        )
        .field(
          GraphQLFieldDefinition.newFieldDefinition()
            .name("serviceJourneyEstimatedCalls")
            .type(new GraphQLNonNull(sjEstimatedCallType))
            .description("Estimated calls for the ServiceJourney on this date.")
            .dataFetcher(DataFetchingEnvironment::getSource)
            .build()
        )
        .field(
          GraphQLFieldDefinition.newFieldDefinition()
            .name("serviceJourney")
            .type(new GraphQLNonNull(serviceJourneyType))
            .dataFetcher(env -> ((TripTimeOnDate) env.getSource()).getTrip())
            .build()
        )
        .field(
          GraphQLFieldDefinition.newFieldDefinition()
            .name("datedServiceJourney")
            .type(datedServiceJourneyType)
            .dataFetcher(env ->
              GqlUtil.getTransitService(env).getTripOnServiceDate(
                new TripIdAndServiceDate(
                  env.<TripTimeOnDate>getSource().getTrip().getId(),
                  env.<TripTimeOnDate>getSource().getServiceDay()
                )
              )
            )
            .build()
        )
        .field(
          GraphQLFieldDefinition.newFieldDefinition()
            .name("destinationDisplay")
            .type(destinationDisplayType)
            .dataFetcher(DataFetchingEnvironment::getSource)
            .build()
        )
        .field(
          GraphQLFieldDefinition.newFieldDefinition()
            .name("notices")
            .type(new GraphQLNonNull(new GraphQLList(new GraphQLNonNull(noticeType))))
            .dataFetcher(env -> {
              TripTimeOnDate tripTimeOnDate = env.getSource();
              return GqlUtil.getTransitService(env).findNotices(tripTimeOnDate.getStopTimeKey());
            })
            .build()
        )
        .field(
          GraphQLFieldDefinition.newFieldDefinition()
            .name("situations")
            .withDirective(TransmodelDirectives.TIMING_DATA)
            .type(new GraphQLNonNull(new GraphQLList(new GraphQLNonNull(ptSituationElementType))))
            .description("Get all relevant situations for this EstimatedCall.")
            .dataFetcher(env ->
              getAllRelevantAlerts(env.getSource(), GqlUtil.getTransitAlertService(env))
            )
            .build()
        )
        .field(
          GraphQLFieldDefinition.newFieldDefinition()
            .name("bookingArrangements")
            .description("Booking arrangements for this EstimatedCall.")
            .type(bookingArrangementType)
            .dataFetcher(env -> env.<TripTimeOnDate>getSource().getPickupBookingInfo())
            .build()
        )
        .field(
          GraphQLFieldDefinition.newFieldDefinition()
            .name("arrivalReplacedBy")
            .description(
              "Information about any trips replacing the current trip at the arrival of this call."
            )
            .type(new GraphQLNonNull(new GraphQLList(new GraphQLNonNull(replacedByType))))
            .dataFetcher(env -> {
              var source = env.<TripTimeOnDate>getSource();
              return source.getArrivalReplacedBys();
            })
            .build()
        )
        .field(
          GraphQLFieldDefinition.newFieldDefinition()
            .name("departureReplacedBy")
            .description(
              "Information about any trips replacing the current trip at the departure of this call."
            )
            .type(new GraphQLNonNull(new GraphQLList(new GraphQLNonNull(replacedByType))))
            .dataFetcher(env -> {
              var source = env.<TripTimeOnDate>getSource();
              return source.getDepartureReplacedBys();
            })
            .build()
        )
        //                .field(GraphQLFieldDefinition.newFieldDefinition()
        //                        .name("flexible")
        //                        .type(Scalars.GraphQLBoolean)
        //                        .description("Whether this call is part of a flexible trip. This means that arrival or departure " +
        //                                "times are not scheduled but estimated within specified operating hours.")
        //                        .dataFetcher(env -> ((TripTimeShort) env.getSource()).isFlexible())
        //                        .build())
        .build()
    );
  }

  /// Determines the RealTimeState for the specific stop, if NO_DATA on Stop its RealTimeState is
  /// regarded as "Scheduled"
  private static TransmodelRealTimeState getRealtimeStateOnStop(DataFetchingEnvironment env) {
    TripTimeOnDate tripTimeOnDate = env.getSource();
    return tripTimeOnDate.isNoDataStop()
      ? TransmodelRealTimeState.SCHEDULED
      : RealtimeStateMapper.map(tripTimeOnDate.getTripTimes());
  }

  /// Same as [#calcTime(TripTimeOnDate, ToIntFunction)]. If the offset is `-1`, this method
  /// returns `null`.
  @Nullable
  private static Long calcTimeOptional(
    DataFetchingEnvironment env,
    ToIntFunction<TripTimeOnDate> offsetProvider
  ) {
    TripTimeOnDate instance = env.getSource();
    int offset = offsetProvider.applyAsInt(instance);
    return offset == -1 ? null : calcTime(instance, offset);
  }

  /// Calculate the Epoch time in milliseconds from the given `instance` and `timeOffsetProvider`.
  private static long calcTime(
    DataFetchingEnvironment env,
    ToIntFunction<TripTimeOnDate> timeOffsetProvider
  ) {
    TripTimeOnDate instance = env.getSource();
    return calcTime(instance, timeOffsetProvider.applyAsInt(instance));
  }

  private static long calcTime(TripTimeOnDate instance, int offset) {
    return 1000L * (instance.getServiceDayMidnight() + offset);
  }

  /**
   * Resolves all AlertPatches that are relevant for the supplied TripTimeOnDate.
   */
  private static Collection<TransitAlert> getAllRelevantAlerts(
    TripTimeOnDate tripTimeOnDate,
    TransitAlertService alertPatchService
  ) {
    Trip trip = tripTimeOnDate.getTrip();
    FeedScopedId tripId = trip.getId();
    FeedScopedId routeId = trip.getRoute().getId();

    StopLocation stop = tripTimeOnDate.getStop();
    FeedScopedId stopId = stop.getId();

    Collection<TransitAlert> allAlerts = new HashSet<>();

    final LocalDate serviceDate = tripTimeOnDate.getServiceDay();

    Set<StopCondition> stopConditions = Set.of(
      StopCondition.STOP,
      StopCondition.START_POINT,
      StopCondition.EXCEPTIONAL_STOP
    );

    var direction = trip.getDirection();

    // Quay
    allAlerts.addAll(alertPatchService.getStopAlerts(stopId, stopConditions));
    allAlerts.addAll(
      alertPatchService.getStopAndTripAlerts(stopId, tripId, serviceDate, stopConditions)
    );
    allAlerts.addAll(
      alertPatchService.getStopAndRouteAlerts(stopId, routeId, stopConditions, direction)
    );
    // StopPlace
    if (stop.getParentStation() != null) {
      FeedScopedId parentStopId = stop.getParentStation().getId();
      allAlerts.addAll(alertPatchService.getStopAlerts(parentStopId, stopConditions));
      allAlerts.addAll(
        alertPatchService.getStopAndTripAlerts(parentStopId, tripId, serviceDate, stopConditions)
      );
      allAlerts.addAll(
        alertPatchService.getStopAndRouteAlerts(parentStopId, routeId, stopConditions, direction)
      );
    }
    // Trip
    allAlerts.addAll(alertPatchService.getTripAlerts(tripId, serviceDate));
    // Route
    allAlerts.addAll(alertPatchService.getRouteAlerts(routeId));
    // Agency
    // TODO OTP2 This should probably have a FeedScopeId argument instead of string
    allAlerts.addAll(alertPatchService.getAgencyAlerts(trip.getRoute().getAgency().getId()));
    // Route's direction
    allAlerts.addAll(alertPatchService.getDirectionAndRouteAlerts(direction, routeId));

    long serviceDay = tripTimeOnDate.getServiceDayMidnight();
    long arrivalTime = tripTimeOnDate.getRealtimeArrival();
    long departureTime = tripTimeOnDate.getRealtimeDeparture();

    filterSituationsByDateAndStopConditions(
      allAlerts,
      Instant.ofEpochSecond(serviceDay + arrivalTime),
      Instant.ofEpochSecond(serviceDay + departureTime)
    );

    return allAlerts;
  }

  private static void filterSituationsByDateAndStopConditions(
    Collection<TransitAlert> alertPatches,
    Instant fromTime,
    Instant toTime
  ) {
    if (alertPatches != null) {
      alertPatches.removeIf(
        alertPatch -> !alertPatch.isActiveDuring(TimePeriod.of(fromTime, toTime))
      );
    }
  }
}
