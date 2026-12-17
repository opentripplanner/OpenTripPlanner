# Carpooling

## Contact Info

- Entur (Norway)
- Eivind Bakke

## Documentation

Carpooling lets a passenger join a trip that a driver has published. The driver makes a detour to
pick the passenger up and to drop the passenger off. The ride can cover the whole journey, or take
the passenger to or from public transport.

OTP offers a trip only if the car has a free seat for the whole ride and the detour stays within the
trip's deviation budgets: how much later than planned the car may arrive at each stop. Of the ways a
trip can take the passenger, OTP uses the one that adds the least driving time.

The carpool leg carries the provider's booking information.

### Configuration

Carpooling is a sandbox feature. Enable it in `otp-config.json`:

```json
{
  "otpFeatures": {
    "CarPooling": true
  }
}
```

The driver trips are read from a SIRI-ET feed. Add an updater for it to `router-config.json`:

```json
{
  "updaters": [
    {
      "type": "siri-et-carpooling-updater",
      "feedId": "carpooling",
      "url": "https://example.com/siri-et"
    }
  ]
}
```

The updater takes the parameters of the `siri-et-updater`, see
[SIRI configuration](../SIRI-Config.md), except that `fuzzyTripMatching`, `fuzzyMatching` and
`producerMetrics` have no effect. To read several feeds, add one updater per feed, each with its own
`feedId`.

Routing settings go in the `carpooling` section of `router-config.json`:

<!-- config BEGIN -->
<!-- NOTE! This section is auto-generated. Do not change, change doc in code instead. -->

```JSON
// router-config.json
{
  "carpooling" : {
    "boardCost" : 1200
  }
}
```

| Config Parameter |    Type   | Summary                                                                                         |  Req./Opt. | Default Value | Since |
|------------------|:---------:|-------------------------------------------------------------------------------------------------|:----------:|---------------|:-----:|
| boardCost        | `integer` | A cost added once to every carpool leg — direct, access and egress alike — for being picked up. | *Optional* | `1200`        |  2.11 |



<!-- config END -->

### Requesting a carpool ride

Carpool is a street mode of the `trip` query in the Transmodel API:

| Mode                  | The passenger rides                    |
| --------------------- | -------------------------------------- |
| `directMode: carpool` | from the origin to the destination     |
| `accessMode: carpool` | from the origin to a transit stop      |
| `egressMode: carpool` | from a transit stop to the destination |

As access or egress, carpool comes in addition to walking.

The ride is a leg with the mode `carpool`. Its times are those of the driver's trip: they are not
moved to the requested time. Where the car cannot stop right at the origin, the destination or the
transit stop, the passenger walks to or from a nearby place where it can.

The leg shows the passenger's own ride from pickup to dropoff, not the driver's route past the stops
of other passengers. Its times and distance do include those stops.

These request parameters, named as in [`routingDefaults`](../RouteRequest.md), apply to carpooling:

- `car.reluctance`: the cost of the time in the car. Carpooling has no reluctance of its own.
- `car.pickupTime`: how long the car stops for a pickup or a dropoff, as part of the detour.
- `accessEgress.maxDuration`, or `maxDurationForMode` for `walk`: the longest walk to or from the
  car.
- `accessEgress.maxDuration`, or `maxDurationForMode` for `carpool`: the longest access or egress
  leg, its walks included.
- `searchWindow`: how long after the requested time a direct ride may start or, for an arrive-by
  request, how long before it the ride may end. 5 hours if the request has none.

### SIRI-ET data format

Every `EstimatedVehicleJourney` is a driver trip:

- `EstimatedVehicleJourneyCode`: the trip id. A later journey with the same code replaces the trip.
- `OperatorRef`: the provider. Required.
- `Cancellation`: `true` removes the trip.
- `PublicContact`: how to book, see Booking below.
- `EstimatedCalls`: the stops in driving order: the origin, the stops of the passengers already
  booked, the destination.

Every `EstimatedCall` is a stop:

- **Location**: exactly one `DepartureStopAssignment`, or else exactly one `ArrivalStopAssignment`,
  with an `ExpectedFlexibleArea`: the centre of its `CircularArea`, or else the centroid of its
  `Polygon`, with positions as longitude latitude pairs.
- **Times**: `ExpectedDepartureTime` and `ExpectedArrivalTime`, or else the aimed times. The trip
  starts at the departure of the first call and ends at the arrival of the last; both are required.
- **Deviation budget**: how much a new passenger may delay the stop: the time from its arrival to
  its `LatestExpectedArrivalTime`, or 15 minutes if the call lacks either.
- **Seats**: `ExpectedDepartureCapacities/TotalCapacity` is the number of seats, taken from the
  first call that has it, or 5. `ExpectedDepartureOccupancy/OnboardCount` is the number of people in
  the car when it leaves the stop, or 1. Both include the driver.
- **Cancellation**: `true` leaves the stop out. A trip with fewer than two stops left is removed.

A journey is rejected if it is malformed, if OTP cannot route a car along its stops, or if it lasts
more than 2.5 hours from its start to the latest arrival at its destination.

### Booking

The trip's `PublicContact` is returned as the booking information of the carpool leg,
`bookingArrangements` in the Transmodel API: the `PhoneNumber` as it is, the `Url` as the booking
link.

The `Url` is a template in which OTP replaces two placeholders:

| Placeholder | Replaced by                             |
| ----------- | --------------------------------------- |
| `{from}`    | Where the passenger gets into the car   |
| `{to}`      | Where the passenger gets out of the car |

Each becomes `latitude,longitude` with six decimals. The passenger may walk to and from the car, so
these are not always the requested origin and destination. For example,

```
https://example.com/book/ENT:ServiceJourney:1?pickup={from}&dropoff={to}
```

becomes

```
https://example.com/book/ENT:ServiceJourney:1?pickup=59.911491,10.750184&dropoff=59.933077,10.784618
```

- A placeholder is replaced wherever and as often as it appears in the URL.
- Both placeholders are optional: a URL with neither is returned unchanged.
- The names are case-sensitive: `{From}` is not replaced.
- Once the placeholders are replaced, the URL must be a valid URI. Curly braces are not allowed in
  one, so a misspelt placeholder makes the URL invalid. An invalid URL is logged and left out, and
  the trip is kept.

## Current Limitations

- A carpool ride can only be requested through the Transmodel API.
- A request considers at most 30 trips, the ones passing closest to the passenger.
- A feed can have at most 10 000 trips at a time.
- The latest booking time of a carpool leg is a placeholder: the time the trip starts.
