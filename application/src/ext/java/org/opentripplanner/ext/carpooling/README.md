# Carpooling

The carpooling extension matches a passenger with the trips that drivers have published. The driver
makes a detour to pick the passenger up and to drop the passenger off. A trip is offered only if
the car has a free seat and the detour delays no stop of the trip more than its deviation budget
allows.

The extension is enabled with the `CarPooling` feature flag. Configuration, the SIRI-ET data format
and the API are described in `doc/user/sandbox/Carpooling.md`.

## Terms

- **Leg**: the drive from one stop of a driver's trip to the next.
- **Deviation budget**: how much later than planned the car may arrive at a stop.
- **Snap**: a vertex near a location that a car can drive to and away from, with the walk between
  the two.
- **Corridor**: what a trip can serve, computed once when the trip arrives.

## When a trip arrives

`SiriETCarpoolingUpdater` maps a SIRI-ET journey to a `CarpoolTrip` and resolves its stops to street
vertices. `CorridorBuilder` then computes the trip's `CarpoolCorridor`:

- the driving time of every leg, and its limit: the driving time plus the deviation budget;
- for every leg, the transit stops the car can detour to within that limit, with the driving times
  to and from each.

The trip is stored with its corridor in the `CarpoolingRepository`. It is removed when the feed
cancels it, when it cannot be routed, or two days after it has ended.

Versions of a trip are applied in the order the source recorded them (SIRI `RecordedAtTime`, the
journey's own or its frame's), not the order they arrive. A journey recorded before the version
already applied is ignored, also when that version removed the trip, so an older version delivered
late never reverts a trip or brings a cancelled one back. A version recorded at the same time, or
with no `RecordedAtTime` on either side, is applied. The timestamps are compared only with each
other, never with the local clock.

## When a request arrives

`DefaultCarpoolingService` answers two kinds of request. In a direct request the passenger rides
from the origin to the destination. In an access/egress request the passenger rides to or from a
transit stop, and Raptor adds the transit. Both take the same steps:

1. **Snap the passenger** (`PassengerSnapper`): find where a car can stop for the passenger, within
   the request's walk limit. A direct request snaps the origin and the destination, an access/egress
   request only the passenger's own end.
2. **Pre-filter the trips** (`TripPreFilters`), without any street search. A trip is dropped only if
   it cannot serve the passenger:
   - `TimeTripFilter`: the car cannot be at the passenger inside the passenger's time window;
   - `CapacityTripFilter`: the car is full on every leg;
   - `CorridorTripFilter`: no leg can detour to the passenger within its limit, even in a straight
     line at the highest car speed in the graph.
3. **Keep the closest trips** (`ClosestCandidateTrips`): at most 30, the ones passing closest to the
   passenger. An access/egress request then drops the trips without a transit stop the passenger
   can use (`UsableStops`).
4. **Find the best insertion** (`InsertionEvaluator`): for every trip, the pickup leg and the
   dropoff leg that add the least driving time, with every later stop within its deviation budget
   and a free seat on every leg the passenger rides. An access/egress request does this for each
   transit stop the passenger can use with the trip, so one trip can give several insertions.
5. **Return the result.** A direct insertion becomes an itinerary (`CarpoolItineraryMapper`), which
   is dropped if it starts or ends outside the passenger's time window (`TimeItineraryFilter`). An
   access/egress insertion within the request's maximum access/egress duration becomes a
   `CarpoolAccessEgress` for Raptor, with its times fixed by the driver's schedule.

## Driving times

- The driving time of a trip's leg, and between a stop of the trip and a transit stop, comes from
  the trip's corridor.
- The driving time to and from the passenger comes from the passenger's car trees
  (`PassengerTrees`): the shortest-path trees out of and into the passenger's snapped vertices,
  shared by all the trips of the request.

So finding the insertions takes no street search per trip; only the paths of the itineraries that
are returned are searched afterwards. The trees are the part of a request that grows: with the
deviation budgets, and with the number of candidate trips, since they have to reach the stops of all
of them.

## Package structure

```
org.opentripplanner.ext.carpooling/
├── CarpoolingService       # Main API interface
├── CarpoolingRepository    # Trip data management
├── CarpoolingParameters    # The routing limits and heuristics, in one place
├── model/                  # A driver's trip and its stops; the carpool leg of an itinerary
├── updater/                # Reads the driver trips from SIRI-ET
├── street/                 # Car searches on the street graph; snapping to where a car can stop
├── corridor/               # What a trip can serve, computed when the trip arrives
├── filter/                 # The filters screening trips and itineraries
├── routing/                # The request; insertion of the passenger into its candidate trips
├── mapping/                # The rides as Raptor access/egress legs and as itineraries
├── internal/               # The service and the repository implementations
├── config/                 # The `carpooling` section of router-config.json
└── configure/              # Dagger module
```
