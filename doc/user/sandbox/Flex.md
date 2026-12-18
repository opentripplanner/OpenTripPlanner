# Flexible transit routing

## Contact Info

- Leonard Ehrenfried, [mail@leonard.io](mailto:mail@leonard.io)
- Entur, Norway

## Documentation

To enable this turn on `FlexRouting` as a feature in `otp-config.json`.

The GTFS feeds must conform to the final, approved version of the draft which has been merged into
the [mainline specification](https://gtfs.org/schedule/reference/) in March 2024.

### Experimental features

This sandbox feature also reads two experimental fields from `trips.txt`:

- `safe_duration_factor`: a multiplier for the estimated travel time (default: `1.0`).
- `safe_duration_offset`: a fixed adjustment in seconds (default: `0`).

When applied, the adjustment multiplies the estimated travel time by the factor, rounds to the
nearest second, and adds the offset.

These features are currently
[undergoing specification](https://github.com/MobilityData/gtfs-flex/pull/79) and their definition
might change. OTP's implementation will be also be changed so be careful when relying on this
feature.

## Configuration

This feature allows a limited number of config options. To change the configuration, add the
following to `router-config.json`.

<!-- config BEGIN -->
<!-- NOTE! This section is auto-generated. Do not change, change doc in code instead. -->

### Example configuration

```JSON
// router-config.json
{
  "flex" : {
    "maxTransferDuration" : "5m",
    "maxFlexTripDuration" : "45m",
    "maxAccessWalkDuration" : "15m",
    "maxEgressWalkDuration" : "15m"
  }
}
```
### Overview

| Config Parameter                                     |    Type    | Summary                                                                                                                       |  Req./Opt. | Default Value | Since |
|------------------------------------------------------|:----------:|-------------------------------------------------------------------------------------------------------------------------------|:----------:|---------------|:-----:|
| [boardCost](#flex_boardCost)                         |  `integer` | A board cost added to the generalized cost of a flex leg.                                                                     | *Optional* | `600`         |  2.10 |
| [maxAccessWalkDuration](#flex_maxAccessWalkDuration) | `duration` | The maximum duration the passenger will be allowed to walk to reach a flex stop or zone.                                      | *Optional* | `"PT45M"`     |  2.3  |
| [maxEgressWalkDuration](#flex_maxEgressWalkDuration) | `duration` | The maximum duration the passenger will be allowed to walk after leaving the flex vehicle at the final destination.           | *Optional* | `"PT45M"`     |  2.3  |
| [maxFlexTripDuration](#flex_maxFlexTripDuration)     | `duration` | How long can a non-scheduled flex trip at maximum be.                                                                         | *Optional* | `"PT45M"`     |  2.3  |
| [maxTransferDuration](#flex_maxTransferDuration)     | `duration` | How long should a passenger be allowed to walk after getting out of a flex vehicle and transferring to a flex or transit one. | *Optional* | `"PT5M"`      |  2.3  |
| reluctance                                           |  `double`  | A factor multiplied with the travel time of a flex leg to calculate the weight.                                               | *Optional* | `1.0`         |  2.10 |


### Details

<h4 id="flex_boardCost">boardCost</h4>

**Since version:** `2.10` ∙ **Type:** `integer` ∙ **Cardinality:** `Optional` ∙ **Default value:** `600`   
**Path:** /flex 

A board cost added to the generalized cost of a flex leg.

This cost is applied once per any type of flex leg including access/egress and direct legs,
penalizing the act of boarding the flex vehicle.


<h4 id="flex_maxAccessWalkDuration">maxAccessWalkDuration</h4>

**Since version:** `2.3` ∙ **Type:** `duration` ∙ **Cardinality:** `Optional` ∙ **Default value:** `"PT45M"`   
**Path:** /flex 

The maximum duration the passenger will be allowed to walk to reach a flex stop or zone.

If you have multiple overlapping flex zones the high default value can lead to performance problems.
A lower value means faster routing.

Depending on your service this might be what you want to do anyway: many flex services are used
by passengers with mobility problems so offering a long walk might be problematic. In other words,
if you can walk 45 minutes to a flex stop/zone you're unlikely to be the target audience for those
services.


<h4 id="flex_maxEgressWalkDuration">maxEgressWalkDuration</h4>

**Since version:** `2.3` ∙ **Type:** `duration` ∙ **Cardinality:** `Optional` ∙ **Default value:** `"PT45M"`   
**Path:** /flex 

The maximum duration the passenger will be allowed to walk after leaving the flex vehicle at the final destination.

If you have multiple overlapping flex zones the high default value can lead to performance problems.
A lower value means faster routing.

Depending on your service this might be what you want to do anyway: many flex services are used
by passengers with mobility problems so offering a long walk might be problematic. In other words,
if you can walk 45 minutes to a flex stop/zone you're unlikely to be the target audience for those
services.


<h4 id="flex_maxFlexTripDuration">maxFlexTripDuration</h4>

**Since version:** `2.3` ∙ **Type:** `duration` ∙ **Cardinality:** `Optional` ∙ **Default value:** `"PT45M"`   
**Path:** /flex 

How long can a non-scheduled flex trip at maximum be.

This is used for all trips which are of type `UnscheduledTrip`. The value includes the access/egress duration to the boarding/alighting of the flex trip, as well as the connection to the transit stop.

<h4 id="flex_maxTransferDuration">maxTransferDuration</h4>

**Since version:** `2.3` ∙ **Type:** `duration` ∙ **Cardinality:** `Optional` ∙ **Default value:** `"PT5M"`   
**Path:** /flex 

How long should a passenger be allowed to walk after getting out of a flex vehicle and transferring to a flex or transit one.

This was mainly introduced to improve performance which is also the reason for not
using the existing value with the same name: fixed schedule transfers are computed
during the graph build but flex ones are calculated at request time and are more
sensitive to slowdown.

A lower value means that the routing is faster.





<!-- config END -->

## Changelog

### OTP 2.1

- Initial implementation of Flexible transit routing
- Use one-to-many search in order to make the performance of the StreetFlexPathCalculator
  acceptable. (April 2021)
- Also link transit stops used by flex trips to the closest car traversable edge. This allows flex
  street routing all the way to the stop. (April 2021)
- Fix performance issues with the StreetFlexPathCalculator
  [#3460](https://github.com/opentripplanner/OpenTripPlanner/pull/3460)
- Improve performance of flex access/egress routing
  [#3661](https://github.com/opentripplanner/OpenTripPlanner/pull/3661)
- Allow getting on and off at the same flex stop time
  [#3720](https://github.com/opentripplanner/OpenTripPlanner/pull/3720)
- Calculate fare for flex routes
  [#3743](https://github.com/opentripplanner/OpenTripPlanner/pull/3743)

### OTP 2.3

- Enable configuration of `maxFlexTripDuration` and change of type of `maxTransferDuration` routes
  [#4642](https://github.com/opentripplanner/OpenTripPlanner/pull/4642)
