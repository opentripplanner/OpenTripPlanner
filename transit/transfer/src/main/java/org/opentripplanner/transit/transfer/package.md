# Transfers

## Regular Transfers

### Core concepts

A name in ~~strikethrough~~ is an old name of the term. The code is not renamed yet, so some classes
still have the old name.

| Term                                                                                                                     | Meaning in this module                                                                                                                                                                                                                                                                                                                                                          |
| ------------------------------------------------------------------------------------------------------------------------ | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| **Regular Transfer**                                                                                                     | The generic concept, for example a walk (or other street) connection between two regular stops, used by Raptor. It excludes flex and stop-to-stop transfers defined in the transit feed.                                                                                                                                                                                        |
| **Street Path (`P`)** (~~Path / path template; `NearbyStop` in the application module~~)                                 | The street path of a transfer produced by AStar. It is opaque to this module.                                                                                                                                                                                                                                                                                                   |
| **Routing Transfer**                                                                                                     | A compact, routing-time representation of a transfer: `(toStop, c1, durationInSeconds)`. It is used by Raptor, and a set is cached for each set of User Preferences.                                                                                                                                                                                                            |
| **User Preferences**                                                                                                     | The traveler's street preferences, such as speed and reluctance for a given street mode. Some properties are shared and some are mode specific.                                                                                                                                                                                                                                 |
| **User Preference Distance** (~~normalizedDistance, "closest profile"~~)                                                 | Two instances can be matched by distance - a sum of all property distances. Each property distance is weighted and the delta may be on a linear or logarithmic scale. The distance is not symmetric: it goes from the user to the profile, and a profile with less safety (the walk safety factor, the bicycle safety) than the user wants is further away than one with more.  |
| **Profile type** (`TransferProfileType`)                                                                                 | The way the traveler moves: walk, wheelchair, bicycle or car. The profiles of a type have the same kind of User Preferences and share the Street Parameters and the Max Duration. A request is matched to a type by its transfer street mode, and for walking by the wheelchair flag.                                                                                           |
| **Street Parameters**                                                                                                    | The parameters of the street search that are not User Preferences, for example the stairs reluctance. They are set once for each Profile Type, and are the same for all profiles of the type. They are part of the Routing Request (`R`) of the type.                                                                                                                           |
| **Max Duration**                                                                                                         | How far from a stop the transfers are searched when the Transfer Templates are generated, measured with the User Preferences of the profile. There is one for each Profile Type, shared by all profiles of the type. For a bicycle it depends on the modes the stops allow (`MaxDurationsPreference`).                                                                          |
| **Transfer Profile**                                                                                                     | A configured profile of a Profile Type, used to generate a set of Transfer Templates for a given set of User Preferences.                                                                                                                                                                                                                                                       |
| **Reuse** (~~Parent profile, Deduplication profile~~)                                                                    | The profiles are generated in the declared order. A path of a profile that costs about the same as a path of an earlier profile, of any type, see Reuse limit, is the path of the earlier profile: the same object is stored once for both profiles. If several earlier paths are equivalent, the one that costs least for the profile is used.                                 |
| **Reuse limit** (~~Deduplication limit~~)                                                                                | The tolerance, a linear function of the cost, that decides if a path of an earlier profile is equivalent to the best path of a profile. The cost is compared with the preferences of the profile. It applies to cost only, not duration. It is configured with `reuseLimit` for each profile.                                                                                   |
| **Warmup**                                                                                                               | When the server starts, the Routing Transfers are created for the preferences of every profile, and for the warmup entries. A **warmup entry** is user preferences that are warmed up too. It has no paths of its own, and is matched against the profiles like any request: the Routing Transfers are created from the paths of the profile with the closest user preferences. |
| **Transfer Template** (~~no type; the code stores only `P` as "path template", keyed by `(profile, fromStop, toStop)`~~) | The street path, from/to stop information needed to generate a RaptorTransfer. This is generated at build time and should be updated by realtime updates if needed. E.g. New stops used or elevator opened/closed. Templates take up a lot of memory, Routing Transfers do not.                                                                                                 |
| **Routing Transfer Cache** (~~RegularTransferServiceCache~~)                                                             | For every transit planning request, the User Preferences are used to look up or compute the Routing Transfers for that request. The set is cached, to avoid recomputation. It is a bounded LRU cache keyed on User Preferences.                                                                                                                                                 |
| **From/To Stop Id/Index**                                                                                                | The stop each transfer goes from(start) and to(end). In Raptor an `int` index is used for performance, while we use the `id : FeedScopedId` elsewhere. Be explicit use the suffix: id/index                                                                                                                                                                                     |
| **Street Path Search Result** (~~`TransferPath`~~)                                                                       | A street path `P` found by the street path search from a stop, together with the stop it arrives at and its Routing Transfer Criteria. It is the result of one search for a profile, before the User Preferences of a request are applied.                                                                                                                                      |
| **Routing Transfer Criteria** (~~PathCriteria~~)                                                                         | The pair `(c1, durationInSeconds)` of a path under given preferences.                                                                                                                                                                                                                                                                                                           |
| **Routing Request (`R`)** (~~Request Parameters~~)                                                                       | The request type of the application, opaque to this module. Each Profile Type has a base request, built from its Street Parameters. The User Preferences of a profile are applied on top of it to search for and re-cost the paths. `TransferRequestMapper` maps between a request and User Preferences.                                                                        |

### Storage and lifecycle

| Term                                                                            | Meaning                                                                                             |
| ------------------------------------------------------------------------------- | --------------------------------------------------------------------------------------------------- |
| **Import Repository** (~~Build repository~~) (`RegularTransferBuildRepository`) | Graph-build and serialized form. It is sealed when the runtime repository is created.               |
| **Runtime repository** (`RegularTransferRepository`)                            | Mutable, writer-thread only, inside the transaction framework.                                      |
| **Snapshot** (`RegularTransferRepositorySnapshot`)                              | Immutable read view, published on each commit. A request resolves one for its whole duration.       |
| **Seal**                                                                        | After sealing, writes to the build repository throw.                                                |
| **Leaf**                                                                        | All paths from one `fromStop` under one profile. It is the unit of change.                          |
| **Replace / reset**                                                             | `replaceTransfersFrom` swaps a leaf, and `resetTransfersFrom` restores the leaf of the graph build. |
| **TemplatePathsByUserProfile / ByStop**                                         | The two key levels of the stored templates: profile, then `fromStop`, then `toStop`.                |

### Caching

| Term                              | Meaning                                                                                                                         |
| --------------------------------- | ------------------------------------------------------------------------------------------------------------------------------- |
| **Single-flight**                 | Concurrent requests for the same key wait for one creation.                                                                     |
| **Carry forward**                 | A new snapshot's cache is derived from the previous one.                                                                        |
| **Stale entry**                   | An entry whose source paths changed. It is patched instead of rebuilt.                                                          |
| **Patch vs. create from scratch** | Patching is used when at most `MAX_PATCHED_STOPS_SHARE` (5%) of stops changed. Memory locality is the reason for the threshold. |

### Realtime updates

The regular transfers are generated at graph build time, but the module is designed to change them
at runtime. There are two reasons to do so:

- **Elevators.** An elevator that is out of order should not be used for wheelchair transfers, see
  [#6533](https://github.com/opentripplanner/OpenTripPlanner/issues/6533).
- **Changed trip patterns.** Realtime updates can use stops that have no transfers, for example a
  new stop in an extra journey. Today this is solved by generating more transfers than necessary at
  graph build time, see [#7074](https://github.com/opentripplanner/OpenTripPlanner/issues/7074).

The remaining work is tracked in
[#8061](https://github.com/opentripplanner/OpenTripPlanner/issues/8061).

**What is supported today.**

- The **runtime repository** replaces the transfers of one leaf (all paths from one `fromStop` under
  one profile) with `replaceTransfersFrom`, and restores the graph-build paths of a leaf with
  `resetTransfersFrom`. The paths generated at graph build are never copied: they are shared, and
  the replaced leaves are kept separately.
- **Closable facilities.** A path may depend on facilities that can be closed, for example
  elevators, given as opaque `closableFacilityIds`. With `transfers.elevatorAlternatives` on, the
  graph build stores the **alternative paths** of each transfer whose best path depends on such ids:
  for every non-empty subset of the ids, the best path of the profile that avoids it. They are
  stored in the cost order of the profile, the best path first.
- A change of the closed facilities is **prepared** against a snapshot, off the writer thread:
  `snapshot.changeTransfers().closeFacilities(ids).prepare()`. The complete set of closed facilities
  is given. Preparing marks the stops with a transfer whose paths depend on a changed id, and
  re-costs the Raptor transfers of the profiles and the warmup entries for those stops; if no id
  changed, nothing is re-costed. The writer thread only **applies** the change with `apply`, with
  the closed facilities it must have after the change, and stores the result. If the repository
  changed since the snapshot, or the closed facilities differ from the prepared ones, the change is
  prepared again on the writer thread. `apply` is the only way to change the closed facilities of
  the repository.
- The snapshot applies its closed set in one **view of the paths** (`OpenTemplatePaths`): a transfer
  uses the first of its paths that depends on no closed facility, and has no transfer if there is
  none. The Raptor transfers and the paths of the itineraries (`findPath`, `findPathsFrom`) both
  read this view, so they agree on the path. The profile decides the path: the request preferences
  only re-cost it, like the best paths. Replaced leaves have no alternatives and are used whatever
  is closed.
- The repository is updated in a transaction on the transaction framework. Each commit publishes a
  new immutable **snapshot**. A request resolves one snapshot at its start, so the transfers used
  for routing and the paths used for the itineraries always come from the same snapshot, even if an
  update is committed while the request runs.
- The **Routing Transfer Cache** is carried forward from one snapshot to the next. A cached value is
  reused if the paths it is derived from did not change. After a change of the closed facilities,
  the profiles and the warmup entries get the values prepared with the change, and the other changed
  values are dropped and created again on the next request. After other changes, the value is stale,
  and the next request re-costs only the transfers from the changed stops. A patch is used as long
  as at most 5% of the stops changed. Above that, the value is created from scratch.

**What is not implemented yet.** A new stop used by a realtime update gets no transfers at runtime.
`RegularTransferRealtimeUpdater` defines this use case, and has no implementation. An implementation
is expected to run the same profile search as the graph build for the affected stops, and to write
the result with `replaceTransfersFrom` in a transaction. The alternatives only cover the subsets of
the ids of the best path: a closed facility that is only on an alternative path, for example the
twin of a closed elevator, has no further alternative.

With `ConsiderPatternsForDirectTransfers` (on by default), the street search of a profile keeps only
the closest stop of each pattern, and the transfers to the other stops of the pattern are dropped.
With alternative paths, fewer transfers are dropped, so two patterns stay connected when facilities
are closed, if there is a way without them: the transfers to the stops of a pattern up to the first
one reached without a closable facility are kept. This relies on closing a facility only removing
paths. The street search drops a path that costs less but exceeds the max duration, so a closed
facility can make a stop reachable that was not reached before. On the Hamburg data with 40
elevators closed, a new search finds up to about 40 transfers that are not stored, all long walks
close to the max duration.

## Constrained Transfers

TODO: We are moving these here later - currently in the application module.
