package com.nice.mm.runtime;

import static com.nice.mm.runtime.SnsTestSupport.*;
import com.nice.mm.core.feature.SnsAntiRecallSettings;
import com.tencent.mm.plugin.sns.storage.SnsInfo;
import com.tencent.mm.protocal.protobuf.SnsObject;
import java.lang.reflect.Method;
import java.util.Arrays;

/** Real installer and codec; native replacement body and protocol transport are explicit doubles. */
public final class SnsReplacementChecks {
    private static final String CUSTOM = "[评论已撤回]";
    private static final String MISSING = "[当前未返回，缓存保留]";

    static Method replacement() throws Exception {
        return com.tencent.mm.plugin.sns.model.w5.class.getMethod("o",
                SnsInfo.class, SnsObject.class, String.class, int.class);
    }

    static void replace(SnsInfo row, SnsObject incoming) throws Throwable {
        call(replacement(), null, new Object[]{row, incoming, "", 2}, args -> {
            var nativeRow = (SnsInfo) args[0];
            var nativeObject = (SnsObject) args[1];
            if (nativeObject.NoChange == 0) {
                com.tencent.mm.plugin.sns.model.w5.a(nativeRow, nativeObject);
                set(nativeRow, nativeObject.toByteArray());
            }
            return nativeObject.Id;
        });
    }

    private static void completeRefresh() throws Throwable {
        try (var h = new Harness()) {
            h.config.put(SnsAntiRecallSettings.COMMENT_CUSTOM_MARK_ENABLED.id(), true);
            h.config.put(SnsAntiRecallSettings.COMMENT_CUSTOM_MARK_TEXT.id(), CUSTOM);
            h.apply(false, true);
            var first = node(7, "author comment");
            first.d = "fixture-author";
            var before = snapshot(42, 1, first).toByteArray();
            var incoming = snapshot(42, 0);
            var input = incoming.toByteArray();
            var row = row(42, before);
            replace(row, incoming);
            var merged = decode(row.field_attrBuf);
            check(merged.CommentUserList.size() == 1
                    && merged.CommentUserList.get(0).h.equals(CUSTOM + " author comment"),
                    "complete native refresh restored author's removed comment without configured hint");
            check(merged.CommentCount == 1 && merged.CommentUserListCount == 1, "restored counts");
            check(Arrays.equals(input, incoming.toByteArray()) && first.h.equals("author comment"),
                    "replacement mutated response or cached input");
            replace(row, snapshot(42, 0));
            check(decode(row.field_attrBuf).CommentUserList.get(0).h.equals(CUSTOM + " author comment"),
                    "repeated refresh duplicated or removed hint");
            call(signal("L"), new com.tencent.mm.plugin.sns.model.f3(), signalArgs(9, 7, 42), args -> {
                set(row, snapshot(42, 0).toByteArray());
                return true;
            });
            check(decode(row.field_attrBuf).CommentUserList.get(0).h.equals(CUSTOM + " author comment"),
                    "confirmed deletion lost configured hint");
            replace(row, snapshot(42, 0));
            check(decode(row.field_attrBuf).CommentUserList.get(0).h.equals(CUSTOM + " author comment"),
                    "complete refresh downgraded confirmed deletion");
            replace(row, snapshot(42, 1, first));
            check(decode(row.field_attrBuf).CommentUserList.size() == 1
                    && decode(row.field_attrBuf).CommentUserList.get(0).h.equals("author comment"),
                    "reappearing native comment retained cache hint or duplicate");
            check(h.errors.isEmpty(), "replacement errors " + h.errors);
        }
    }

    private static void boundaries() throws Throwable {
        try (var h = new Harness()) {
            h.apply(false, true);
            var author = node(7, "cached");
            author.d = "fixture-author";
            byte[] before = snapshot(42, 1, author).toByteArray();
            var direct = row(42, before);
            set(direct, snapshot(42, 0).toByteArray());
            check(!decode(direct.field_attrBuf).CommentUserList.get(0).h.startsWith(MARK),
                    "local setter must not infer deletion");
            var partial = row(42, before);
            replace(partial, snapshot(42, 9));
            check(!decode(partial.field_attrBuf).CommentUserList.get(0).h.startsWith(MARK),
                    "incomplete response marked comment");
            var filtered = snapshot(42, 0);
            filtered.NoChange = 1;
            var unchanged = row(42, before);
            replace(unchanged, filtered);
            check(Arrays.equals(unchanged.field_attrBuf, before),
                    "native NoChange replacement should return before comment merge");
            var other = row(42, snapshot(42, 1, node(8, "other friend")).toByteArray());
            replace(other, snapshot(42, 0));
            check(decode(other.field_attrBuf).CommentUserList.get(0).h.equals(MARK + " other friend"),
                    "missing friend comment must show configured hint only");
            var renumbered = node(77, "cached");
            renumbered.d = "fixture-author";
            renumbered.i = author.i;
            var same = row(42, before);
            replace(same, snapshot(42, 1, renumbered));
            check(decode(same.field_attrBuf).CommentUserList.size() == 1
                    && !decode(same.field_attrBuf).CommentUserList.get(0).h.startsWith(MARK),
                    "semantic renumber marked comment");
            var outer = row(42, before);
            var innerAuthor = node(9, "inner");
            innerAuthor.d = "fixture-author";
            var inner = row(43, snapshot(43, 1, innerAuthor).toByteArray());
            call(replacement(), null, new Object[]{outer, snapshot(42, 0), "", 2}, args -> {
                var innerPartial = snapshot(43, 0);
                innerPartial.CommentCount = 1;
                innerPartial.CommentUserListCount = 1;
                replace(inner, innerPartial);
                set(outer, snapshot(42, 0).toByteArray());
                return 42L;
            });
            check(decode(outer.field_attrBuf).CommentUserList.get(0).h.startsWith(MARK)
                    && decode(inner.field_attrBuf).CommentUserList.get(0).h.equals("inner"),
                    "nested inconsistent response leaked into outer count scope");
            var unrelated = row(42, before);
            call(replacement(), null, new Object[]{row(42, before), snapshot(42, 0), "", 2}, args -> {
                set(unrelated, snapshot(42, 0).toByteArray());
                return 42L;
            });
            check(!decode(unrelated.field_attrBuf).CommentUserList.get(0).h.startsWith(MARK),
                    "same-ID unrelated row borrowed replacement scope");
            var foreign = row(42, before);
            replace(foreign, snapshot(99, 0));
            check(decode(foreign.field_attrBuf).CommentUserList.isEmpty(), "foreign post restored comment");
            for (int id : new int[]{0, -7}) {
                var local = node(id, "local");
                local.d = "fixture-author";
                var localRow = row(42, snapshot(42, 1, local).toByteArray());
                replace(localRow, snapshot(42, 0));
                check(decode(localRow.field_attrBuf).CommentUserList.stream()
                                .noneMatch(n -> n.h.startsWith(MARK)), "local ID marked by replacement");
            }
            var failure = new IllegalStateException("native replacement");
            try {
                call(replacement(), null, new Object[]{row(42, before), snapshot(42, 0), "", 2},
                        args -> { throw failure; });
                throw new AssertionError("host exception lost");
            } catch (IllegalStateException actual) {
                check(actual == failure, "host exception identity");
            }
            var late = row(42, before);
            set(late, snapshot(42, 0).toByteArray());
            check(!decode(late.field_attrBuf).CommentUserList.get(0).h.startsWith(MARK),
                    "failed replacement leaked scope");
            check(h.errors.isEmpty(), "boundary errors " + h.errors);
        }
        check(RuntimeHookChecks.hooks.isEmpty(), "replacement cleanup");
    }

    private static void legacyPrefixMigration() throws Throwable {
        try (var h = new Harness()) {
            h.config.put(SnsAntiRecallSettings.COMMENT_CUSTOM_MARK_ENABLED.id(), true);
            h.config.put(SnsAntiRecallSettings.COMMENT_CUSTOM_MARK_TEXT.id(), CUSTOM);
            h.apply(false, true);
            var old = node(7, MISSING + " " + CUSTOM + " legacy comment");
            var bytes = snapshot(42, 1, old).toByteArray();
            for (int mode = 0; mode < 3; mode++) {
                var row = row(42, bytes);
                if (mode == 0) set(row, bytes.clone());
                else if (mode == 1) replace(row, snapshot(42, 0));
                else replace(row, snapshot(42, 8));
                check(decode(row.field_attrBuf).CommentUserList.get(0).h.equals(CUSTOM + " legacy comment"),
                        "upgrade retained legacy status in equal/replacement/partial payload mode " + mode);
                check(old.h.equals(MISSING + " " + CUSTOM + " legacy comment"), "migration mutated input");
                replace(row, snapshot(42, 0));
                check(decode(row.field_attrBuf).CommentUserList.get(0).h.equals(CUSTOM + " legacy comment"),
                        "upgrade repeated hint");
                replace(row, snapshot(42, 1, node(7, "legacy comment")));
                check(decode(row.field_attrBuf).CommentUserList.get(0).h.equals("legacy comment"),
                        "reappearing comment kept upgraded hint");
            }
            check(h.errors.isEmpty(), "migration errors " + h.errors);
        }
    }
    private static void nativeLocalDeletedCommentPrefill() throws Throwable {
        for (int rawCount : new int[]{0, 1}) try (var h = new Harness()) {
            h.config.put(SnsAntiRecallSettings.COMMENT_CUSTOM_MARK_ENABLED.id(), true);
            h.config.put(SnsAntiRecallSettings.COMMENT_CUSTOM_MARK_TEXT.id(), CUSTOM);
            h.apply(false, true);
            var self = node(41, "self deleted");
            self.d = "fixture-self";
            self.s = 1;
            self.i = (int) (System.currentTimeMillis() / 1000L) - 5;
            var friend = node(42, "friend cached");
            friend.d = "friend-author";
            byte[] before = snapshot(42, 2, self, friend).toByteArray();
            var row = row(42, before);
            var incoming = snapshot(42, rawCount);
            incoming.CommentUserListCount = rawCount;
            replace(row, incoming);
            check(incoming.CommentUserList.size() == 1 && incoming.CommentCount == rawCount
                            && incoming.CommentUserListCount == rawCount,
                    "native w5.a prefill should leave server counters unchanged");
            var merged = decode(row.field_attrBuf);
            var visibleSelf = merged.CommentUserList.stream().filter(c -> c.m == 41).findFirst().orElseThrow();
            var visibleFriend = merged.CommentUserList.stream().filter(c -> c.m == 42).findFirst().orElseThrow();
            check(visibleSelf.h.equals(CUSTOM + " self deleted") && visibleSelf.s == 0,
                    "native local-deleted comment must be marked and normalized");
            String expectedFriend = rawCount == 0 ? CUSTOM + " friend cached" : "friend cached";
            check(visibleFriend.h.equals(expectedFriend),
                    "mark must use unmodified response counts, rawCount=" + rawCount + ", got=" + visibleFriend.h);
            check(h.errors.isEmpty(), "native prefill errors " + h.errors);
        }
    }

    private static void lifecycle() throws Throwable {
        for (int cycle = 0; cycle < 20; cycle++) try (var h = new Harness()) {
            h.apply(false, true);
            Method target = replacement();
            var saved = RuntimeHookChecks.hooks.get(target);
            check(saved != null, "replacement hook not installed");
            var author = node(7, "old generation");
            author.d = "fixture-author";
            var row = row(42, snapshot(42, 1, author).toByteArray());
            h.apply(false, false);
            var incoming = snapshot(42, 0);
            call(saved, target, null, new Object[]{row, incoming, "", 2}, args -> {
                set(row, incoming.toByteArray());
                return 42L;
            });
            check(decode(row.field_attrBuf).CommentUserList.isEmpty(), "closed replacement changed row");
            h.apply(true, false);
            check(!RuntimeHookChecks.hooks.containsKey(target), "moment-only installed comment replacement");
        }
        check(RuntimeHookChecks.hooks.isEmpty(), "replacement lifecycle cleanup");
    }

    public static void main(String[] args) throws Throwable {
        nativeLocalDeletedCommentPrefill();
        completeRefresh();
        boundaries();
        legacyPrefixMigration();
        lifecycle();
        System.out.println("PASS raw response count scope across native local-comment prefill; native count-consistent replacement hints, custom/default, repeat/reappearance; partial/NoChange/local/renumber/nested/exception/lifecycle boundaries");
    }
}
