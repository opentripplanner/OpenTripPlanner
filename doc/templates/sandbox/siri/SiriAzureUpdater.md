# SIRI Azure Updater

This is a sandbox extension developed by Skånetrafiken that allows OTP to fetch SIRI ET & SX
messages through _Azure Service Bus_. It also enables OTP to download historical data from en HTTP
endpoint on startup.

## Contact Info

Skånetrafiken, Sweden  
developer.otp@skanetrafiken.se

## Overview

SIRI ET and SX messages are propagated to OTP through _Azure Service Bus_. There are separate
updaters for SIRI ET and SX.

On startup, each updater first creates a new subscription on the Service Bus topic. If a `history`
endpoint is configured, it then requests historical messages from that endpoint. It can take some
time to get a response, so the timeout is set quite high. Once the history messages are processed,
the updater starts reading messages from the subscription.

When the updaters have processed the history messages, they mark themselves as primed and the
instance can start receiving requests. This ensures that no real-time message is missed and that all
OTP instances running in a cluster have exactly the same real-time data, so clients get the same
search results regardless of which instance they hit.

### History endpoint contract

The `history` configuration is optional. If it is left out, OTP does not fetch any historical
messages on startup.

There are separate endpoints for ET and SX. They are plain GET endpoints with the following query
parameters, formatted as ISO 8601 dates (`YYYY-MM-DD`):

| Updater | Parameters                                 |
| ------- | ------------------------------------------ |
| ET      | `fromDateTime`                             |
| SX      | `publishFromDateTime`, `publishToDateTime` |

The parameters define the time boundaries for the messages.

Both endpoints return an XML SIRI document containing ET or SX messages, formatted according to the
SIRI Nordic Profile. Since each SIRI ET message contains all the necessary data, it is enough to
return only the latest message for each DatedServiceJourney. Messages are processed in the order
they appear in the list, so multiple messages for the same DatedServiceJourney also work as long as
they are sorted with the newest message last.

### Matching on stop arrival times

ET messages are normally matched to trips by the ServiceJourney or DatedServiceJourney id in the
message. If no matching trip is found, an additional search can be performed based on the arrival
times and stop pattern in the message. This is turned off by default and can be enabled with the
`fuzzyMatching` parameter of the ET updater.

### Federated identity

Instead of a shared access key, OTP can connect to Service Bus using federated identity. Set
`authenticationType` to `federatedidentity` and provide `fullyQualifiedNamespace`.

## Configuration

To enable the SIRI updater you need to add it to the updaters section of the `router-config.json`.

### SIRI Azure ET Updater

<!-- INSERT: siri-azure-et-updater -->

### SIRI Azure SX Updater

<!-- INSERT: siri-azure-sx-updater -->

## Changelog

- Added configuration for turning off stop arrival time match feature.
- Initial version (April 2022)
- Minor changes in logging (November 2022)
- Retry fetch from history endpoint if it failed (February 2023)
- Solve a bug in SiriAzureETUpdater and improve error logging (March 2023)
- Add support with federated identity authentication (February 2024)
