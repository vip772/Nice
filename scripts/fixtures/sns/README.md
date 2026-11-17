# SNS production regression

Command (must use JDK 17):

```sh
cd /var/minis/shared/projects/Nice
PATH=/usr/lib/jvm/java-17-openjdk/bin:$PATH python3 scripts/check_sns_recall.py
```

Optional retained outputs:

```sh
PATH=/usr/lib/jvm/java-17-openjdk/bin:$PATH NICE_SNS_WORK=/tmp/nice-sns-regression python3 scripts/check_sns_recall.py
```

`NICE_SNS_SKIP_SDK=1` explicitly reuses an existing `NICE_SNS_WORK/sdk`; it is only for fixture iteration and is never evidence of a fresh full production compile.

Scope: all production Java/Kotlin compile with SDK/API102 first. Runtime behavior uses actual FeatureRegistry, FeatureContext, RuntimeServices, SharedDatabaseWrites/Queries, SnsAntiRecallFeature, SnsSnapshotCodec, SnsDeletedPosts, SnsWire. API102 native installation/body execution and Android/host classes are explicit JVM doubles from the existing pinned fixtures plus local 3180 overrides. SnsObject uses deterministic test serialization with the real named fields and uf6 d/h/g/i/m/r/s mapping; this does not validate native protobuf serialization itself.

Assertions: absent comments/count reductions/renumbering never prove deletion; s=1 and h=9/p matching deletion do mark, local/negative IDs do not; input bytes/nodes/ContentValues remain isolated; both comment counters update; f3.L nested/exception scope and r2 successful operation4; moments-only/comments-only/both each twenty reopen cycles, closed-generation callback, fourth-hook installation rollback/recovery; f3.R action11 successful result triggers async content marking; sourceType0 preserves only; four database owners across three backends with both installation and shutdown orders twenty rounds each; ten exact rawQuery/rawQueryWithFactory descriptors including WCDB Object[] versus platform String[], wrong-array/owner rejection; module/native exceptions, quota rejection, installation failure, failed-cleanup quarantine and retry.

Final storage boundary: `f2.d:p2` → `p2.q(String,ContentValues,String,String[]):int`, with only `content` in values and `snsId=? AND hex(content)=?` guarding the original bytes. The regression confirms that a concurrent native refresh wins, an unsuccessful comparison does not notify success, and storage replacement/close prevents a late write. Official 3180 has no `field_contentDesc`; fixtures intentionally omit it. Refresh-only coverage now verifies module-owned `q2` details: matching-ID DeleteFlag=1, success-empty and explicit access refusal, accessible details, network failure, foreign ID and unowned responses. Empty results/server refusal follow the native q2.I(int,int) discriminator, including server errors with no visibility reason. They show [已不可见，缓存保留] plus configured wording; restored access removes both reversible hints. Transport/local errors do not mark. The fake result states exercise routing, not proof of what the real server returns after a friend's deletion. Android body/protobuf boundaries remain explicit.

Acceptance boundary: no Gradle, APK build, Android/ART execution, real database/protobuf execution or device performance result. The test bodies are production paths with explicit platform/native boundaries. This suite does not claim that full anti_recall, auto_redpacket and pinned-group installers have been co-installed: their actual shared adapters are exercised with owner callbacks, while the SNS installer itself is real.

1.0.73 adds SnsReplacementChecks: native w5.o row-identity scope, count-consistent snapshots, reversible [当前未返回，缓存保留] plus custom/default wording, repeated refresh, reappearance, explicit deletion promotion, nested scope, unrelated row, partial/NoChange/local IDs, exceptions, twenty reopen cycles and targeted install rollback. Absence is not treated as confirmed deletion. The q2 native access truth table includes success/null/ID-zero, server refusal with/without reason, valid detail and transport/local failure branches.

1.0.74 adds SnsImproveChecks. Its native model is independent of SnsInfo: jk4.p.i1 caches directly parsed content, f2.L1 returns detached rows, and lk4.g.Z7 rereads current DB bytes before posting an UPDATE. Assertions cover Improve-only observation, detail/tombstone and server-refusal/restore paths, advertising and invalid-row exclusion, deduplication, native/legacy notification failures, close/account/database boundaries, concurrent CAS loss and current-data publication, plus twenty reopen cycles. Protocol/DB/MVVM bodies remain explicit doubles, not a replay of the user's device or server response. SnsReplacementChecks removes the old cache-status prefix from identical writes, full replacements and partial restoration; default/custom hints, repeat and reappearance assertions remain exact. The legacy marker is retained for migration only. Final checks and limits: docs/evidence/sns-anti-recall/improve-repair/REVIEW.md.
