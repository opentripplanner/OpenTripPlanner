These updaters support consuming SIRI-ET and SX messages via HTTPS. They aim to support the
[Nordic and EPIP SIRI profiles](./features-explained/Netex-Siri-Compatibility.md) which are subsets
of the SIRI specification.

For more documentation about the Norwegian profile and data, go to the
[Entur Real-Time Data](https://developer.entur.org/pages-real-time-intro) documentation and the
[Norwegian SIRI profile](https://enturas.atlassian.net/wiki/spaces/PUBLIC/pages/637370420/Norwegian+SIRI+profile).

To enable one of the SIRI updaters you need to add it to the `updaters` section of the
`router-config.json`.

## SIRI-ET Request/Response via HTTPS

This requires there to be a SIRI server that handles SIRI POST requests, stores requestor refs and
responds only with the newest data.

<!-- siri-et-updater BEGIN -->
<!-- NOTE! This section is auto-generated. Do not change, change doc in code instead. -->

| Config Parameter                                       |       Type      | Summary                                                                                                |  Req./Opt. | Default Value | Since |
|--------------------------------------------------------|:---------------:|--------------------------------------------------------------------------------------------------------|:----------:|---------------|:-----:|
| type = "siri-et-updater"                               |      `enum`     | The type of the updater.                                                                               | *Required* |               |  1.5  |
| blockReadinessUntilInitialized                         |    `boolean`    | Whether catching up with the updates should block the readiness check from returning a 'ready' result. | *Optional* | `false`       |  2.0  |
| feedId                                                 |     `string`    | The ID of the feed to apply the updates to.                                                            | *Required* |               |  2.0  |
| frequency                                              |    `duration`   | How often the updates should be retrieved.                                                             | *Optional* | `"PT1M"`      |  2.0  |
| [fuzzyTripMatching](#u__8__fuzzyTripMatching)          |    `boolean`    | **Deprecated**, use `fuzzyMatching`. If the fuzzy trip matcher should be used to match trips.          | *Optional* | `false`       |  2.0  |
| previewInterval                                        |    `duration`   | TODO                                                                                                   | *Optional* |               |  2.0  |
| producerMetrics                                        |    `boolean`    | If failure, success, and warning metrics should be collected per producer.                             | *Optional* | `false`       |  2.7  |
| requestorRef                                           |     `string`    | The requester reference.                                                                               | *Optional* |               |  2.0  |
| timeout                                                |    `duration`   | The HTTP timeout to download the updates.                                                              | *Optional* | `"PT15S"`     |  2.0  |
| [url](#u__8__url)                                      |     `string`    | The URL to send the HTTP requests to.                                                                  | *Required* |               |  2.0  |
| [fuzzyMatching](#u__8__fuzzyMatching)                  |     `object`    | Enable the fuzzy trip matcher, with options.                                                           | *Optional* |               |  2.11 |
|    [timeTolerance](#u__8__fuzzyMatching_timeTolerance) |    `duration`   | The maximum difference between the scheduled and the aimed times.                                      | *Optional* | `"PT0S"`      |  2.11 |
| [headers](#u__8__headers)                              | `map of string` | HTTP headers to add to the request. Any header key, value can be inserted.                             | *Optional* |               |  2.3  |


##### Parameter details

<h4 id="u__8__fuzzyTripMatching">fuzzyTripMatching</h4>

**Since version:** `2.0` ∙ **Type:** `boolean` ∙ **Cardinality:** `Optional` ∙ **Default value:** `false`   
**Path:** /updaters/[8] 

**Deprecated**, use `fuzzyMatching`. If the fuzzy trip matcher should be used to match trips.

`true` is the same as `"fuzzyMatching" : {}`. This parameter is ignored if `fuzzyMatching` is
set, so both can be set in a configuration used by OTP versions with and without
`fuzzyMatching`.


<h4 id="u__8__url">url</h4>

**Since version:** `2.0` ∙ **Type:** `string` ∙ **Cardinality:** `Required`   
**Path:** /updaters/[8] 

The URL to send the HTTP requests to.

Use the file protocol to set a directory for reading updates from a directory. The file
loader will look for xml files: '*.xml' in the configured directory. The files are
renamed by the loader when processed:

&nbsp;&nbsp;&nbsp; _a.xml_ &nbsp; ➞ &nbsp; _a.xml.inProgress_ &nbsp; ➞ &nbsp; _a.xml.ok_ &nbsp; or &nbsp; _a.xml.failed_



<h4 id="u__8__fuzzyMatching">fuzzyMatching</h4>

**Since version:** `2.11` ∙ **Type:** `object` ∙ **Cardinality:** `Optional`   
**Path:** /updaters/[8] 

Enable the fuzzy trip matcher, with options.

The fuzzy trip matcher identifies the scheduled trip of a SIRI-ET message by its last stop,
line, service date and the aimed times of the first and last call. Use it for producers whose
messages do not contain usable trip ids.

If this parameter is set, fuzzy trip matching is enabled with the given options and the
deprecated `fuzzyTripMatching` parameter is ignored. Use an empty object `{}` to enable fuzzy
trip matching with the default options.

If a trip matches the aimed times exactly, it is used. Otherwise, if more than one trip matches
within the time tolerance, the message is rejected.


<h4 id="u__8__fuzzyMatching_timeTolerance">timeTolerance</h4>

**Since version:** `2.11` ∙ **Type:** `duration` ∙ **Cardinality:** `Optional` ∙ **Default value:** `"PT0S"`   
**Path:** /updaters/[8]/fuzzyMatching 

The maximum difference between the scheduled and the aimed times.

A scheduled trip matches if its scheduled departure time at the first stop and its scheduled
arrival time at the last stop differ from the SIRI aimed times by at most this duration. Use
this if the producer sends aimed times in whole minutes, while the schedule contains seconds.
The tolerance must be in whole seconds and less than 30 minutes. A larger tolerance increases
the chance that more than one trip matches, in which case the message is rejected.


<h4 id="u__8__headers">headers</h4>

**Since version:** `2.3` ∙ **Type:** `map of string` ∙ **Cardinality:** `Optional`   
**Path:** /updaters/[8] 

HTTP headers to add to the request. Any header key, value can be inserted.



##### Example configuration

```JSON
// router-config.json
{
  "updaters" : [
    {
      "type" : "siri-et-updater",
      "url" : "https://example.com/some/path",
      "feedId" : "feed_id",
      "timeout" : "30s",
      "fuzzyMatching" : {
        "timeTolerance" : "59s"
      },
      "headers" : {
        "Authorization" : "Some-Token"
      }
    }
  ]
}
```

<!-- siri-et-updater END -->

## SIRI-SX Request/Response via HTTPS

<!-- siri-sx-updater BEGIN -->
<!-- NOTE! This section is auto-generated. Do not change, change doc in code instead. -->

| Config Parameter                |       Type      | Summary                                                                                                |  Req./Opt. | Default Value | Since |
|---------------------------------|:---------------:|--------------------------------------------------------------------------------------------------------|:----------:|---------------|:-----:|
| type = "siri-sx-updater"        |      `enum`     | The type of the updater.                                                                               | *Required* |               |  1.5  |
| blockReadinessUntilInitialized  |    `boolean`    | Whether catching up with the updates should block the readiness check from returning a 'ready' result. | *Optional* | `false`       |  2.0  |
| [earlyStart](#u__9__earlyStart) |    `duration`   | This value is subtracted from the actual validity defined in the message.                              | *Optional* | `"PT0S"`      |  2.0  |
| feedId                          |     `string`    | The ID of the feed to apply the updates to.                                                            | *Required* |               |  2.0  |
| frequency                       |    `duration`   | How often the updates should be retrieved.                                                             | *Optional* | `"PT1M"`      |  2.0  |
| requestorRef                    |     `string`    | The requester reference.                                                                               | *Optional* |               |  2.0  |
| timeout                         |    `duration`   | The HTTP timeout to download the updates.                                                              | *Optional* | `"PT15S"`     |  2.0  |
| [url](#u__9__url)               |     `string`    | The URL to send the HTTP requests to. Supports http/https and file protocol.                           | *Required* |               |  2.0  |
| [headers](#u__9__headers)       | `map of string` | HTTP headers to add to the request. Any header key, value can be inserted.                             | *Optional* |               |  2.3  |


##### Parameter details

<h4 id="u__9__earlyStart">earlyStart</h4>

**Since version:** `2.0` ∙ **Type:** `duration` ∙ **Cardinality:** `Optional` ∙ **Default value:** `"PT0S"`   
**Path:** /updaters/[9] 

This value is subtracted from the actual validity defined in the message.

Normally the planned departure time is used, so setting this to 10s will cause the
SX-message to be included in trip-results 10 seconds before the the planned departure
time.

<h4 id="u__9__url">url</h4>

**Since version:** `2.0` ∙ **Type:** `string` ∙ **Cardinality:** `Required`   
**Path:** /updaters/[9] 

The URL to send the HTTP requests to. Supports http/https and file protocol.


Use the file protocol to set a directory for reading updates from a directory. The file
loader will look for xml files: '*.xml' in the configured directory. The files are
renamed by the loader when processed:

&nbsp;&nbsp;&nbsp; _a.xml_ &nbsp; ➞ &nbsp; _a.xml.inProgress_ &nbsp; ➞ &nbsp; _a.xml.ok_ &nbsp; or &nbsp; _a.xml.failed_



<h4 id="u__9__headers">headers</h4>

**Since version:** `2.3` ∙ **Type:** `map of string` ∙ **Cardinality:** `Optional`   
**Path:** /updaters/[9] 

HTTP headers to add to the request. Any header key, value can be inserted.



##### Example configuration

```JSON
// router-config.json
{
  "updaters" : [
    {
      "type" : "siri-sx-updater",
      "url" : "https://example.com/some/path",
      "feedId" : "feed_id",
      "timeout" : "30s",
      "headers" : {
        "Key" : "Value"
      }
    }
  ]
}
```

<!-- siri-sx-updater END -->

## SIRI-ET Lite

SIRI Lite is not very well specified [[1]](https://nextcloud.leonard.io/s/8kZGNA7LHjd6ZbJ?dir=/)
[[2]](https://normes.transport.data.gouv.fr/normes/siri/profil-france/#protocoles-d%C3%A9change-des-donn%C3%A9es-siri)
but this updater supports the following definition:

> Fetching XML-formatted SIRI messages as a single GET request rather than the more common
> request/response flow.

This means that the XML feed must contain all updates for all trips, just like it is the case for
GTFS-RT TripUpdates.

<!-- siri-et-lite BEGIN -->
<!-- NOTE! This section is auto-generated. Do not change, change doc in code instead. -->

| Config Parameter                                        |       Type      | Summary                                                                                       |  Req./Opt. | Default Value | Since |
|---------------------------------------------------------|:---------------:|-----------------------------------------------------------------------------------------------|:----------:|---------------|:-----:|
| type = "siri-et-lite"                                   |      `enum`     | The type of the updater.                                                                      | *Required* |               |  1.5  |
| feedId                                                  |     `string`    | The ID of the feed to apply the updates to.                                                   | *Required* |               |  2.7  |
| frequency                                               |    `duration`   | How often the updates should be retrieved.                                                    | *Optional* | `"PT1M"`      |  2.7  |
| [fuzzyTripMatching](#u__15__fuzzyTripMatching)          |    `boolean`    | **Deprecated**, use `fuzzyMatching`. If the fuzzy trip matcher should be used to match trips. | *Optional* | `false`       |  2.7  |
| timeout                                                 |    `duration`   | The HTTP timeout to download the updates.                                                     | *Optional* | `"PT15S"`     |  2.7  |
| [url](#u__15__url)                                      |      `uri`      | The URL to send the HTTP requests to.                                                         | *Required* |               |  2.7  |
| [fuzzyMatching](#u__15__fuzzyMatching)                  |     `object`    | Enable the fuzzy trip matcher, with options.                                                  | *Optional* |               |  2.11 |
|    [timeTolerance](#u__15__fuzzyMatching_timeTolerance) |    `duration`   | The maximum difference between the scheduled and the aimed times.                             | *Optional* | `"PT0S"`      |  2.11 |
| [headers](#u__15__headers)                              | `map of string` | HTTP headers to add to the request. Any header key, value can be inserted.                    | *Optional* |               |  2.7  |


##### Parameter details

<h4 id="u__15__fuzzyTripMatching">fuzzyTripMatching</h4>

**Since version:** `2.7` ∙ **Type:** `boolean` ∙ **Cardinality:** `Optional` ∙ **Default value:** `false`   
**Path:** /updaters/[15] 

**Deprecated**, use `fuzzyMatching`. If the fuzzy trip matcher should be used to match trips.

`true` is the same as `"fuzzyMatching" : {}`. This parameter is ignored if `fuzzyMatching` is
set, so both can be set in a configuration used by OTP versions with and without
`fuzzyMatching`.


<h4 id="u__15__url">url</h4>

**Since version:** `2.7` ∙ **Type:** `uri` ∙ **Cardinality:** `Required`   
**Path:** /updaters/[15] 

The URL to send the HTTP requests to.

Use the file protocol to set a directory for reading updates from a directory. The file
loader will look for xml files: '*.xml' in the configured directory. The files are
renamed by the loader when processed:

&nbsp;&nbsp;&nbsp; _a.xml_ &nbsp; ➞ &nbsp; _a.xml.inProgress_ &nbsp; ➞ &nbsp; _a.xml.ok_ &nbsp; or &nbsp; _a.xml.failed_



<h4 id="u__15__fuzzyMatching">fuzzyMatching</h4>

**Since version:** `2.11` ∙ **Type:** `object` ∙ **Cardinality:** `Optional`   
**Path:** /updaters/[15] 

Enable the fuzzy trip matcher, with options.

The fuzzy trip matcher identifies the scheduled trip of a SIRI-ET message by its last stop,
line, service date and the aimed times of the first and last call. Use it for producers whose
messages do not contain usable trip ids.

If this parameter is set, fuzzy trip matching is enabled with the given options and the
deprecated `fuzzyTripMatching` parameter is ignored. Use an empty object `{}` to enable fuzzy
trip matching with the default options.

If a trip matches the aimed times exactly, it is used. Otherwise, if more than one trip matches
within the time tolerance, the message is rejected.


<h4 id="u__15__fuzzyMatching_timeTolerance">timeTolerance</h4>

**Since version:** `2.11` ∙ **Type:** `duration` ∙ **Cardinality:** `Optional` ∙ **Default value:** `"PT0S"`   
**Path:** /updaters/[15]/fuzzyMatching 

The maximum difference between the scheduled and the aimed times.

A scheduled trip matches if its scheduled departure time at the first stop and its scheduled
arrival time at the last stop differ from the SIRI aimed times by at most this duration. Use
this if the producer sends aimed times in whole minutes, while the schedule contains seconds.
The tolerance must be in whole seconds and less than 30 minutes. A larger tolerance increases
the chance that more than one trip matches, in which case the message is rejected.


<h4 id="u__15__headers">headers</h4>

**Since version:** `2.7` ∙ **Type:** `map of string` ∙ **Cardinality:** `Optional`   
**Path:** /updaters/[15] 

HTTP headers to add to the request. Any header key, value can be inserted.



##### Example configuration

```JSON
// router-config.json
{
  "updaters" : [
    {
      "type" : "siri-et-lite",
      "feedId" : "sta",
      "url" : "https://example.com/siri-lite/estimated-timetable/xml",
      "fuzzyTripMatching" : true,
      "fuzzyMatching" : {
        "timeTolerance" : "59s"
      }
    }
  ]
}
```

<!-- siri-et-lite END -->

## SIRI-SX Lite

This updater follows the same definition of SIRI Lite as the SIRI-ET one: it downloads the entire
feed in a single HTTP GET request.

<!-- siri-sx-lite BEGIN -->
<!-- NOTE! This section is auto-generated. Do not change, change doc in code instead. -->

| Config Parameter                 |       Type      | Summary                                                                    |  Req./Opt. | Default Value | Since |
|----------------------------------|:---------------:|----------------------------------------------------------------------------|:----------:|---------------|:-----:|
| type = "siri-sx-lite"            |      `enum`     | The type of the updater.                                                   | *Required* |               |  1.5  |
| [earlyStart](#u__16__earlyStart) |    `duration`   | This value is subtracted from the actual validity defined in the message.  | *Optional* | `"PT0S"`      |  2.0  |
| feedId                           |     `string`    | The ID of the feed to apply the updates to.                                | *Required* |               |  2.7  |
| frequency                        |    `duration`   | How often the updates should be retrieved.                                 | *Optional* | `"PT1M"`      |  2.7  |
| timeout                          |    `duration`   | The HTTP timeout to download the updates.                                  | *Optional* | `"PT15S"`     |  2.7  |
| [url](#u__16__url)               |      `uri`      | The URL to send the HTTP requests to.                                      | *Required* |               |  2.7  |
| [headers](#u__16__headers)       | `map of string` | HTTP headers to add to the request. Any header key, value can be inserted. | *Optional* |               |  2.7  |


##### Parameter details

<h4 id="u__16__earlyStart">earlyStart</h4>

**Since version:** `2.0` ∙ **Type:** `duration` ∙ **Cardinality:** `Optional` ∙ **Default value:** `"PT0S"`   
**Path:** /updaters/[16] 

This value is subtracted from the actual validity defined in the message.

Normally the planned departure time is used, so setting this to 10s will cause the
SX-message to be included in trip-results 10 seconds before the the planned departure
time.

<h4 id="u__16__url">url</h4>

**Since version:** `2.7` ∙ **Type:** `uri` ∙ **Cardinality:** `Required`   
**Path:** /updaters/[16] 

The URL to send the HTTP requests to.

Use the file protocol to set a directory for reading updates from a directory. The file
loader will look for xml files: '*.xml' in the configured directory. The files are
renamed by the loader when processed:

&nbsp;&nbsp;&nbsp; _a.xml_ &nbsp; ➞ &nbsp; _a.xml.inProgress_ &nbsp; ➞ &nbsp; _a.xml.ok_ &nbsp; or &nbsp; _a.xml.failed_



<h4 id="u__16__headers">headers</h4>

**Since version:** `2.7` ∙ **Type:** `map of string` ∙ **Cardinality:** `Optional`   
**Path:** /updaters/[16] 

HTTP headers to add to the request. Any header key, value can be inserted.



##### Example configuration

```JSON
// router-config.json
{
  "updaters" : [
    {
      "type" : "siri-sx-lite",
      "feedId" : "sta",
      "url" : "https://example.com/siri-lite/situation-exchange/xml"
    }
  ]
}
```

<!-- siri-sx-lite END -->

## SIRI-FM Elevator Status

This updater reads the status of elevators from a SIRI-FM (Facility Monitoring) feed. It downloads
the entire feed in a single HTTP GET request, and expects the status of all the elevators of the
feed in each response, also the ones in service. An elevator that is not in the response keeps its
last status, until OTP is restarted. A feed that only lists the elevators out of service is not
supported: an elevator that is repaired would stay out of service. The `ValidityPeriod` of a
`FacilityCondition` is ignored: a status applies as soon as it is received, also a closure that is
announced for later.

Several feeds can be configured, each with its own updater. Each elevator must be in one feed only:
if two feeds report the same elevator, each response overwrites its status.

An elevator that is out of service is not used by street routing, for example for wheelchair users.
The regular transfers avoid it too, with alternative transfer paths generated at graph build.

**The graph must be built with `elevatorAlternatives` in the transfer configuration.** Without the
alternative paths, the regular transfers do not follow the elevator status: a transfer through an
elevator can keep using it while it is out of service, or stay missing after it is back in service,
until OTP is restarted. OTP logs a warning at startup if this updater is configured and the graph
has no alternative paths.

The `FacilityRef` of a `FacilityCondition` must be the id of an elevator in the street graph. The
ids of the elevators are read from the OSM tags configured with `elevatorRefTags` in the build
configuration. A `FacilityCondition` whose features are given and do not include `lift` is ignored.

<!-- siri-fm-elevator BEGIN -->
<!-- NOTE! This section is auto-generated. Do not change, change doc in code instead. -->

| Config Parameter                       |       Type      | Summary                                                                    |  Req./Opt. | Default Value  | Since |
|----------------------------------------|:---------------:|----------------------------------------------------------------------------|:----------:|----------------|:-----:|
| type = "siri-fm-elevator"              |      `enum`     | The type of the updater.                                                   | *Required* |                |  1.5  |
| frequency                              |    `duration`   | How often the feed is polled.                                              | *Optional* | `"PT1M"`       |  2.11 |
| [unknownStatus](#u__17__unknownStatus) |      `enum`     | How an elevator with an unknown status is treated.                         | *Optional* | `"in-service"` |  2.11 |
| [url](#u__17__url)                     |      `uri`      | The URL of the SIRI-FM feed with the status of the elevators.              | *Required* |                |  2.11 |
| [headers](#u__17__headers)             | `map of string` | HTTP headers to add to the request. Any header key, value can be inserted. | *Optional* |                |  2.11 |


##### Parameter details

<h4 id="u__17__unknownStatus">unknownStatus</h4>

**Since version:** `2.11` ∙ **Type:** `enum` ∙ **Cardinality:** `Optional` ∙ **Default value:** `"in-service"`   
**Path:** /updaters/[17]   
**Enum values:** `in-service` | `out-of-service` | `keep-previous`

How an elevator with an unknown status is treated.

The status `unknown` and `partiallyAvailable`, or a missing status, is unknown.

 - `in-service` The elevator is in service. This is the default.
 - `out-of-service` The elevator is out of service, and is not used.
 - `keep-previous` The elevator keeps the status it has. If it has none, it is in service.


<h4 id="u__17__url">url</h4>

**Since version:** `2.11` ∙ **Type:** `uri` ∙ **Cardinality:** `Required`   
**Path:** /updaters/[17] 

The URL of the SIRI-FM feed with the status of the elevators.

The feed is polled with HTTP GET. Each response must contain the status of all the
elevators of the feed, also the ones in service: an elevator that is not in it keeps its
last status. The `FacilityRef` of a `FacilityCondition` is the id of the elevator, and
must match an id of an elevator in the street graph, see `elevatorRefTags` in the build
configuration.


<h4 id="u__17__headers">headers</h4>

**Since version:** `2.11` ∙ **Type:** `map of string` ∙ **Cardinality:** `Optional`   
**Path:** /updaters/[17] 

HTTP headers to add to the request. Any header key, value can be inserted.



##### Example configuration

```JSON
// router-config.json
{
  "updaters" : [
    {
      "type" : "siri-fm-elevator",
      "url" : "https://example.com/siri-lite/facility-monitoring/xml",
      "frequency" : "1m",
      "unknownStatus" : "keep-previous",
      "headers" : {
        "Authorization" : "Some-Token"
      }
    }
  ]
}
```

<!-- siri-fm-elevator END -->
