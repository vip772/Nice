package com.nice.mm.core;

import com.nice.mm.core.realtail.GroupRealNameTailContactProfile;
import com.nice.mm.core.realtail.GroupRealNameTailRules;
import com.nice.mm.core.realtail.GroupRealNameTailScheduler;
import com.nice.mm.core.realtail.GroupRealNameTailStore;
import com.nice.mm.core.realtail.GroupRealNameTailText;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Production core with a virtual clock/request adapter; no Android or WeChat emulation. */
public final class GroupRealNameTailChecks {
    private static int checks;
    private static final String ROOM = "room@chatroom";

    private static void check(boolean valid, String reason) {
        checks++;
        if (!valid) throw new AssertionError(reason);
    }

    private static final class Request {
        final String room;
        final String member;
        final GroupRealNameTailScheduler.Completion completion;

        Request(String room, String member, GroupRealNameTailScheduler.Completion completion) {
            this.room = room;
            this.member = member;
            this.completion = completion;
        }
    }

    private static final class Fixture {
        long now;
        boolean accept = true;
        boolean throwSend;
        boolean syncComplete;
        boolean throwSaved;
        int saved;
        int wakes;
        int jitter;
        final List<Request> requests = new ArrayList<>();
        final GroupRealNameTailStore store = new GroupRealNameTailStore();
        GroupRealNameTailScheduler scheduler;

        Fixture() {
            scheduler = new GroupRealNameTailScheduler(store, () -> now,
                    bound -> jitter < 0 ? bound - 1 : jitter,
                    (room, member, completion) -> {
                        check(!Thread.holdsLock(scheduler), "Request adapter outside scheduler lock");
                        requests.add(new Request(room, member, completion));
                        if (throwSend) throw new IllegalStateException("Send fixture");
                        if (syncComplete) completion.complete("**王");
                        return accept;
                    }, member -> {
                        check(!Thread.holdsLock(scheduler), "Saved callback outside scheduler lock");
                        saved++;
                        if (throwSaved) throw new IllegalStateException("Saved fixture");
                    }, () -> {
                        check(!Thread.holdsLock(scheduler), "Wake callback outside scheduler lock");
                        wakes++;
                    });
        }

        void start(String member) {
            check(scheduler.onMessage(ROOM, member), "Accept message " + member);
            check(scheduler.pump(), "Start " + member);
        }

        void complete(String value) {
            requests.get(requests.size() - 1).completion.complete(value);
        }
    }

    private static void rulesAndText() {
        for (String value : new String[]{"wxid_user", "abc", "a-1._", "001_ab"})
            check(GroupRealNameTailRules.isSupportedQueryId(value), "Supported contact " + value);
        for (String value : new String[]{"12", "123456789012", "abc:def", "a b", "群成员", "a@b",
                "abc@chatroom", "abc@im.chatroom", "http://example", "abcdef0123456789abcdef0123",
                "A".repeat(81)})
            check(!GroupRealNameTailRules.isSupportedQueryId(value), "Reject contact " + value);
        check(GroupRealNameTailRules.isValidWxid("123@openim"), "OpenIM contact shape allowed");
        check(!GroupRealNameTailRules.isSupportedQueryId("123@openim"), "OpenIM not queried");
        check(!GroupRealNameTailRules.isSupportedQueryId("abc@OPENIM"), "OpenIM case rejected");
        check(GroupRealNameTailRules.isSupportedQueryId("\u00a0wxid_user\u3000"), "Kotlin Unicode trim");
        for (String raw : new String[]{"", "999", "wxid_other", "WXİD_other", "HTTPS://example", "a@b", "x\ny", "x\ry",
                "a".repeat(24), "中".repeat(65)})
            check(GroupRealNameTailRules.normalizeMaskedName(raw).isEmpty(), "Reject masked identifier");
        check(GroupRealNameTailRules.normalizeMaskedName(" 姓名 ").equals("姓名"), "Stars not required");
        check(GroupRealNameTailRules.normalizeMaskedName("**A").equals("**A"), "Latin tail retained");
        check(GroupRealNameTailRules.displayTail("**东", false, "前缀").equals("**东"), "Full default");
        check(GroupRealNameTailRules.displayTail("**东", true, "  ").equals("**东"), "Empty prefix full");
        check(GroupRealNameTailRules.displayTail("**东", true, "小\n名").equals("小 名东"), "Prefix clean");
        String rare = GroupRealNameTailRules.displayTail("**𠀀", true, "姓");
        check(rare.length() == 2 && Character.isLowSurrogate(rare.charAt(1)), "Source UTF16 takeLast(1)");
        check(GroupRealNameTailRules.cleanPrefix("123456789").equals("12345678"), "Prefix eight units");
        check(GroupRealNameTailRules.cleanLabel("1234567890123").length() == 12, "Label twelve units");
        check(GroupRealNameTailText.suffix("**东", false, "", true, 1, true,
                "浙江\n\t杭州", "男", "女", "").equals("(**东 男 浙江 杭州)"), "Suffix order/spacing");
        check(GroupRealNameTailText.suffix("", false, "", true, 1, true,
                "浙江", "男", "女", "").isEmpty(), "No gender-only suffix");
        check(GroupRealNameTailText.suffix("**东", true, "姓", true, 0, false,
                "", "男", "女", "未知").equals("(姓东 未知)"), "Unknown gender label");
        check(GroupRealNameTailText.compose("昵称", "(**东)").equals("昵称 (**东)"), "Compose space");
        check(GroupRealNameTailText.compose("", "(**东)").equals("\u00a0 (**东)"), "Empty base fallback");
        check(GroupRealNameTailText.compose("微信用户(1)", "(**东)").equals("微信用户(1)"), "Placeholder guarded");
    }

    private static byte[] snapshot(String[][] entries) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream output = new DataOutputStream(bytes);
        output.writeInt(0x4e525431);
        output.writeInt(1);
        output.writeInt(entries.length);
        for (String[] entry : entries) {
            output.writeUTF(entry[0]);
            output.writeUTF(entry[1]);
        }
        return bytes.toByteArray();
    }

    private static void cacheAndPersistence() throws Exception {
        GroupRealNameTailStore store = new GroupRealNameTailStore(2);
        check(store.saveTail("user_a", " **王 "), "Save validated full name");
        store.saveTail("user_b", "**赵");
        check(store.cachedTail("user_a").equals("**王"), "Read normalized");
        store.saveTail("user_c", "**钱");
        check(store.size() == 2 && store.cachedTail("user_b").isEmpty(), "Only this store LRU evicted");
        check(store.cachedTail("user_a").equals("**王"), "Read success has no TTL");
        long revision = store.revision();
        check(!store.saveTail("user_d", "wxid_bad") && !store.saveTail("123@openim", "**王"), "Bad writes rejected");
        check(store.revision() == revision && store.size() == 2, "Rejected write preserves store");
        store.saveTail("user_single", "王");
        check(store.cachedTail("user_single").isEmpty(), "Legacy single no-star removed on read");
        store.saveTail("user_star", "*");
        check(store.cachedTail("user_star").equals("*"), "Single star retained");
        byte[] encoded = store.serialize();
        GroupRealNameTailStore restored = new GroupRealNameTailStore(2);
        check(restored.restore(encoded), "Round-trip restore accepted");
        check(restored.cachedTail("user_star").equals("*"), "Success persists after reconstruction");
        check(!restored.restore(Arrays.copyOf(encoded, encoded.length - 1)), "Truncation rejected");
        check(!restored.restore(new byte[GroupRealNameTailStore.MAX_SERIALIZED_BYTES + 1]), "Oversize rejected");
        check(restored.cachedTail("user_star").equals("*"), "Malformed restore atomic");
        check(!restored.restore(snapshot(new String[][]{{"dup_a", "**甲"}, {"dup_a", "**乙"}})), "Duplicate rejected");
        check(restored.restore(snapshot(new String[][]{{"old_a", "王"}, {"123@openim", "**乙"}})), "Old snapshot decoded");
        check(restored.size() == 0, "Invalid and legacy records discarded");
        check(!restored.restore(snapshot(new String[][]{{"u_a", "**甲"}, {"u_b", "**乙"}, {"u_c", "**丙"}})),
                "Capacity exceeded restore rejected");
        GroupRealNameTailStore full = new GroupRealNameTailStore();
        for (int i = 0; i < GroupRealNameTailStore.MAX_ENTRIES; i++) {
            String id = "contact_" + i;
            id += "x".repeat(80 - id.length());
            check(full.saveTail(id, "中".repeat(64)), "Fill maximal field cache");
        }
        byte[] maximum = full.serialize();
        check(maximum.length <= GroupRealNameTailStore.MAX_SERIALIZED_BYTES, "Maximal encoding bounded");
        check(full.weightBytes() == GroupRealNameTailStore.MAX_WEIGHT_BYTES, "Full cache budget");
        GroupRealNameTailStore replay = new GroupRealNameTailStore();
        check(replay.restore(maximum) && replay.size() == 512, "Maximal persistent cache round-trip");
        replay.saveTail("new_contact", "**新");
        check(replay.size() == 512, "513th success remains bounded");
        check(replay.restore(snapshot(new String[][]{{"rare_name", "**\udc00"}})), "Lone UTF16 snapshot allowed");
        check(replay.serialize().length > 12 && replay.cachedTail("rare_name").endsWith("\udc00"), "UTF16 persistence exact");
    }

    private static void admissionAndSerialTiming() {
        Fixture f = new Fixture();
        f.scheduler.resetEpoch("self_user");
        check(!f.scheduler.onVisible(ROOM, "self_user"), "No self query");
        check(!f.scheduler.onMessage("private_user", "other_user"), "No private query");
        check(!f.scheduler.onVisible("r".repeat(161) + "@chatroom", "other_user"), "Room retention bounded");
        f.start("blocking_member");
        for (int i = 0; i < 12; i++) check(f.scheduler.onMessage(ROOM, "member_" + i), "Message slot");
        check(!f.scheduler.onMessage(ROOM, "overflow_message"), "13th message rejected");
        check(!f.scheduler.onVisible(ROOM, "member_0"), "Duplicate pair coalesced");
        for (int i = 12; i < 80; i++) check(f.scheduler.onVisible(ROOM, "member_" + i), "Visible slot");
        check(!f.scheduler.onVisible(ROOM, "overflow_visible"), "81st visible rejected");
        check(f.scheduler.queuedCount() == 80, "Queue hard bound");
        check(!f.scheduler.pump() && f.requests.size() == 1 && f.scheduler.isBusy(), "Busy retains serial request");
        check(!f.scheduler.pump(), "No parallel request");
        check(!f.scheduler.onVisible("other@chatroom", "blocking_member"), "In-flight member dedup across rooms");
        f.complete("**王");
        check(f.saved == 1 && f.store.cachedTail("blocking_member").equals("**王"), "Successful query cached");
        check(f.scheduler.nextDelayMillis() == 800, "Gap minimum 800");
        f.now = 799;
        check(!f.scheduler.pump(), "Gap not elapsed");
        f.now = 800;
        check(f.scheduler.pump() && f.requests.size() == 2, "Gap boundary dispatch");
        f.requests.get(0).completion.complete("**错");
        check(f.saved == 1 && f.store.cachedTail("blocking_member").equals("**王"), "Duplicate callback ignored");
        f.jitter = -1;
        f.complete("**李");
        check(f.scheduler.nextDelayMillis() == 1499, "Gap maximum 1499");
        check(f.scheduler.weightBytes() <= GroupRealNameTailScheduler.MAX_WEIGHT_BYTES, "Scheduler budget bounded");
        f.scheduler.close();
        check(f.scheduler.nextDelayMillis() == -1 && f.scheduler.queuedCount() == 0
                && f.scheduler.trackedCount() == 0 && !f.scheduler.isBusy(), "Close clears scheduler resources");
    }

    private static void retryAndEmpty() {
        Fixture f = new Fixture();
        f.accept = false;
        f.start("retry_member");
        check(!f.scheduler.isBusy() && f.scheduler.nextDelayMillis() == 8000, "First failure 8s automatic retry");
        check(!f.scheduler.onVisible(ROOM, "retry_member"), "Failure cooldown suppresses visible");
        f.now = 7999;
        check(!f.scheduler.pump(), "No early retry");
        f.now = 8000;
        check(f.scheduler.pump() && f.requests.size() == 2, "Exactly one automatic retry");
        check(f.scheduler.nextDelayMillis() == -1, "Second failure has no automatic timer");
        f.now = 67_999;
        check(!f.scheduler.onVisible(ROOM, "retry_member"), "Second failure 60s cooldown");
        f.now = 68_000;
        f.accept = true;
        check(f.scheduler.onVisible(ROOM, "retry_member") && f.requests.size() == 3,
                "60s boundary immediate readmitted");
        f.complete("");
        check(f.scheduler.nextDelayMillis() == 800, "Visible FIFO survives immediate empty result");
        f.now += 800;
        check(!f.scheduler.pump() && f.scheduler.nextDelayMillis() == -1, "Empty queued duplicate discarded without polling");
        f.now = 73_999;
        check(!f.scheduler.onMessage(ROOM, "retry_member"), "Empty cooldown six seconds");
        f.now = 74_000;
        check(f.scheduler.onVisible(ROOM, "retry_member") && f.requests.size() == 4,
                "Empty boundary immediate readmitted");
        f.complete("http://not-a-name");
        check(f.saved == 0, "Unvalidated result not saved");

        Fixture max = new Fixture();
        max.jitter = -1;
        max.accept = false;
        max.start("max_retry");
        check(max.scheduler.nextDelayMillis() == 14_999, "Retry jitter is [8000,14999]");
    }

    private static void triggerGaps() {
        Fixture messages = new Fixture();
        messages.start("message_gap");
        messages.complete("");
        messages.now = 5999;
        check(!messages.scheduler.onMessage(ROOM, "message_gap"), "Cooldown message records trigger timestamp");
        messages.now = 6000;
        check(!messages.scheduler.onMessage(ROOM, "message_gap"), "Message 3s gate outlives expired result cooldown");
        messages.now = 8998;
        check(!messages.scheduler.onMessage(ROOM, "message_gap"), "Message one millisecond before 3s gate");
        messages.now = 8999;
        check(messages.scheduler.onMessage(ROOM, "message_gap"), "Message exact 3s gate readmitted");

        Fixture visible = new Fixture();
        check(visible.scheduler.onVisible(ROOM, "visible_gap") && visible.requests.size() == 1,
                "Initial visible request starts inside event without 120ms delay");
        visible.complete("王");
        check(visible.store.cachedTail("visible_gap").isEmpty(), "Single-tail cache invalidation enables retry");
        visible.now = 800;
        check(visible.scheduler.pump() && visible.requests.size() == 2,
                "Five-second timestamp does not throttle existing FIFO");
        visible.complete("王");
        visible.now = 900;
        check(visible.scheduler.onVisible(ROOM, "visible_gap") && visible.requests.size() == 2,
                "Within five seconds visible only admits ordinary FIFO");
        check(visible.scheduler.pump() && visible.requests.size() == 3,
                "New enqueue starts source worker despite older resume gap");
        visible.complete("王");
        visible.now = 5000;
        check(visible.scheduler.onVisible(ROOM, "visible_gap") && visible.requests.size() == 4,
                "Visible exact five-second boundary starts directly");
    }

    private static void immediateBranches() {
        Fixture f = new Fixture();
        f.start("first_member");
        check(f.scheduler.onMessage(ROOM, "fifo_member"), "FIFO waits behind busy");
        f.complete("**甲");
        f.now = 100;
        check(f.scheduler.onVisible(ROOM, "direct_member") && f.requests.size() == 2
                && f.requests.get(1).member.equals("direct_member"), "Visible bypasses older 800ms resume");
        check(f.scheduler.queuedCount() == 2, "Immediate query retains its source FIFO entry");
        f.complete("**乙");
        f.now = 899;
        check(!f.scheduler.pump(), "Ordinary FIFO still honors resume gap");
        f.now = 900;
        check(f.scheduler.pump() && f.requests.get(2).member.equals("fifo_member"), "FIFO resumes after immediate result");

        Fixture messages = new Fixture();
        messages.start("old_member");
        check(messages.scheduler.onMessage(ROOM, "waiting_member"), "Old FIFO present");
        messages.complete("**甲");
        messages.now = 100;
        check(messages.scheduler.onMessage(ROOM, "fresh_message") && messages.scheduler.pump()
                && messages.requests.get(1).member.equals("waiting_member"),
                "Fresh message launches idle source worker before old resume timer");

        Fixture full = new Fixture();
        full.start("full_blocker");
        for (int i = 0; i < 80; i++) check(full.scheduler.onVisible(ROOM, "full_" + i), "Busy visible FIFO slot");
        full.complete("**甲");
        check(full.scheduler.queuedCount() == 80, "Full FIFO before direct attempt");
        check(full.scheduler.onVisible(ROOM, "overflow_direct") && full.requests.size() == 2
                && full.scheduler.isBusy() && full.scheduler.queuedCount() == 80,
                "Full visible FIFO still permits exactly one separate immediate active request");
        check(!full.scheduler.onVisible(ROOM, "overflow_busy") && full.scheduler.queuedCount() == 80,
                "Full FIFO plus active rejects further work without capacity bypass");

        List<String> dispatched = new ArrayList<>();
        GroupRealNameTailScheduler[] lane = new GroupRealNameTailScheduler[1];
        boolean[] dispatchWake = {false};
        lane[0] = new GroupRealNameTailScheduler(new GroupRealNameTailStore(), () -> 0,
                bound -> 0, (room, member, completion) -> { dispatched.add(member); return true; },
                member -> {}, () -> { if (dispatchWake[0]) lane[0].pump(); });
        check(lane[0].onMessage(ROOM, "fifo_first"), "FIFO candidate before visible race");
        dispatchWake[0] = true;
        check(lane[0].onVisible(ROOM, "visible_second") && dispatched.equals(List.of("fifo_first")),
                "FIFO wake winning busy prevents immediate branch from dispatching in parallel");

        Fixture retry = new Fixture();
        retry.accept = false;
        retry.start("due_retry");
        retry.accept = true;
        retry.now = 100;
        retry.start("busy_other");
        check(retry.scheduler.nextDelayMillis() == 7900, "Due retry timer precedes active watchdog");
        retry.now = 8000;
        check(!retry.scheduler.pump() && retry.scheduler.isBusy() && retry.scheduler.queuedCount() == 1,
                "Retry timer enqueues while another request is busy");
        retry.complete("**甲");
        retry.now = 8799;
        check(!retry.scheduler.pump(), "Due queued retry waits for current completion resume");
        retry.now = 8800;
        check(retry.scheduler.pump() && retry.requests.get(2).member.equals("due_retry"),
                "Queued retry resumes once after busy completes");
    }

    private static void timeoutAndEpoch() {
        Fixture f = new Fixture();
        f.start("timeout_member");
        Request stale = f.requests.get(0);
        check(f.scheduler.nextDelayMillis() == 12_000, "Query timeout deadline");
        f.now = 11_999;
        check(!f.scheduler.pump() && f.scheduler.isBusy(), "No early timeout");
        f.now = 12_000;
        check(!f.scheduler.pump() && !f.scheduler.isBusy(), "Timeout releases logical busy");
        stale.completion.complete("**迟");
        check(f.saved == 0 && f.store.size() == 0, "Timeout rejects late cache result");
        f.now = 17_999;
        check(!f.scheduler.onVisible(ROOM, "timeout_member"), "Timeout cooldown retained");
        f.now = 18_000;
        check(f.scheduler.onVisible(ROOM, "timeout_member") && f.requests.size() == 2,
                "Timeout six-second boundary immediate");
        f.now += 12_000;
        f.complete("**迟");
        check(f.store.hasTail("timeout_member") && !f.scheduler.isBusy(),
                "Callback before due watchdog pump wins source deadline race");

        Fixture busy = new Fixture();
        busy.start("stale_busy");
        Request oldBusy = busy.requests.get(0);
        busy.now = 15_000;
        check(busy.scheduler.onVisible(ROOM, "stale_busy") && busy.requests.size() == 2,
                "15s visible recovery immediately retries without result cooldown");
        oldBusy.completion.complete("**旧");
        check(busy.store.size() == 0 && busy.scheduler.isBusy(), "15s recovery invalidates only old token");
        busy.complete("**新");
        check(busy.store.hasTail("stale_busy"), "Recovered new attempt valid");

        Fixture account = new Fixture();
        account.start("account_member");
        Request old = account.requests.get(0);
        long epoch = account.scheduler.epoch();
        account.scheduler.resetEpoch("new_self");
        check(account.scheduler.epoch() != epoch && account.store.size() == 0, "Account reset invalidates state/cache");
        old.completion.complete("**旧");
        check(account.saved == 0 && account.store.size() == 0, "Old account callback ignored");
        account.start("account_member");
        account.complete("**新");
        check(account.store.cachedTail("account_member").equals("**新"), "New account independent");
        account.scheduler.close();
        account.requests.get(1).completion.complete("**改");
        check(account.store.cachedTail("account_member").equals("**新"), "Close callback ignored");
        check(!account.scheduler.onMessage(ROOM, "new_member") && !account.scheduler.pump(), "Closed cannot restart");
        account.scheduler.close();
    }

    private static void capacityAndFailure() {
        Fixture f = new Fixture();
        f.accept = false;
        for (int i = 0; i < GroupRealNameTailScheduler.MAX_TRACKED; i++) {
            f.start("failed_" + i);
            f.now += 8000;
            check(f.scheduler.pump(), "Retry consumes same state");
            f.now += 800;
        }
        check(f.scheduler.trackedCount() == 256, "Failures stay in one bounded table");
        check(!f.scheduler.onVisible(ROOM, "state_overflow"), "257th retained state rejected");
        check(f.scheduler.weightBytes() <= GroupRealNameTailScheduler.MAX_WEIGHT_BYTES, "Full state weight bounded");
        f.scheduler.resetEpoch("self_new");
        check(f.scheduler.trackedCount() == 0 && f.scheduler.onVisible(ROOM, "state_overflow"), "Epoch releases capacity");

        Fixture reclaim = new Fixture();
        for (int i = 0; i < 270; i++) {
            reclaim.start("empty_" + i);
            reclaim.complete("");
            reclaim.now += 6000;
        }
        check(reclaim.scheduler.trackedCount() <= 256, "Expired idle states reclaimable");

        Fixture sync = new Fixture();
        sync.syncComplete = true;
        sync.accept = false;
        sync.start("sync_member");
        check(sync.saved == 1 && sync.store.size() == 1 && sync.scheduler.nextDelayMillis() == -1,
                "Synchronous completion wins over later false return");

        Fixture throwing = new Fixture();
        throwing.throwSend = true;
        check(throwing.scheduler.onMessage(ROOM, "throw_member"), "Throwing send admitted");
        try {
            throwing.scheduler.pump();
            throw new AssertionError("Send failure must be reported");
        } catch (IllegalStateException expected) {
            check(!throwing.scheduler.isBusy() && throwing.scheduler.nextDelayMillis() == 8000,
                    "Throwing send rolls back busy and retains retry");
        }
        Fixture observer = new Fixture();
        observer.throwSaved = true;
        observer.start("observer_member");
        int wakeBefore = observer.wakes;
        try {
            observer.complete("**王");
            throw new AssertionError("Observer failure must propagate");
        } catch (IllegalStateException expected) {
            check(!observer.scheduler.isBusy() && observer.wakes > wakeBefore
                    && observer.store.hasTail("observer_member"), "Observer cannot strand pump/cache");
        }
    }

    private static void lvString(DataOutputStream output, String value) throws Exception {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        output.writeShort(bytes.length);
        output.write(bytes);
    }

    /** Actual LV field order, with nonempty skipped fields to catch an incorrect offset. */
    private static byte[] lvFixture(int gender, String province, String city) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream output = new DataOutputStream(bytes);
        output.writeByte('{');
        output.writeInt(0x01020304);
        output.writeInt(gender);
        lvString(output, "first");
        output.writeLong(0x0102030405060708L);
        output.writeInt(9);
        lvString(output, "second");
        lvString(output, "third");
        output.writeInt(10);
        output.writeInt(11);
        lvString(output, "fourth");
        lvString(output, "fifth");
        output.writeInt(12);
        output.writeInt(13);
        lvString(output, "ignored-before-province");
        lvString(output, province);
        lvString(output, city);
        output.writeByte('}');
        return bytes.toByteArray();
    }

    private static void contactLv() throws Exception {
        byte[] complete = lvFixture(2, "浙江", "杭州");
        GroupRealNameTailContactProfile profile = GroupRealNameTailContactProfile.parse(complete);
        check(profile.gender() == 2 && profile.province().equals("浙江") && profile.city().equals("杭州"),
                "Big-endian LV fixture parsed in source order");
        check(profile.region().equals("浙江 杭州"), "LV region joins province and city");
        check(GroupRealNameTailContactProfile.parse(lvFixture(1, "上海", "上海")).region().equals("上海 上海"),
                "Region deliberately does not deduplicate");
        check(GroupRealNameTailContactProfile.parse(lvFixture(1, "", "杭州")).region().equals("杭州"), "City-only region");
        check(GroupRealNameTailContactProfile.parse(lvFixture(1, "浙江", "")).region().equals("浙江"), "Province-only region");
        byte[] truncated = Arrays.copyOf(complete, complete.length - 4);
        truncated[truncated.length - 1] = '}';
        profile = GroupRealNameTailContactProfile.parse(truncated);
        check(profile.gender() == 2 && profile.province().equals("浙江") && profile.city().isEmpty(),
                "Truncated city preserves gender and province");
        byte[] genderOnly = Arrays.copyOf(complete, 10);
        genderOnly[9] = '}';
        profile = GroupRealNameTailContactProfile.parse(genderOnly);
        check(profile.gender() == 2 && profile.region().isEmpty(), "Truncated prefix keeps completed gender");
        byte[] invalid = complete.clone();
        invalid[0] = '[';
        check(GroupRealNameTailContactProfile.parse(invalid).equals(GroupRealNameTailContactProfile.EMPTY), "LV marker required");
        check(GroupRealNameTailContactProfile.parse(null).equals(GroupRealNameTailContactProfile.EMPTY), "No LV default");
        check(GroupRealNameTailContactProfile.parse(new byte[GroupRealNameTailContactProfile.MAX_LV_BYTES + 1])
                .equals(GroupRealNameTailContactProfile.EMPTY), "Oversize LV rejected");
        byte[] largeSkipped = lvFixture(1, "省", "市");
        profile = GroupRealNameTailContactProfile.parse(lvFixture(2, "p".repeat(65_535), "c".repeat(65_535)));
        check(profile.province().length() == 65_535 && profile.city().length() == 65_535
                && profile.region().length() == 131_071, "Unsigned-short maximum LV strings remain bounded");
        largeSkipped[9] = (byte) 0xff;
        largeSkipped[10] = (byte) 0xff;
        profile = GroupRealNameTailContactProfile.parse(largeSkipped);
        check(profile.gender() == 1 && profile.region().isEmpty(), "Unsigned short overrun bounded");
    }

    public static void main(String[] args) throws Exception {
        rulesAndText();
        cacheAndPersistence();
        admissionAndSerialTiming();
        retryAndEmpty();
        triggerGaps();
        immediateBranches();
        timeoutAndEpoch();
        capacityAndFailure();
        contactLv();
        System.out.println("PASS group real-name core: " + checks
                + " assertions; deterministic timing/capacity/epoch/persistence/LV; no Android/device proof");
    }
}
