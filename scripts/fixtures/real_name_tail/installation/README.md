# Group-tail installation integration fixture

This fixture executes the genuine group-tail, member-title and profile-extension installers through
`RuntimeFeatures.register`, `FeatureRegistry.apply` and `RuntimeServices`. It is separate from the
row-only runner because the two outputs provide overlapping Android boundary classes. The profile
coexistence scenarios call the installer-owned `ProfileRealNameQuery` directly through its fixed
native fallback; they do not execute provider cache/save or header UI behavior, or successful DEX
location.

No production runtime class, service, scheduler, store, owner, resource ledger or shared Hook
adapter is replaced. Doubles cover Android text/graphics and queue delivery, the API102 native
installation boundary, and exact native-3180 kernel/storage/query classes. A real `HostDirectory`
is supplied through the real HostCapabilities factory/lease path.

## Assembly and accounting

- `RealTailInstallationHarness(Application)` constructs the complete production catalog/schema,
  real services and registry, then calls the actual registration route. The feature-ID constructor
  remains available for targeted scenarios; it is not used to replace the main registration map.
- `Api102Driver` records physical Hook targets, rejects duplicate installs, supports fault injection
  and captured late delivery, and counts native calls without imposing an artificial one-call guard.
- Android main/worker identity and monotonic time are explicit boundaries. Production KeyedCallbacks
  still owns cancellation, invalidation, capacity and cleanup accounting. `runReady` does not jump
  over delayed work.
- `runtimeUsage(owner)` observes real RuntimeServices ledgers. Shared physical targets and per-feature
  subscription order are read separately through `sharedSubscriptions`.
- `runtimeTasks(feature)` observes only the unified worker pool. Tail declares zero unified taskSlots;
  its separate serial lane and MAIN/CLEANUP_MAIN budgets must be probed explicitly. Successful tail
  closure checks those ledgers, the worker and active service owner as well as RuntimeServices usage.
- Final harness disposal closes the registry, delivers currently due cleanup, retries registry close
  and closes services. It does not invent completion for an unfinished worker or persistence action.

## Executed scenarios

The historical r2f pass ran a seven-assertion single-tail registration smoke, forty title/tail scenarios
(twenty rounds in each enable order), and twenty profile/tail scenarios (ten in each enable order).
The latest fresh run is `/tmp/nice-realtail-pat-final3-20261202`: 486 Java + 312 Kotlin inputs compiled
against SDK/API102, smoke 7, then 2,252 integration assertions passed. Its added Pat checks exercise the
genuine installer before-Hook plus exact target, timing/dedup helper, native result/failure identity,
room/self filters, query-off behavior and old-generation callback isolation. Cached-sender refresh remains
covered without a duplicate query. Profile/tail and title/tail matrix round counts are unchanged; this
remains a platform/native fixture, not ART or device acceptance.

The first title-first scenario also invokes the real installed AddMsg callback twice. Stored `q0.a`
content contains no sender information; the original PB prefix and the original XML `fromusername`
must independently select the correct members. Their IDs differ from later row-query IDs so a
successful cached reply cannot accidentally satisfy or suppress the row scenario.

Both consumers have fourteen physical targets together. Closing tail leaves the title's eleven;
closing title leaves the tail's five. The two chat-name targets each retain their own ordered
feature subscriptions. Title drawing spans may be recreated during composition: tests preserve
surviving title text, badge/click ranges, movement behavior and the native marker, rather than
requiring the same generated drawing-span objects. Tail suffix span identity is checked when
title alone closes. Actual editor-dialog interaction is outside this fixture.

The profile/tail matrix enables both genuine installers via the registry, with twenty rounds total:
ten per enable order. It directly obtains the already-owned `ProfileRealNameQuery` from the installed
profile generation and calls its real query method. The fixed native fallback is used; provider
cache hits/saving, header binding/display and successful DEX location are not executed. Distinct
scenes deliver independent profile callback results and tail-store values. Profile alone has two
physical targets, tail alone five and both together six in the current fresh run. The shared
before-transfer subscriptions remain in `[real_name_tail, profile_extension]` order, independently of
enable order. Both shutdown/reinstall orders preserve the survivor, and final resource ledgers,
physical Hooks and callbacks are released.

One profile-first scenario also injects a tail AddMsg installation failure. It checks that profile
stays enabled, deferred tail cleanup remains charged and later registry apply retries allow recovery.
A separate service fault runner later exercises the broader seven-scenario set.

## Validation state and reuse boundary

The current fresh run reported **7 smoke assertions** and **2,252 integration assertions**.
Job `bash-e241001b22084e4c` exited 0, with retained output in
`/tmp/nice-realtail-pat-final3-20261202`. Its command was:

```sh
NICE_REALTAIL_WORK=/tmp/nice-realtail-pat-final3-20261202 \
  python3 scripts/check_real_name_tail.py --installation
```

It freshly compiled **486 Java + 312 Kotlin inputs** against Android SDK/API102, without
`NICE_REALTAIL_SDK_CLASSES` reuse. This covers core/runtime/script-engine dependencies, not app or
Compose compilation. Production Kotlin consumers are separately recompiled against the observable
Android text/graphics boundary for JVM execution; the SDK type check does not establish device/ART
acceptance. The retained directory contains compiler/fixture output; no standalone result JSON or
disk log is asserted for this installation run.

The historical r2f run reported smoke **7** and integration **2,042**. Job
`bash-4f7f05659dfe4e9a` exited 0 at `/tmp/nice-realtail-profile-coexist-r2f`, with a fresh
486 Java + 311 Kotlin graph and the same command using that historical work directory. It predates
the cached-message refresh fix and the independent Pat Hook.

The older passing owned-7 iteration remains historical evidence: **1,577 assertions**,
`bash-b59b1a2ebbf0455b`, `/tmp/nice-realtail-installation-owned-7`. It recompiled the two check sources
against production overlays/native boundaries from owned-6 and SDK output from owned-1. It was not a
new full SDK compile. The separate earlier group-service SDK/API102 slice used 122 Java and 12 Kotlin
inputs. Owned-6 compiled and passed smoke, then exited 1 at an incorrect cross-composition title-span
identity assertion; its failed output is retained and is not a production ownership defect.

Five subsequent profile/tail attempts also compiled 486 Java + 311 Kotlin and passed smoke 7 before
exiting 1 on fixture assertions. There was no r2a attempt in this sequence:

| Retained directory suffix | Job | Fixture error corrected |
| --- | --- | --- |
| `profile-coexist-r2` | `bash-5e24fadd82d845c6` | Expected subscription order to follow enable order instead of the adapter's fixed tail/profile order |
| `profile-coexist-r2b` | `bash-c461467bcd73481e` | Expected immediate zero usage after partial failure instead of retained DeferredCleanup debt and a later apply retry |
| `profile-coexist-r2c` | `bash-0925c642c2374ec2` | Reused a response scene already completed by `populate` |
| `profile-coexist-r2d` | `bash-4e0e9d0f68864c75` | Used a successfully cached member for a request that was correctly rejected by scheduler eligibility |
| `profile-coexist-r2e` | `bash-d70241d800644a19` | Asserted tail release after disabling profile alone instead of checking the still-enabled tail's resources |

All five directories have the `/tmp/nice-realtail-` prefix. These failures were collected in the parent
session; separate disk-log paths are not known. They remain separate from the production defect below.

### Cached-message refresh production regression

After r2f, [MessageRefreshChecks](MessageRefreshChecks.kt) was added to the main entry. It first
populates a bound member's successful tail, simulates native replacement of the row text, and delivers
a successful incoming AddMsg for that cached sender. The row must regain its tail without a duplicate
query. The old production message path failed that assertion after fixture compilation and smoke
passed, exit 1:

```sh
NICE_REALTAIL_WORK=/tmp/nice-realtail-cached-refresh-old \
NICE_REALTAIL_SDK_CLASSES=/tmp/nice-realtail-profile-coexist-r2f/sdk \
  python3 scripts/check_real_name_tail.py --installation
```

The production fix reuses the existing `refresh` main-callback key after `scheduler.onMessage` when
`store.hasTail(member)` is true. It adds no Hook, thread or budget. The first fixed invocation used reused
r2f SDK output and passed smoke plus the refresh/profile/title matrices, **2,056 assertions**; it was not
a full SDK compile. The later fresh `/tmp/nice-realtail-pat-final3-20261202` run recompiles 486 Java + 312
Kotlin and passes 2,252 assertions, including that refresh and the new Pat installer path.

The Pat integration history also retains a production cleanup failure and separate fixture failures.
The fresh `/tmp/nice-realtail-pat-final2-20261202` compile passed, but its original smoke cleanup
reported `Real-name UI cleanup unavailable`. Repeated cleanup could enqueue query closure after the
cleanup lane had completed. The production query-close completion guard was fixed; current fault/close
checks and the fresh final3 run pass.

The reused-graph `/tmp/nice-realtail-pat-debug-20261202` fixture used wall-clock creation time against a
fixed test clock in its null-template case; it now supplies `created = now`. Reused-graph `debug2` and
`debug3` then exposed redundant `DIRECTORY` capability registration in scenarios whose harness setup
already registers it; those registrations were removed. The corrected reused-graph `debug4` passed
2,252 assertions, followed by the current fresh `pat-final3` compile and same passing matrix. These
three debug failures were fixture errors, separate from the production cleanup defect. All earlier
output directories are retained.

The work directory must not already exist. `NICE_REALTAIL_SDK_CLASSES` is available for fixture
iteration, and the runner prints that limitation. Separate runs against the fresh graph passed all seven
service fault scenarios (59 assertions) and real ConfigStore/archive restore (69 assertions); commands and
retained outputs are in the [evidence record](../../../../docs/evidence/real-name-tail/README.md).
The final full Android SDK/API102/Compose compile also passed: 900 unchanged inputs, 80 dependencies,
zero duplicate classes, Kotlin and Java exit 0. Its retained report is
[Final compile result](</tmp/nice-real-name-tail-compose-final-20261202/result.json>); no Gradle/APK was run.
Project aggregate and the exact chat-name/before-transfer shared-adapter checks also passed; the latter
reported 1,975 assertions.

## Unexecuted integration scenarios

The passing fixture runs do **not** establish:

1. Profile provider cache/save or header UI behavior, or successful DEX location, while tail is enabled.
2. The live native-3180 Pat caller's relationship to an AddMsg `q0` event, nor real-device delivery coverage. The exact Pat before-Hook behavior itself is tested at the Android/native fixture boundary.
3. The group-tail gender/region profile-prefetch branch, which is disabled in the installation and archive fixtures.
4. Android/R8 behavior, ART Hook installation on-device, real WeChat database/network, rendered pixels/touch, or same-condition long-term performance.

The seven service fault scenarios and ConfigStore archive round-trip are recorded above. They use explicit Android/API102/native/storage boundaries and do not substitute for device acceptance. Project and full SDK/Compose verification passed; the final Git and documentation checks are recorded in the
[current evidence record](../../../../docs/evidence/real-name-tail/README.md), alongside commands,
retained failures, budget arithmetic and remaining gaps.
