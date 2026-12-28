package org.opentripplanner.standalone.config.buildconfig;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.opentripplanner.standalone.config.framework.json.JsonSupport.newNodeAdapterForTest;

import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.opentripplanner.core.model.basic.Cost;
import org.opentripplanner.core.model.basic.Ratio;
import org.opentripplanner.core.model.basic.Reluctance;
import org.opentripplanner.core.model.basic.Speed;
import org.opentripplanner.framework.application.OtpAppException;
import org.opentripplanner.routing.api.request.RouteRequest;
import org.opentripplanner.transfer.streetadapter.RegularTransferPreferencesMapper;
import org.opentripplanner.transit.transfer.regular.api.maxduration.BicycleMaxDurations;
import org.opentripplanner.transit.transfer.regular.api.maxduration.CarMaxDuration;
import org.opentripplanner.transit.transfer.regular.api.parameters.TransferParameters;
import org.opentripplanner.transit.transfer.regular.api.parameters.TransferProfile;
import org.opentripplanner.transit.transfer.regular.api.parameters.TransferProfileType;
import org.opentripplanner.transit.transfer.regular.api.preferences.BicyclePreferences;
import org.opentripplanner.transit.transfer.regular.api.preferences.BicycleWalk;
import org.opentripplanner.transit.transfer.regular.api.preferences.CarPreferences;
import org.opentripplanner.transit.transfer.regular.api.preferences.TimeSlopeSafetyTrianglePreference;
import org.opentripplanner.transit.transfer.regular.api.preferences.WalkPreferences;
import org.opentripplanner.transit.transfer.regular.api.preferences.WheelchairPreferences;

class TransferProfilesConfigMapperTest {

  @Test
  void elevatorAlternativesAreOffByDefault() {
    assertFalse(map("{}").pathAlternatives());
  }

  @Test
  void elevatorAlternativesAreOnIfConfigured() {
    var parameters = map("{ \"transfers\": { \"elevatorAlternatives\": true } }");
    assertTrue(parameters.pathAlternatives());
  }

  @Test
  void aSingleDefaultWalkProfileIsUsedWithoutConfiguration() {
    var subject = map("{}");

    assertThat(subject.profiles()).hasSize(1);
    var walk = subject.profiles().getFirst();
    assertEquals("walk", walk.id());
    assertNull(walk.userPreferences());
    assertEquals(RouteRequest.defaultValue(), walk.routingRequest());
  }

  @Test
  void aWalkBlockWithoutProfilesUsesTheDefaultProfile() {
    var subject = map("{ transfers: { walk: { maxDuration: '30m' } } }");

    assertThat(subject.profiles()).hasSize(1);
    assertEquals("walk", subject.profiles().getFirst().id());
  }

  @Test
  void mapsTheIdAndTheUserPreferencesOfAWalkProfile() {
    var subject = map(
      """
      {
        transfers: {
          walk: { maxDuration: '30m',
            profiles: [{
              id: "slow walk",
              userPreferences: { speed: 1.1, reluctance: 3.0 }
            }]
          }
        }
      }
      """
    );

    assertThat(subject.profiles()).hasSize(1);
    var profile = subject.profiles().getFirst();
    assertEquals("slow walk", profile.id());
    assertEquals(
      WalkPreferences.of()
        .withSpeed(Speed.ofMetersPerSecond(1.1))
        .withReluctance(Reluctance.of(3.0))
        .build(),
      profile.userPreferences()
    );
  }

  @Test
  void aProfileMayHaveNoUserPreferences() {
    var subject = map(
      "{ transfers: { walk: { maxDuration: '30m', profiles: [{ id: 'walk' }] } } }"
    );

    assertNull(subject.profiles().getFirst().userPreferences());
  }

  @Test
  void theWalkSectionSetsTheStairsAndEscalatorOfTheRequest() {
    var subject = map(
      """
      {
        transfers: {
          walk: {
            stairsReluctance: 3.0,
            stairsTimeFactor: 2.0,
            escalator: { speed: 0.5, reluctance: 1.5 }
          }
        }
      }
      """
    );

    var request = subject.profiles().getFirst().routingRequest();
    var walk = request.preferences().walk();
    assertEquals(3.0, walk.stairsReluctance());
    assertEquals(2.0, walk.stairsTimeFactor());
    assertEquals(0.5, walk.escalator().speed());
    assertEquals(1.5, walk.escalator().reluctance());
    assertFalse(request.journey().wheelchair());
  }

  @Test
  void theWheelchairSectionSetsTheWheelchairPreferencesOfTheRequest() {
    var subject = map(
      """
      {
        transfers: {
          wheelchair: {
            stop: { unknownCost: 100, inaccessibleCost: 1000 },
            elevator: { onlyConsiderAccessible: true },
            inaccessibleStreetReluctance: 10.0,
            maxSlope: 0.1,
            slopeExceededReluctance: 2.0,
            stairsReluctance: 50.0
          }
        }
      }
      """
    );

    var wheelchair = subject.profiles().getFirst().routingRequest().preferences().wheelchair();
    assertFalse(wheelchair.stop().onlyConsiderAccessible());
    assertEquals(100, wheelchair.stop().unknownCost());
    assertEquals(1000, wheelchair.stop().inaccessibleCost());
    assertTrue(wheelchair.elevator().onlyConsiderAccessible());
    assertEquals(10.0, wheelchair.inaccessibleStreetReluctance());
    assertEquals(0.1, wheelchair.maxSlope());
    assertEquals(2.0, wheelchair.slopeExceededReluctance());
    assertEquals(50.0, wheelchair.stairsReluctance());
  }

  @Test
  void theWheelchairStopsAreStrictByDefault() {
    var subject = map("{ transfers: { wheelchair: {} } }");

    var wheelchair = subject.profiles().getFirst().routingRequest().preferences().wheelchair();
    assertTrue(wheelchair.stop().onlyConsiderAccessible());
  }

  @Test
  void theBicycleSectionSetsTheWalkingWithTheBicycleOfTheRequest() {
    var subject = map(
      """
      {
        transfers: {
          bicycle: {
            walking: { stairsReluctance: 4.0, mountDismountCost: 5, mountDismountTime: "10s" }
          }
        }
      }
      """
    );

    var walking = subject.profiles().getFirst().routingRequest().preferences().bike().walking();
    assertEquals(4.0, walking.stairsReluctance());
    assertEquals(5, walking.mountDismountCost().toSeconds());
    assertEquals(Duration.ofSeconds(10), walking.mountDismountTime());
  }

  @Test
  void theCarSectionHasNoRequestParameters() {
    var subject = map("{ transfers: { car: {} } }");

    assertEquals(
      RouteRequest.defaultValue().preferences().car(),
      subject.profiles().getFirst().routingRequest().preferences().car()
    );
  }

  @Test
  void allTheProfilesOfATypeShareTheRequestOfTheTypeSection() {
    var subject = map(
      """
      {
        transfers: {
          walk: {
            stairsReluctance: 3.0,
            profiles: [
              { id: "walk", userPreferences: { speed: 1.1 } },
              { id: "slow", userPreferences: { reluctance: 5.0 } }
            ]
          }
        }
      }
      """
    );

    for (var id : List.of("walk", "slow")) {
      var request = profile(subject, id).routingRequest();
      assertEquals(3.0, request.preferences().walk().stairsReluctance());
    }
  }

  @Test
  void keepsTheProfilesInTheDeclaredOrder() {
    var subject = map(
      """
      {
        transfers: {
          walk: { maxDuration: '30m',
            profiles: [
              { id: "b", userPreferences: { reluctance: 3.0 } },
              { id: "a", userPreferences: { reluctance: 5.0 } }
            ]
          }
        }
      }
      """
    );

    assertThat(
      subject
        .profiles()
        .stream()
        .map(p -> p.id())
    )
      .containsExactly("b", "a")
      .inOrder();
  }

  @Test
  void aProfileWithoutAnIdIsRejected() {
    var root = newNodeAdapterForTest(
      "{ transfers: { walk: { maxDuration: '30m', profiles: [{ userPreferences: { reluctance: 3.0 } }] } } }"
    );

    assertThrows(OtpAppException.class, () -> TransferProfilesConfigMapper.map(root));
  }

  @Test
  void profilesWithTheSameIdAreRejected() {
    var root = newNodeAdapterForTest(
      """
      {
        transfers: {
          walk: { maxDuration: '30m',
            profiles: [
              { id: "walk", userPreferences: { reluctance: 3.0 } },
              { id: "walk", userPreferences: { reluctance: 5.0 } }
            ]
          }
        }
      }
      """
    );

    var ex = assertThrows(OtpAppException.class, () -> TransferProfilesConfigMapper.map(root));
    assertThat(ex.getMessage()).contains("walk");
  }

  @Test
  void profilesWithEqualUserPreferencesAreRejectedAndNamed() {
    // The first profile gets the preferences of the default request, the second sets the same
    var root = newNodeAdapterForTest(
      """
      {
        transfers: {
          walk: { maxDuration: '30m',
            profiles: [
              { id: "a" },
              { id: "b", userPreferences: { speed: 1.35, reluctance: 2.0 } }
            ]
          }
        }
      }
      """
    );

    var ex = assertThrows(OtpAppException.class, () -> TransferProfilesConfigMapper.map(root));
    assertThat(ex.getMessage()).contains("'a'");
    assertThat(ex.getMessage()).contains("'b'");
  }

  @Test
  void theProfilesAreMappedInTheDeclaredOrderAndUnsetValuesAreTheValuesOfTheRequest() {
    var subject = map(
      """
      {
        transfers: {
          walk: { maxDuration: '30m',
            profiles: [
              { id: "slow", userPreferences: { reluctance: 5.0 } },
              { id: "walk", userPreferences: { speed: 1.1, reluctance: 3.0 } }
            ]
          }
        }
      }
      """
    );

    assertThat(
      subject
        .profiles()
        .stream()
        .map(p -> p.id())
    )
      .containsExactly("slow", "walk")
      .inOrder();
    var request = (WalkPreferences) new RegularTransferPreferencesMapper().toUserPreferences(
      TransferProfileType.WALK,
      RouteRequest.defaultValue()
    );
    var slow = (WalkPreferences) profile(subject, "slow").userPreferences();
    assertEquals(request.speed(), slow.speed());
    assertEquals(Reluctance.of(5.0), slow.reluctance());
  }

  @Test
  void twoProfilesWithoutPreferencesOfTheirOwnAreDuplicates() {
    var root = newNodeAdapterForTest(
      """
      {
        transfers: {
          walk: { maxDuration: '30m', profiles: [{ id: "walk" }, { id: "copy" }] }
        }
      }
      """
    );

    var ex = assertThrows(OtpAppException.class, () -> TransferProfilesConfigMapper.map(root));
    assertThat(ex.getMessage()).contains("'walk'");
    assertThat(ex.getMessage()).contains("'copy'");
  }

  @Test
  void aProfileWithoutAReuseLimitHasNone() {
    var subject = map("{ transfers: { walk: { profiles: [{ id: 'walk' }] } } }");

    // The limit is the default, see TransferProfileState
    assertNull(subject.profiles().getFirst().reuseLimit());
  }

  @Test
  void mapsTheReuseLimitOfAProfile() {
    var subject = map(
      """
      {
        transfers: {
          walk: { profiles: [
            { id: "walk" },
            { id: "child", reuseLimit: "10s + 0.01 x", userPreferences: { reluctance: 3.0 } }
          ] }
        }
      }
      """
    );

    var limit = profile(subject, "child").reuseLimit();
    assertEquals(Cost.costOfSeconds(10), limit.constant());
    assertEquals(0.01, limit.coefficient());
    assertNull(profile(subject, "walk").reuseLimit());
  }

  @Test
  void theReuseLimitHasTheConstantFirst() {
    var root = newNodeAdapterForTest(
      "{ transfers: { walk: { profiles: [{ id: 'walk', reuseLimit: '0.01x + 10s' }] } } }"
    );

    var ex = assertThrows(OtpAppException.class, () -> TransferProfilesConfigMapper.map(root));
    assertThat(ex.getMessage()).contains("walk");
  }

  @Test
  void mapsAWarmupEntryWithTheDefaultsForTheValuesThatAreNotSet() {
    var subject = map(
      """
      {
        transfers: {
          walk: { maxDuration: '30m',
            profiles: [{ id: "walk", userPreferences: { speed: 1.1, reluctance: 3.0 } }],
            warmup: [{ id: "avoid", userPreferences: { reluctance: 9.0 } }]
          }
        }
      }
      """
    );

    assertThat(subject.warmup()).hasSize(1);
    var entry = subject.warmup().getFirst();
    assertEquals("avoid", entry.id());
    assertEquals(9.0, entry.userPreferences().reluctance().value());
    // Not set on the entry, so the default, and not the one of the profile
    assertEquals(
      WalkPreferences.DEFAULT.speed(),
      ((WalkPreferences) entry.userPreferences()).speed()
    );
  }

  @Test
  void aBicycleWarmupEntryHasTheDefaultsForTheValuesThatAreNotSet() {
    var subject = map(
      """
      {
        transfers: {
          bicycle: { maxDuration: '30m',
            profiles: [
              { id: "bicycle", userPreferences: { speed: 6.0, optimize: { time: 1.0 }, walk: { speed: 1.0 } } }
            ],
            warmup: [{ id: "fast", userPreferences: { speed: 8.0 } }]
          }
        }
      }
      """
    );

    var entry = (BicyclePreferences) subject.warmup().getFirst().userPreferences();
    assertEquals(Speed.ofMetersPerSecond(8.0), entry.speed());
    // Not set on the entry, so the defaults, and not the values of the profile
    assertEquals(BicyclePreferences.DEFAULT.optimize(), entry.optimize());
    assertEquals(BicyclePreferences.DEFAULT.walk(), entry.walk());
  }

  @Test
  void aWarmupEntryCanBeConfiguredWithTheDefaultProfile() {
    var subject = map(
      """
      {
        transfers: {
          walk: { maxDuration: '30m', warmup: [{ id: "avoid", userPreferences: { reluctance: 9.0 } }] }
        }
      }
      """
    );

    assertThat(subject.warmup()).hasSize(1);
    assertEquals("walk", subject.profiles().getFirst().id());
  }

  @Test
  void thereAreNoWarmupEntriesByDefault() {
    assertThat(map("{}").warmup()).isEmpty();
  }

  @Test
  void aWarmupEntryNeedsAnId() {
    var root = newNodeAdapterForTest(
      "{ transfers: { walk: { maxDuration: '30m', warmup: [{ userPreferences: { reluctance: 9.0 } }] } } }"
    );

    assertThrows(OtpAppException.class, () -> TransferProfilesConfigMapper.map(root));
  }

  @Test
  void aWarmupEntryNeedsUserPreferences() {
    var root = newNodeAdapterForTest(
      "{ transfers: { walk: { maxDuration: '30m', warmup: [{ id: 'a' }] } } }"
    );

    var ex = assertThrows(OtpAppException.class, () -> TransferProfilesConfigMapper.map(root));
    assertThat(ex.getMessage()).contains("'a'");
    assertThat(ex.getMessage()).contains("userPreferences");
  }

  @Test
  void aWarmupIdMustBeUniqueAmongTheProfilesAndTheWarmupEntries() {
    var root = newNodeAdapterForTest(
      """
      {
        transfers: {
          walk: { maxDuration: '30m',
            profiles: [{ id: "walk" }],
            warmup: [{ id: "walk", userPreferences: { reluctance: 9.0 } }]
          }
        }
      }
      """
    );

    var ex = assertThrows(OtpAppException.class, () -> TransferProfilesConfigMapper.map(root));
    assertThat(ex.getMessage()).contains("walk");
  }

  @Test
  void aWarmupEntryWithTheUserPreferencesOfAProfileIsRejectedAndNamed() {
    var root = newNodeAdapterForTest(
      """
      {
        transfers: {
          walk: { maxDuration: '30m',
            profiles: [{ id: "walk", userPreferences: { reluctance: 3.0 } }],
            warmup: [{ id: "copy", userPreferences: { reluctance: 3.0 } }]
          }
        }
      }
      """
    );

    var ex = assertThrows(OtpAppException.class, () -> TransferProfilesConfigMapper.map(root));
    assertThat(ex.getMessage()).contains("'walk'");
    assertThat(ex.getMessage()).contains("'copy'");
  }

  @Test
  void theDefaultMaxDurationIsThirtyMinutes() {
    assertEquals(Duration.ofMinutes(30), maxDuration(map("{}")));
  }

  @Test
  void anEmptyBlockOfATypeCreatesAProfileWithTheNameOfTheType() {
    var subject = map("{ transfers: { wheelchair: {} } }");

    assertThat(profileIds(subject)).containsExactly("wheelchair");
    assertEquals(TransferProfileType.WHEELCHAIR, subject.profiles().getFirst().type());
    assertEquals(
      TransferParameters.DEFAULT_MAX_DURATION,
      subject.maxDurations(TransferProfileType.WHEELCHAIR).longestDuration()
    );
  }

  @Test
  void aBlockWithOnlyAMaxDurationCreatesAProfileWithTheNameOfTheType() {
    var subject = map("{ transfers: { wheelchair: { maxDuration: '20m' } } }");

    assertThat(profileIds(subject)).containsExactly("wheelchair");
    assertEquals(
      Duration.ofMinutes(20),
      subject.maxDurations(TransferProfileType.WHEELCHAIR).longestDuration()
    );
  }

  @Test
  void everyTypeWithABlockGetsAProfileAndTheOthersDoNot() {
    var subject = map("{ transfers: { walk: {}, car: {} } }");

    assertThat(profileIds(subject)).containsExactly("walk", "car");
  }

  @Test
  void aTypeWithProfilesDoesNotGetAnImplicitProfile() {
    var subject = map("{ transfers: { walk: { profiles: [{ id: 'my-walk' }] }, car: {} } }");

    assertThat(profileIds(subject)).containsExactly("my-walk", "car");
  }

  @Test
  void aTransfersSectionWithOnlyFlexOrViaGetsOnlyTheDefaultWalkProfile() {
    for (var json : List.of(
      "{ transfers: { flex: { maxDuration: '10m' } } }",
      "{ transfers: { via: { maxDuration: '10m' } } }",
      "{ transfers: { flex: { maxDuration: '10m' }, via: { maxDuration: '10m' } } }"
    )) {
      assertThat(profileIds(map(json))).containsExactly("walk");
    }
  }

  @Test
  void theFlexAndViaBlocksDoNotCreateAProfile() {
    var subject = map("{ transfers: { flex: { maxDuration: '10m' } } }");

    assertThat(profileIds(subject)).containsExactly("walk");
  }

  @Test
  void theMaxDurationOfATypeWithProfilesDefaultsToTheDefaultMaxDuration() {
    var subject = map("{ transfers: { wheelchair: { profiles: [{ id: 'wheelchair' }] } } }");

    assertEquals(
      TransferParameters.DEFAULT_MAX_DURATION,
      subject.maxDurations(TransferProfileType.WHEELCHAIR).longestDuration()
    );
  }

  @Test
  void theMaxDurationOfEveryTypeHasADefault() {
    var subject = map("{ transfers: { walk: { maxDuration: '45m' } } }");

    for (var type : TransferProfileType.values()) {
      var expected =
        type == TransferProfileType.WALK
          ? Duration.ofMinutes(45)
          : TransferParameters.DEFAULT_MAX_DURATION;
      assertEquals(expected, subject.maxDurations(type).longestDuration());
    }
  }

  @Test
  void theMaxDurationOfATypeIsUsedByTheImplicitWalkProfile() {
    var subject = map("{ transfers: { walk: { maxDuration: '45m' } } }");

    assertEquals(Duration.ofMinutes(45), maxDuration(subject));
  }

  @Test
  void theDefaultMaxDurationParameterIsNotSupported() {
    var subject = map("{ transfers: { defaultMaxDuration: '20m' } }");

    assertEquals(Duration.ofMinutes(30), maxDuration(subject));
  }

  @Test
  void theMaxDurationsAreSharedByAllProfilesOfTheType() {
    var subject = map(
      """
      {
        transfers: {
          walk: {
            maxDuration: '10m',
            profiles: [
              { id: "a", userPreferences: { reluctance: 3.0 } },
              { id: "b", userPreferences: { reluctance: 5.0 } }
            ]
          }
        }
      }
      """
    );

    assertThat(subject.profiles()).hasSize(2);
    assertEquals(Duration.ofMinutes(10), maxDuration(subject));
  }

  @Test
  void theMaxDurationIsSetForEachTypeAndNotInheritedFromAnotherType() {
    var subject = map(
      """
      {
        transfers: {
          walk: { maxDuration: '45m', profiles: [{ id: "walk" }] },
          bicycle: { maxDuration: '20m', profiles: [{ id: "bicycle" }] }
        }
      }
      """
    );

    assertEquals(
      Duration.ofMinutes(45),
      subject.maxDurations(TransferProfileType.WALK).longestDuration()
    );
    assertEquals(
      Duration.ofMinutes(20),
      subject.maxDurations(TransferProfileType.BICYCLE).longestDuration()
    );
  }

  @Test
  void aBicycleHasLimitsForAllStopsBicycleStopsAndCarStops() {
    var subject = map(
      """
      {
        transfers: {
          bicycle: {
            profiles: [{ id: "bicycle" }],
            maxDurationAllowAllModes: '20m',
            maxDuration: '40m',
            maxDurationAllowsCar: '60m'
          }
        }
      }
      """
    );

    assertEquals(
      new BicycleMaxDurations(
        Duration.ofMinutes(20),
        Duration.ofMinutes(40),
        Duration.ofMinutes(60)
      ),
      subject.maxDurations(TransferProfileType.BICYCLE)
    );
  }

  @Test
  void aBicycleWithoutTheAllStopsLimitHasTransfersBetweenAllowedStopsOnly() {
    var subject = map(
      """
      {
        transfers: {
          bicycle: { profiles: [{ id: "bicycle" }], maxDurationAllowsCar: '3h' }
        }
      }
      """
    );

    assertEquals(
      new BicycleMaxDurations(null, null, Duration.ofHours(3)),
      subject.maxDurations(TransferProfileType.BICYCLE)
    );
  }

  @Test
  void theBicycleLimitsOfAllowedStopsMustBeLongerThanTheLimitForAllStops() {
    for (var parameter : List.of("maxDuration", "maxDurationAllowsCar")) {
      var root = newNodeAdapterForTest(
        "{ transfers: { bicycle: { maxDuration: '30m', profiles: [{ id: 'b' }], maxDurationAllowAllModes: '20m', " +
          parameter +
          ": '20m' } } }"
      );

      var ex = assertThrows(OtpAppException.class, () -> TransferProfilesConfigMapper.map(root));
      assertThat(ex.getMessage()).contains(parameter);
    }
  }

  @Test
  void theBicycleLimitsOfAllowedStopsAreIndependent() {
    var subject = map(
      """
      {
        transfers: {
          bicycle: {
            profiles: [{ id: "bicycle" }],
            maxDurationAllowAllModes: '10m',
            maxDuration: '60m',
            maxDurationAllowsCar: '30m'
          }
        }
      }
      """
    );

    assertEquals(
      new BicycleMaxDurations(
        Duration.ofMinutes(10),
        Duration.ofMinutes(60),
        Duration.ofMinutes(30)
      ),
      subject.maxDurations(TransferProfileType.BICYCLE)
    );
  }

  @Test
  void theBicycleOnlyLimitsAreNotSupportedForOtherTypes() {
    for (var parameter : List.of("maxDurationAllowAllModes", "maxDurationAllowsCar")) {
      for (var type : List.of("walk", "wheelchair", "car")) {
        var root = newNodeAdapterForTest(
          "{ transfers: { " + type + ": { " + parameter + ": '40m' } } }"
        );

        var ex = assertThrows(OtpAppException.class, () -> TransferProfilesConfigMapper.map(root));
        assertThat(ex.getMessage()).contains(parameter);
        assertThat(ex.getMessage()).contains(type);
      }
    }
  }

  @Test
  void theOldMaxDurationsListIsNotUsed() {
    var subject = map("{ transfers: { walk: { maxDurations: [{ maxDuration: '45m' }] } } }");

    assertEquals(Duration.ofMinutes(30), maxDuration(subject));
  }

  @Test
  void aCarHasTransfersBetweenStopsThatAllowCarsOnly() {
    var subject = map(
      "{ transfers: { car: { maxDuration: '30m', profiles: [{ id: 'car' }], maxDuration: '3h' } } }"
    );

    assertEquals(
      new CarMaxDuration(Duration.ofHours(3)),
      subject.maxDurations(TransferProfileType.CAR)
    );
  }

  @Test
  void mapsAWheelchairProfile() {
    var subject = map(
      """
      {
        transfers: {
          walk: { maxDuration: '30m', profiles: [{ id: "walk" }] },
          wheelchair: { maxDuration: '30m',
            profiles: [{
              id: "wheelchair",
              userPreferences: { speed: 0.9, reluctance: 4.0 }
            }],
            maxDuration: "45m"
          }
        }
      }
      """
    );

    assertThat(subject.profiles()).hasSize(2);
    var wheelchair = profile(subject, "wheelchair");
    assertEquals(TransferProfileType.WHEELCHAIR, wheelchair.type());
    assertEquals(
      WheelchairPreferences.of()
        .withSpeed(Speed.ofMetersPerSecond(0.9))
        .withReluctance(Reluctance.of(4.0))
        .build(),
      wheelchair.userPreferences()
    );
    assertEquals(
      Duration.ofMinutes(45),
      subject.maxDurations(TransferProfileType.WHEELCHAIR).longestDuration()
    );
    assertEquals(
      Duration.ofMinutes(30),
      subject.maxDurations(TransferProfileType.WALK).longestDuration()
    );
  }

  @Test
  void aWheelchairProfileTakesTheValuesOfTheRequestThatAreNotSet() {
    var subject = map(
      """
      {
        transfers: {
          walk: { maxDuration: '30m',
            profiles: [{
              id: "walk",
              userPreferences: { speed: 1.1, reluctance: 3.0 }
            }]
          },
          wheelchair: { maxDuration: '30m',
            profiles: [{
              id: "wheelchair",
              userPreferences: { reluctance: 5.0 }
            }]
          }
        }
      }
      """
    );

    var wheelchair = (WheelchairPreferences) profile(subject, "wheelchair").userPreferences();
    var request = new RegularTransferPreferencesMapper().toUserPreferences(
      TransferProfileType.WHEELCHAIR,
      RouteRequest.defaultValue()
    );
    assertEquals(((WheelchairPreferences) request).speed(), wheelchair.speed());
    assertEquals(Reluctance.of(5.0), wheelchair.reluctance());
  }

  @Test
  void noDefaultProfileIsAddedIfOnlyAWheelchairProfileIsConfigured() {
    var subject = map(
      "{ transfers: { wheelchair: { maxDuration: '30m', profiles: [{ id: \"wheelchair\" }] } } }"
    );

    assertThat(subject.profiles()).hasSize(1);
    assertEquals(TransferProfileType.WHEELCHAIR, subject.profiles().getFirst().type());
  }

  @Test
  void mapsABicycleProfile() {
    var subject = map(
      """
      {
        transfers: {
          walk: { maxDuration: '30m', profiles: [{ id: "walk" }] },
          bicycle: { maxDuration: '30m',
            profiles: [{
              id: "bicycle",
              userPreferences: { speed: 6.0, reluctance: 3.0 }
            }],
            maxDuration: "20m"
          }
        }
      }
      """
    );

    var bicycle = profile(subject, "bicycle");
    assertEquals(TransferProfileType.BICYCLE, bicycle.type());
    assertEquals(
      BicyclePreferences.of()
        .withSpeed(Speed.ofMetersPerSecond(6.0))
        .withReluctance(Reluctance.of(3.0))
        .build(),
      bicycle.userPreferences()
    );
    assertEquals(
      Duration.ofMinutes(20),
      subject.maxDurations(TransferProfileType.BICYCLE).longestDuration()
    );
  }

  @Test
  void aBicycleProfileTakesTheValuesOfTheRequestThatAreNotSet() {
    var subject = map(
      """
      {
        transfers: {
          walk: { maxDuration: '30m',
            profiles: [{
              id: "walk",
              userPreferences: { speed: 1.1, reluctance: 3.0 }
            }]
          },
          bicycle: { maxDuration: '30m',
            profiles: [{
              id: "bicycle",
              userPreferences: { speed: 5.5 }
            }]
          }
        }
      }
      """
    );

    var bicycle = (BicyclePreferences) profile(subject, "bicycle").userPreferences();
    var request = new RegularTransferPreferencesMapper().toUserPreferences(
      TransferProfileType.BICYCLE,
      RouteRequest.defaultValue()
    );
    assertEquals(Speed.ofMetersPerSecond(5.5), bicycle.speed());
    assertEquals(request.reluctance(), bicycle.reluctance());
  }

  @Test
  void eachProfileOfATypeTakesTheValuesOfTheRequestThatAreNotSet() {
    var subject = map(
      """
      {
        transfers: {
          bicycle: { maxDuration: '30m',
            profiles: [
              { id: "first", userPreferences: { speed: 6.0 } },
              { id: "second", userPreferences: { reluctance: 7.0 } }
            ]
          }
        }
      }
      """
    );

    var first = (BicyclePreferences) profile(subject, "first").userPreferences();
    var second = (BicyclePreferences) profile(subject, "second").userPreferences();
    var request = (BicyclePreferences) new RegularTransferPreferencesMapper().toUserPreferences(
      TransferProfileType.BICYCLE,
      RouteRequest.defaultValue()
    );
    assertEquals(Speed.ofMetersPerSecond(6.0), first.speed());
    assertEquals(request.reluctance(), first.reluctance());
    // Not inherited from the first profile
    assertEquals(request.speed(), second.speed());
    assertEquals(Reluctance.of(7.0), second.reluctance());
  }

  @Test
  void mapsACarProfileWithoutSpeedAndStairs() {
    var subject = map(
      """
      {
        transfers: {
          walk: { maxDuration: '30m', profiles: [{ id: "walk" }] },
          car: { maxDuration: '30m',
            profiles: [{ id: "car", userPreferences: { reluctance: 3.0 } }],
            maxDuration: "3h"
          }
        }
      }
      """
    );

    var car = profile(subject, "car");
    assertEquals(TransferProfileType.CAR, car.type());
    assertEquals(
      CarPreferences.of().withReluctance(Reluctance.of(3.0)).build(),
      car.userPreferences()
    );
    assertEquals(
      Duration.ofHours(3),
      subject.maxDurations(TransferProfileType.CAR).longestDuration()
    );
  }

  @Test
  void theWalkingWithTheBicycleIsSetWithTheWalkSpeedAndReluctance() {
    var subject = map(
      """
      {
        transfers: {
          bicycle: {
            maxDuration: '30m',
            profiles: [
              { id: "root", userPreferences: { walk: { speed: 1.0 } } },
              { id: "child", userPreferences: { walk: { reluctance: 8.0 } } }
            ]
          }
        }
      }
      """
    );

    var root = (BicyclePreferences) profile(subject, "root").userPreferences();
    var child = (BicyclePreferences) profile(subject, "child").userPreferences();
    assertEquals(Speed.ofMetersPerSecond(1.0), root.walk().speed());
    assertEquals(BicyclePreferences.DEFAULT.walk().reluctance(), root.walk().reluctance());
    // The speed is not set on the child, so it is not the one of the root
    assertEquals(
      BicycleWalk.of(BicyclePreferences.DEFAULT.walk().speed(), Reluctance.of(8.0)),
      child.walk()
    );
  }

  @Test
  void theSafetyFactorOfAWalkProfileIsSet() {
    var subject = map(
      """
      {
        transfers: {
          walk: {
            maxDuration: '30m',
            profiles: [
              { id: "walk", userPreferences: { safetyFactor: 0.5 } },
              { id: "child", userPreferences: { reluctance: 3.0 } }
            ]
          }
        }
      }
      """
    );

    var walk = (WalkPreferences) profile(subject, "walk").userPreferences();
    var child = (WalkPreferences) profile(subject, "child").userPreferences();
    assertEquals(Ratio.of(0.5).normalize(), walk.safetyFactor());
    // Not set on the child, so not the one of the first profile
    assertEquals(WalkPreferences.DEFAULT.safetyFactor(), child.safetyFactor());
  }

  @Test
  void aSafetyFactorOutsideTheRangeIsRejected() {
    var root = newNodeAdapterForTest(
      """
      {
        transfers: {
          walk: {
            maxDuration: '30m',
            profiles: [{ id: "walk", userPreferences: { safetyFactor: 1.5 } }]
          }
        }
      }
      """
    );

    var ex = assertThrows(OtpAppException.class, () -> TransferProfilesConfigMapper.map(root));
    assertThat(ex.getMessage()).contains("safetyFactor");
  }

  @Test
  void theOptimizationOfABicycleIsSetWithTheTimeTheSlopeAndTheSafety() {
    var subject = map(
      """
      {
        transfers: {
          bicycle: {
            maxDuration: '30m',
            profiles: [
              { id: "time", userPreferences: { optimize: { time: 0.1 } } },
              { id: "mix", userPreferences: { optimize: { time: 2.0, slope: 3.0, safety: 5.0 } } },
              { id: "unset", userPreferences: { reluctance: 3.0 } },
              { id: "reset", userPreferences: { optimize: { slope: 1.0 } } }
            ]
          }
        }
      }
      """
    );

    assertEquals(TimeSlopeSafetyTrianglePreference.of(1.0, 0.0, 0.0), optimize(subject, "time"));
    assertEquals(TimeSlopeSafetyTrianglePreference.of(0.2, 0.3, 0.5), optimize(subject, "mix"));
    // The one of the request when it is not set, the values that are not set are 0.0 when it is set
    assertEquals(BicyclePreferences.DEFAULT.optimize(), optimize(subject, "unset"));
    assertEquals(TimeSlopeSafetyTrianglePreference.of(0.0, 1.0, 0.0), optimize(subject, "reset"));
  }

  @Test
  void theOptimizationOfARootIsTheOptimizationOfTheRequestIfNotSet() {
    var subject = map(
      "{ transfers: { bicycle: { maxDuration: '30m', profiles: [{ id: 'b', userPreferences: { speed: 6.0 } }] } } }"
    );

    assertEquals(TimeSlopeSafetyTrianglePreference.of(0.0, 0.0, 1.0), optimize(subject, "b"));
  }

  @Test
  void anOptimizationWithoutAnyValueIsRejected() {
    var root = newNodeAdapterForTest(
      """
      {
        transfers: {
          bicycle: {
            maxDuration: '30m',
            profiles: [{ id: "b", userPreferences: { optimize: {} } }]
          }
        }
      }
      """
    );

    var ex = assertThrows(OtpAppException.class, () -> TransferProfilesConfigMapper.map(root));
    assertThat(ex.getMessage()).contains("optimize");
  }

  @Test
  void anOptimizationWithANegativeValueIsRejected() {
    var root = newNodeAdapterForTest(
      """
      {
        transfers: {
          bicycle: {
            maxDuration: '30m',
            profiles: [{ id: "b", userPreferences: { optimize: { time: -1.0 } } }]
          }
        }
      }
      """
    );

    var ex = assertThrows(OtpAppException.class, () -> TransferProfilesConfigMapper.map(root));
    assertThat(ex.getMessage()).contains("optimize");
  }

  private static TimeSlopeSafetyTrianglePreference optimize(
    TransferParameters<RouteRequest> parameters,
    String id
  ) {
    return ((BicyclePreferences) profile(parameters, id).userPreferences()).optimize();
  }

  private static TransferParameters<RouteRequest> map(String json) {
    return TransferProfilesConfigMapper.map(newNodeAdapterForTest(json));
  }

  private static Duration maxDuration(TransferParameters<RouteRequest> parameters) {
    return parameters.maxDurations(TransferProfileType.WALK).longestDuration();
  }

  private static List<String> profileIds(TransferParameters<RouteRequest> parameters) {
    return parameters.profiles().stream().map(TransferProfile::id).toList();
  }

  private static TransferProfile<RouteRequest> profile(
    TransferParameters<RouteRequest> parameters,
    String id
  ) {
    return parameters
      .profiles()
      .stream()
      .filter(p -> p.id().equals(id))
      .findFirst()
      .orElseThrow();
  }
}
