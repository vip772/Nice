package com.nice.mm.runtime;

import android.os.Handler;
import com.nice.mm.runtime.host.HostDirectory;
import com.tencent.mm.storage.e9;
import java.io.StringReader;
import java.util.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Element;
import org.xml.sax.InputSource;

/** Production local-edit regression. Native notifications, UI reload and SQL bodies are explicit doubles.
 * XML is parsed independently; neither these tests nor native signatures prove ART/device behavior. */
public final class EditMessageRepairChecks {
    private static void check(boolean value, String message) { ChatRecordChecks.check(value, message); }
    private static Object invoke(Object owner, String name, Object... args) throws Exception { return ChatRecordChecks.call(owner, name, args); }
    private static boolean flag(Object result, String name) throws Exception { return (Boolean) invoke(result, name); }
    private static final class Editing implements AutoCloseable {
        final ChatRecordChecks.Session session = new ChatRecordChecks.Session();
        final Object runtime, repository;
        Editing() throws Exception {
            session.set(ChatRecordChecks.EDIT, true); session.healthy(ChatRecordChecks.EDIT);
            runtime = session.owner(ChatRecordChecks.EDIT); repository = ChatRecordChecks.field(runtime, "repository");
        }
        Object editable(long id) throws Exception { return invoke(repository, "editableMessage", id); }
        Object snapshot(long id) throws Exception { return invoke(editable(id), "getSnapshot"); }
        Object save(long id, String text, String quoted, Object expected) throws Exception {
            return invoke(repository, "saveWithResult", id, text, quoted, expected);
        }
        Object restore(long id, Object expected) throws Exception { return invoke(repository, "restoreWithResult", id, expected); }
        @Override public void close() throws Exception { session.close(); }
    }
    private static String escape(String value) { return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"); }
    private static Element xml(String value) throws Exception {
        var factory = DocumentBuilderFactory.newInstance();
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
        factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        return factory.newDocumentBuilder().parse(new InputSource(new StringReader(value))).getDocumentElement();
    }
    private static String first(Element root, String tag) { return root.getElementsByTagName(tag).item(0).getTextContent(); }
    private static String quote(String reply, long serverId, int refType, String payload) {
        return "<msg><appmsg><title>" + escape(reply) + "</title><type>57</type><refermsg><type>" + refType +
            "</type><svrid>" + serverId + "</svrid><content>" + payload +
            "</content></refermsg><keep>untouched</keep></appmsg></msg>";
    }
    private static String transfer(String amount) {
        return "<msg><appmsg><type>2000</type><title>￥" + amount +
            "</title><wcpayinfo><feedesc>￥" + amount +
            "</feedesc><pay_memo>invoice 123</pay_memo><transferid>local-fixture</transferid></wcpayinfo></appmsg></msg>";
    }
    private static void outgoingGroupPrefix() throws Exception {
        ChatRecordChecks.reset(); e9 message = ChatRecordChecks.row(301, 1, "heading:\nbody");
        try (var editing = new Editing()) {
            check("heading:\nbody".equals(invoke(editing.editable(301), "getReplyText")), "Outgoing group heading is not a sender prefix");
            Object result = editing.save(301, "replacement", "", null);
            check(flag(result, "getSuccess") && message.field_content.equals("replacement"), "Outgoing edit changes full body");
        }
    }
    private static void quoteDoesNotCorruptTransfer() throws Exception {
        ChatRecordChecks.reset(); String original = transfer("1.00");
        e9 transfer = ChatRecordChecks.row(302, 419430449, original);
        ChatRecordChecks.row(303, 822083633, quote("reply", 1302, 49, "transfer summary"));
        try (var editing = new Editing()) {
            check(flag(editing.save(303, "new reply", "new quoted text", null), "getSuccess"), "Quoted display editable");
            check(transfer.field_content.equals(original), "Quote cascade does not replace transfer XML with plain text");
        }
    }
    private static void quoteDoesNotCrossConversation() throws Exception {
        ChatRecordChecks.reset(); e9 other = ChatRecordChecks.row(304, 1, "other original");
        other.field_talker = "another-room@chatroom";
        ChatRecordChecks.row(305, 822083633, quote("reply", 1304, 1, "quoted"));
        try (var editing = new Editing()) {
            check(flag(editing.save(305, "reply new", "quoted edit", null), "getSuccess"), "Main quote save succeeds");
            check(other.field_content.equals("other original"), "Missing referenced message never crosses conversation");
        }
    }
    private static void typedText() throws Exception {
        for (String body : List.of(quote("literal", 1310, 1, "not a quote"), transfer("1.00"))) {
            ChatRecordChecks.reset(); e9 target = ChatRecordChecks.row(310, 1, "unrelated original");
            e9 message = ChatRecordChecks.row(311, 1, body);
            try (var editing = new Editing()) {
                Object editable = editing.editable(311);
                check(!flag(editable, "isQuote") && !flag(editable, "isTransfer"), "Native type=1 stays text despite XML-looking body");
                check(body.equals(invoke(editable, "getReplyText")), "Literal XML-looking text is not parsed as card");
                check(flag(editing.save(311, "literal replacement", "should not cascade", invoke(editable, "getSnapshot")), "getSuccess"), "Literal text edit succeeds");
                check(message.field_content.equals("literal replacement") && target.field_content.equals("unrelated original"), "Text edit cannot trigger quote cascade");
            }
        }
    }
    private static void inputValidation() throws Exception {
        ChatRecordChecks.reset(); e9 amount = ChatRecordChecks.row(312, 419430449, transfer("1.00"));
        ChatRecordChecks.row(313, 419430449, "<msg><appmsg><type>2000</type><title>invoice 123</title><wcpayinfo><pay_memo>memo 456</pay_memo></wcpayinfo></appmsg></msg>");
        ChatRecordChecks.row(314, 822083633, quote("reply", 0, 1, "quoted"));
        try (var editing = new Editing()) {
            for (String value : List.of("-1", "1.234", "9223372036854775808", "memo 12.30")) {
                check(!flag(editing.save(312, value, "", null), "getSuccess"), "Invalid/overflow amount rejected");
                check(android.database.sqlite.SQLiteDatabase.originals.isEmpty() && ChatRecordDb.writes == 0,
                    "Invalid amount does not consume original-journal capacity");
            }
            check(!flag(editing.save(313, "12.30", "", null), "getSuccess"), "No editable amount tag is failure, not false success");
            check(android.database.sqlite.SQLiteDatabase.originals.isEmpty(), "Missing amount fields do not create journal");
            try {
                editing.save(314, "&".repeat(512 * 1024 / 3), "", null);
                throw new AssertionError("Escaped oversize quote was accepted");
            } catch (IllegalArgumentException expected) { check(android.database.sqlite.SQLiteDatabase.originals.isEmpty(), "Encoded-size rejection precedes journal insert"); }
            Object result = editing.save(312, "1.00", "", null);
            check(flag(result, "getSuccess") && amount.field_content.contains("invoice 123"), "Valid equal amount accepted without rewriting memo digits");
        }
    }
    private static void nestedXml() throws Exception {
        String standard = quote("B reply", 0, 1, "deep content");
        for (String nested : List.of(standard,
                standard.replace("<title>B reply</title>", "<title/>"),
                standard.replace("<type>57</type>", "<type>57</type><!-- </content></refermsg><title>fake</title> -->"),
                standard.replace("<title>", "<title note=\"x > y\">")))
        for (boolean cdata : new boolean[]{false, true}) {
            ChatRecordChecks.reset();
            String payload = cdata ? "<![CDATA[" + nested + "]]>" : escape(nested);
            e9 message = ChatRecordChecks.row(315, 822083633, quote("A reply", 0, 49, payload));
            try (var editing = new Editing()) {
                String changed = "B<& ]]> Ω &lt;literal&gt; &amp; keep";
                check(flag(editing.save(315, "A changed<&", changed, null), "getSuccess"), "Encoded/CDATA nested quote saves");
                Element outer;
                try { outer = xml(message.field_content); }
                catch (org.xml.sax.SAXParseException failure) {
                    throw new AssertionError("Invalid outer quote XML; CDATA=" + cdata + "; synthetic fixture=" + message.field_content, failure);
                }
                Element inner = xml(first(outer, "content"));
                check(first(outer, "title").equals("A changed<&"), "Outer reply exact after XML parse");
                check(first(inner, "title").equals(changed), "Two XML decoding levels preserve special text including CDATA terminator");
                check(first(inner, "content").equals("deep content") && first(inner, "keep").equals("untouched"),
                    "Editing nested display preserves deeper quote and unrelated fields");
            }
        }
    }
    private static void quoteChain() throws Exception {
        ChatRecordChecks.reset(); e9 deep = ChatRecordChecks.row(316, 1, "C content");
        String middleOriginal = quote("B reply", 1316, 1, "C quoted");
        e9 middle = ChatRecordChecks.row(317, 822083633, middleOriginal);
        ChatRecordChecks.row(318, 822083633, quote("A reply", 1317, 49, escape(middleOriginal)));
        try (var editing = new Editing()) {
            check(flag(editing.save(318, "A new", "B new<&", null), "getSuccess"), "A quote edit succeeds");
            Element updated = xml(middle.field_content);
            check(first(updated, "title").equals("B new<&"), "Cascade changes B's own reply, not C's quoted display");
            check(first(updated, "content").equals("C quoted") && deep.field_content.equals("C content"), "A-B-C cascade never changes C");
            check(flag(editing.restore(317, editing.snapshot(317)), "getSuccess") && middle.field_content.equals(middleOriginal), "Cascade preserves restorable B first original");
        }
    }
    private static void openedSnapshot() throws Exception {
        for (String changed : List.of("content", "talker", "type", "isSend", "server", "time")) {
            ChatRecordChecks.reset(); e9 message = ChatRecordChecks.row(319, 1, "open original");
            try (var editing = new Editing()) {
                Object expected = editing.snapshot(319);
                switch (changed) {
                    case "content" -> message.field_content = "native newer";
                    case "talker" -> message.field_talker = "different@chatroom";
                    case "type" -> message.field_type = 47;
                    case "isSend" -> message.field_isSend = 0;
                    case "server" -> message.field_msgSvrId++;
                    case "time" -> message.field_createTime++;
                }
                Object result = editing.save(319, "stale draft", "", expected);
                check(!flag(result, "getSuccess"), "Open snapshot rejects later " + changed + " change");
                if (!changed.equals("talker")) check(flag(result, "getConflict"), "Existing canonical row reports snapshot conflict: " + changed);
                // A moved talker is deliberately absent from the old canonical lookup, not a foreign-row conflict.
                check(ChatRecordDb.writes == 0 && android.database.sqlite.SQLiteDatabase.originals.isEmpty(), "Stale editor cannot write or save wrong original");
            }
        }
        ChatRecordChecks.reset(); e9 message = ChatRecordChecks.row(320, 1, "restore original");
        try (var editing = new Editing()) {
            editing.save(320, "edited", "", null); Object expected = editing.snapshot(320);
            message.field_content = "native after edit";
            Object result = editing.restore(320, expected);
            check(!flag(result, "getSuccess") && flag(result, "getConflict") && message.field_content.equals("native after edit"), "Restore rejects stale opened snapshot");
            check(android.database.sqlite.SQLiteDatabase.originals.containsValue("restore original"), "Restore conflict preserves first original");
        }
    }
    private static void casRace() throws Exception {
        ChatRecordChecks.reset(); e9 message = ChatRecordChecks.row(321, 1, "before race");
        try (var editing = new Editing()) {
            ChatRecordDb.beforeCas = () -> message.field_content = "native concurrent";
            check(!flag(editing.save(321, "must not overwrite", "", editing.snapshot(321)), "getSuccess"), "Full-identity SQL CAS detects native concurrent change");
            check(message.field_content.equals("native concurrent") && ChatRecordDb.writes == 0 && ChatRecordDb.writeAttempts == 1,
                "CAS conflict causes no retry or lost host update");
            check(android.database.sqlite.SQLiteDatabase.originals.isEmpty(), "Failed first CAS removes only its newly created original");
            check(flag(editing.save(321, "actual edit", "", null), "getSuccess"), "Later legitimate edit succeeds");
            ChatRecordDb.beforeCas = () -> message.field_content = "native newer again";
            check(!flag(editing.save(321, "second stale edit", "", editing.snapshot(321)), "getSuccess"), "Later CAS conflict rejected");
            check(android.database.sqlite.SQLiteDatabase.originals.containsValue("native concurrent"), "CAS failure never removes a pre-existing first original");
        }
    }
    private static void canonicalPartition() throws Exception {
        ChatRecordChecks.reset(); e9 residual = ChatRecordChecks.row(322, 1, "same content");
        e9 canonical = ChatRecordDb.copy(residual);
        HostDirectory.db.seed("message_current", canonical, true);
        ChatRecordDb.partitionForTalker.put(canonical.field_talker, "message_current");
        try (var editing = new Editing()) {
            Object editable = invoke(editing.repository, "editableMessage", 322L, canonical.field_talker);
            ChatRecordDb.beforeCas = () -> canonical.field_content = "native canonical newer";
            Object result = editing.save(322, "stale replacement", "", invoke(editable, "getSnapshot"));
            check(!flag(result, "getSuccess") && canonical.field_content.equals("native canonical newer"), "Canonical partition conflict is rejected");
            check(residual.field_content.equals("same content") && ChatRecordDb.writes == 0 && ChatRecordDb.writeAttempts == 1 &&
                ChatRecordDb.writeTables.equals(List.of("fixture-account:message_current")), "CAS zero never falls back to default-table residual");
        }
    }
    private static void acquisitionAccountSwitch() throws Exception {
        for (boolean writer : new boolean[]{false, true}) {
            ChatRecordChecks.reset(); e9 old = ChatRecordChecks.row(323, 1, "account original");
            e9 other = ChatRecordDb.copy(old); ChatRecordDb.forAccount("second-account").seed("message", other, true);
            try (var editing = new Editing()) {
                Runnable change = () -> HostDirectory.switchAccount("second-account");
                if (writer) HostDirectory.writerLookup = change; else ChatRecordWrites.storageLookup = change;
                try {
                    check(!flag(editing.save(323, "never cross account", "", null), "getSuccess"), "Pre-CAS account switch reports failure, not false success");
                } catch (com.nice.mm.core.host.HostNotReadyException expected) { /* Explicit generation rejection. */ }
                check(ChatRecordDb.writes == 0 && old.field_content.equals("account original") && other.field_content.equals("account original"),
                    "Acquisition-time " + (writer ? "writer" : "storage") + " switch writes neither account");
                check(ChatRecordWrites.dataNotifications == 0 && ChatRecordWrites.messageNotifications == 0, "Stale generation cannot notify another account");
                check(editing.session.recoveryRequests[0] == 1, "Account replacement requests exactly one managed recovery");
                check(android.database.sqlite.SQLiteDatabase.originals.isEmpty(), "Definite pre-CAS account refusal leaves no false restore point");
            }
        }
    }
    private static void dirtyAndNotifications() throws Exception {
        ChatRecordChecks.reset(); e9 persisted = ChatRecordChecks.row(324, 1, "disk original");
        e9 detached = ChatRecordDb.copy(persisted); detached.field_content = "direct field only";
        var storage = ChatRecordWrites.storage();
        check(storage.Ic(324, detached) == 0 && persisted.field_content.equals("disk original"), "Direct native content field write is not dirty or persisted");
        detached.b1("setter content");
        check(storage.Ic(324, detached) == 1 && persisted.field_content.equals("setter content"), "Native double only persists dirty b1 content");
        ChatRecordChecks.reset(); persisted = ChatRecordChecks.row(325, 419430449, transfer("1.00"));
        persisted.field_status = 7; persisted.field_reserved = "keep native metadata";
        e9 sameAmount = ChatRecordChecks.row(326, 419430449, transfer("1.00"));
        var visible = ChatRecordWrites.bindVisible("message", persisted);
        var other = ChatRecordWrites.bindVisible("message", sameAmount);
        e9 originalVisible = visible.message;
        try (var editing = new Editing()) {
            Object result = editing.save(325, "12.30", "", editing.snapshot(325));
            check(flag(result, "getSuccess") && !flag(result, "getRequiresReload") && ChatRecordDb.writes == 1 && ChatRecordWrites.nativeSaveCalls == 0,
                "One content-only CAS, no second Ic/Qc write");
            check(originalVisible.field_content.equals(transfer("1.00")), "Production writer never mutates original visible native object");
            var event = ChatRecordWrites.events.get(0);
            check(event.message != persisted && event.message != originalVisible && event.message.o &&
                event.message.field_status == 7 && event.message.field_reserved.equals("keep native metadata"), "Notify uses fresh full decoded native object and b1 dirty state");
            check(visible.message == originalVisible, "Simulated native observer is queued rather than magic alias persistence");
            editing.session.settle();
            check(visible.message != originalVisible && visible.message.field_content.contains("￥12.30") && other.message.field_content.equals(transfer("1.00")),
                "Explicit native observer reloads only matching identity; same-amount other row unchanged");
            List<String> trace = ChatRecordDb.trace;
            check(trace.indexOf("convertFrom") < trace.indexOf("b1") && trace.indexOf("b1") < trace.indexOf("doNotify") &&
                trace.indexOf("doNotify") < trace.indexOf("Z0") && trace.indexOf("Z0") < trace.indexOf("mainReload:325"), "Native decode/setter/data/event/main reload order");
            Object expected = editing.snapshot(325);
            result = editing.save(325, "14.00", "", expected);
            visible.recycle(sameAmount); editing.session.settle();
            check(flag(result, "getSuccess") && visible.message.field_msgId == 326 && visible.message.field_content.equals(transfer("1.00")),
                "Queued native reload cannot overwrite a recycled row");
        }
    }
    private static void notifyFailureOnce() throws Exception {
        unknownCasOutcomes();
        for (boolean data : new boolean[]{false, true}) {
            ChatRecordChecks.reset(); e9 message = ChatRecordChecks.row(327, 419430449, transfer("1.00"));
            try (var editing = new Editing()) {
                if (data) ChatRecordWrites.dataNotifyFails = true; else ChatRecordWrites.notifyFails = true;
                Object result = editing.save(327, "2.00", "", null);
                check(flag(result, "getSuccess") && flag(result, "getRequiresReload") && ChatRecordDb.writes == 1 && ChatRecordWrites.nativeSaveCalls == 0,
                    "Notification failure preserves committed success and never causes second write");
                check(message.field_content.contains("￥2.00") && editing.session.errors.size() == 1, "Injected notification failure reported exactly once");
                editing.session.errors.clear();
            }
        }
        ChatRecordChecks.reset(); e9 message = ChatRecordChecks.row(328, 1, "initial");
        try (var editing = new Editing()) {
            ChatRecordDb.afterCas = () -> message.field_content = "native newer after commit";
            check(flag(editing.save(328, "our edit", "", null), "getSuccess"), "Committed write succeeds before later native content change");
            check(ChatRecordWrites.events.get(0).message.field_content.equals("native newer after commit"), "Fresh notification uses latest content, not a stale full native row");
            check(ChatRecordDb.writes == 1 && message.field_content.equals("native newer after commit"), "Notification is not a second persistence operation");
        }
    }
    private static void unknownCasOutcomes() throws Exception {
        for (boolean committed : new boolean[]{false, true}) {
            ChatRecordChecks.reset(); e9 persisted = ChatRecordChecks.row(339, 1, "unknown original");
            try (var editing = new Editing()) {
                Runnable failure = () -> { throw new IllegalStateException("unknown SQL boundary fixture"); };
                if (committed) ChatRecordDb.afterCas = failure; else ChatRecordDb.beforeCas = failure;
                Object result = editing.save(339, "possibly committed", "", null);
                check(!flag(result, "getSuccess"), "Unknown SQL outcome must not claim a confirmed successful save");
                check(android.database.sqlite.SQLiteDatabase.originals.containsValue("unknown original"),
                    "Once SQL invocation starts, an exception always retains the recoverable first original");
                check(ChatRecordDb.writeAttempts == 1 && ChatRecordDb.writes == (committed ? 1 : 0),
                    "Unknown SQL outcome never starts a retry or second write");
                check(persisted.field_content.equals(committed ? "possibly committed" : "unknown original"),
                    "SQL-boundary fixture distinguishes uncommitted and committed exceptions");
                check(editing.session.errors.size() == 1, "Unknown SQL outcome is reported exactly once");
                editing.session.errors.clear();
            }
        }
        for (int affected : new int[]{-1, 2}) {
            ChatRecordChecks.reset(); e9 message = ChatRecordChecks.row(341, 1, "abnormal count original");
            try (var editing = new Editing()) {
                ChatRecordDb.reportedCasResult = affected;
                Object result = editing.save(341, "possibly committed", "", null);
                check(!flag(result, "getSuccess") && android.database.sqlite.SQLiteDatabase.originals.containsValue("abnormal count original"),
                    "Noncanonical affected count is not a confirmed zero-row conflict and must retain first original: " + affected);
                check(ChatRecordDb.writeAttempts == 1 && ChatRecordDb.writes == 1 && ChatRecordWrites.messageNotifications == 0,
                    "Unexpected-count boundary is never retried or announced as a successful notification");
                ChatRecordDb.reportedCasResult = null;
                check(flag(editing.restore(341, editing.snapshot(341)), "getSuccess") && message.field_content.equals("abnormal count original"),
                    "Retained original after unexpected SQL count remains restorable");
            } finally { ChatRecordDb.reportedCasResult = null; }
        }
    }
    private static void previewAndJournalFailures() throws Exception {
        ChatRecordChecks.reset(); e9 initial = ChatRecordChecks.row(329, 1, "same original");
        try (var editing = new Editing()) {
            ChatRecordDb.beforePreview = () -> {
                e9 later = ChatRecordDb.copy(initial); later.field_msgId = 330; later.field_msgSvrId = 1330;
                later.field_content = "same original"; // Same content and same time: only latest message identity separates them.
                HostDirectory.db.seed("message", later, true);
            };
            check(flag(editing.save(329, "old row edit", "", null), "getSuccess"), "Main edit survives preview race");
            check(ChatRecordDb.previewWrites == 0 && ChatRecordDb.conversations.get(initial.field_talker).content.equals("same original"),
                "Atomic latest-identity predicate protects same-content/time newer message preview");
        }
        ChatRecordChecks.reset(); e9 message = ChatRecordChecks.row(331, 1, "original journal");
        try (var editing = new Editing()) {
            ChatRecordDb.failPreview = true;
            check(flag(editing.save(331, "edited", "", null), "getSuccess"), "Preview failure cannot turn committed save into failure");
            ChatRecordDb.failPreview = false; editing.session.errors.clear();
            android.database.sqlite.SQLiteDatabase.failDelete = true;
            check(flag(editing.restore(331, null), "getSuccess") && message.field_content.equals("original journal"), "Journal-delete failure cannot undo successful restore");
            check(android.database.sqlite.SQLiteDatabase.originals.containsValue("original journal"), "Failed original cleanup retains recoverable original");
            android.database.sqlite.SQLiteDatabase.failDelete = false; editing.session.errors.clear();
        }
        ChatRecordChecks.reset(); message = ChatRecordChecks.row(332, 1, "rollback original");
        try (var editing = new Editing()) {
            android.database.sqlite.SQLiteDatabase.failCommit = true;
            try { editing.save(332, "never committed", "", null); throw new AssertionError("Failed journal transaction allowed host write"); }
            catch (IllegalStateException expected) {
                check(ChatRecordDb.writes == 0 && android.database.sqlite.SQLiteDatabase.originals.isEmpty() &&
                    android.database.sqlite.SQLiteDatabase.rolledBack == 1, "Journal transaction failure rolls back before any host write");
            } finally { android.database.sqlite.SQLiteDatabase.failCommit = false; }
            check(android.database.sqlite.SQLiteDatabase.opened == android.database.sqlite.SQLiteDatabase.closed, "Journal connection closes on failure path");
        }
    }
    private static void saveRestoreCycles() throws Exception {
        ChatRecordChecks.reset(); e9 message = ChatRecordChecks.row(333, 1, "cycle original");
        try (var session = new ChatRecordChecks.Session()) {
            for (int cycle = 0; cycle < 20; cycle++) {
                session.set(ChatRecordChecks.EDIT, true); session.healthy(ChatRecordChecks.EDIT);
                Object repository = ChatRecordChecks.field(session.owner(ChatRecordChecks.EDIT), "repository");
                Object expected = invoke(invoke(repository, "editableMessage", 333L), "getSnapshot");
                check(flag(invoke(repository, "saveWithResult", 333L, "cycle " + cycle, "", expected), "getSuccess"), "Enabled generation actually saves in cycle " + cycle);
                session.settle(); expected = invoke(invoke(repository, "editableMessage", 333L), "getSnapshot");
                check(flag(invoke(repository, "restoreWithResult", 333L, expected), "getSuccess") && message.field_content.equals("cycle original"), "Same generation restores actual first original");
                session.settle(); session.set(ChatRecordChecks.EDIT, false);
                check(FloatingInstallerChecks.hooks.isEmpty() && android.database.sqlite.SQLiteDatabase.originals.isEmpty(), "Saved generation fully closes without pending originals");
            }
            check(ChatRecordDb.writes == 40 && ChatRecordWrites.nativeSaveCalls == 0, "20 real save/restore cycles have exactly 40 content writes");
        }
    }
    private static void transferMarkupAndFreshCapacity() throws Exception {
        ChatRecordChecks.reset();
        String memo = "<![CDATA[memo <title>￥1.00</title><fee>100</fee>]]>";
        e9 message = ChatRecordChecks.row(337, 419430449, transfer("1.00").replace("invoice 123", memo));
        try (var editing = new Editing()) {
            Object result = editing.save(337, "12.30", "", null);
            check(flag(result, "getSuccess"), "Transfer with literal tag-looking memo remains editable");
            Element parsed = xml(message.field_content);
            check(first(parsed, "title").equals("￥12.30") && first(parsed, "feedesc").equals("￥12.30"), "Real amount nodes change");
            check(message.field_content.contains(memo) && first(parsed, "pay_memo").equals("memo <title>￥1.00</title><fee>100</fee>"),
                "CDATA memo with fake amount tags is preserved byte-for-byte");
        }
        ChatRecordChecks.reset(); e9 oversized = ChatRecordChecks.row(338, 1, "before oversized native update");
        try (var editing = new Editing()) {
            ChatRecordDb.afterCas = () -> oversized.field_content = "x".repeat(512 * 1024 + 1);
            Object result = editing.save(338, "committed content", "", null);
            check(flag(result, "getSuccess") && flag(result, "getRequiresReload") && ChatRecordDb.writes == 1,
                "Post-commit oversized host content cannot cause duplicate write or false persistence failure");
            check(ChatRecordWrites.decodes == 0 && ChatRecordWrites.dataNotifications == 0,
                "Capacity checked before fresh native convertFrom, no oversized notification object allocated");
            check(!editing.session.errors.isEmpty() && editing.session.errors.size() <= 2 &&
                    editing.session.errors.stream().allMatch(failure -> failure instanceof IllegalStateException),
                "Fresh-row and auxiliary-preview capacity refusals are bounded and explicitly reported");
            editing.session.errors.clear();
        }
    }
    private static void cascadeConflictOriginals() throws Exception {
        for (boolean previous : new boolean[]{false, true}) {
            ChatRecordChecks.reset(); e9 original = ChatRecordChecks.row(335, 1, "B first original");
            ChatRecordChecks.row(336, 822083633, quote("A reply", 1335, 1, "B first original"));
            try (var editing = new Editing()) {
                if (previous) check(flag(editing.save(335, "B previously edited", "", null), "getSuccess"), "Pre-existing B backup created by real save");
                ChatRecordDb.afterCas = () -> ChatRecordDb.beforeCas = () -> original.field_content = "native concurrent B";
                check(flag(editing.save(336, "A changed", "cascade must conflict", null), "getSuccess"), "Main quote remains committed despite auxiliary cascade conflict");
                String backup = android.database.sqlite.SQLiteDatabase.originals.get("fixture-account:335");
                check(original.field_content.equals("native concurrent B"), "Cascade CAS does not overwrite newer B content");
                check(previous ? "B first original".equals(backup) : backup == null,
                    "Cascade failure removes only its new backup, preserves an existing first original");
                check(android.database.sqlite.SQLiteDatabase.originals.containsKey("fixture-account:336"), "Main successful edit retains its own original");
            }
        }
    }
    private static void concurrentJournalOwnership() throws Exception {
        for (boolean restoring : new boolean[]{false, true}) {
            ChatRecordChecks.reset(); e9 message = ChatRecordChecks.row(340, 1, "first original");
            try (var editing = new Editing()) {
                if (restoring) check(flag(editing.save(340, "before restore", "", null), "getSuccess"), "Prepare restorable edit");
                Object expected = editing.snapshot(340);
                Object store = ChatRecordChecks.field(editing.repository, "store");
                Object writer = ChatRecordChecks.field(editing.repository, "writer");
                Class<?> journalType = Class.forName("com.nice.mm.runtime.host.editmsg.MessageOriginals");
                var journalConstructor = journalType.getDeclaredConstructor(android.content.Context.class, store.getClass());
                journalConstructor.setAccessible(true);
                Object otherJournal = journalConstructor.newInstance(editing.session.app, store);
                var repositoryConstructor = editing.repository.getClass().getDeclaredConstructor(store.getClass(), journalType, writer.getClass());
                repositoryConstructor.setAccessible(true);
                Object otherRepository = repositoryConstructor.newInstance(store, otherJournal, writer);
                CountDownLatch entered = new CountDownLatch(1), release = new CountDownLatch(1), secondStarted = new CountDownLatch(1);
                Runnable pause = () -> {
                    if (!restoring) message.field_content = "native competing";
                    entered.countDown();
                    try { if (!release.await(5, TimeUnit.SECONDS)) throw new AssertionError("Journal interleave release timeout"); }
                    catch (InterruptedException failure) { Thread.currentThread().interrupt(); throw new AssertionError(failure); }
                };
                // Restore pauses AFTER its successful SQL but BEFORE original cleanup; the save
                // conflict pauses before SQL. A second journal instance must share the same lock.
                if (restoring) ChatRecordDb.afterCas = pause; else ChatRecordDb.beforeCas = pause;
                var first = new java.util.concurrent.FutureTask<Object>(() -> restoring
                    ? editing.restore(340, expected) : editing.save(340, "stale first edit", "", expected));
                var second = new java.util.concurrent.FutureTask<Object>(() -> {
                    secondStarted.countDown(); return invoke(otherRepository, "saveWithResult", 340L, "successful successor", "", null);
                });
                Thread firstWorker = new Thread(first, "edit-journal-first"), secondWorker = new Thread(second, "edit-journal-second");
                try {
                    firstWorker.start(); check(entered.await(5, TimeUnit.SECONDS), "First operation reached SQL while owning its journal");
                    secondWorker.start(); check(secondStarted.await(5, TimeUnit.SECONDS), "Successor worker started");
                    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
                    var threads = java.lang.management.ManagementFactory.getThreadMXBean();
                    boolean serialized = false;
                    while (!second.isDone() && System.nanoTime() < deadline) {
                        var info = threads.getThreadInfo(secondWorker.getId());
                        if (info != null && info.getThreadState() == Thread.State.BLOCKED && info.getLockOwnerId() == firstWorker.getId()) {
                            serialized = true; break;
                        }
                        Thread.yield();
                    }
                    check(serialized, "Save/restore must serialize the complete journal-CAS-cleanup operation, not only editor reads");
                    release.countDown();
                    check(flag(first.get(5, TimeUnit.SECONDS), "getSuccess") == restoring, "First result preserves CAS conflict/restore outcome");
                    check(flag(second.get(5, TimeUnit.SECONDS), "getSuccess"), "Serialized successor saves successfully");
                    check(message.field_content.equals("successful successor"), "Successor content remains persisted");
                    check(Objects.equals(android.database.sqlite.SQLiteDatabase.originals.get("fixture-account:340"),
                        restoring ? "first original" : "native competing"), "First cleanup cannot delete or reuse successor's only recovery point");
                    check(flag(editing.restore(340, editing.snapshot(340)), "getSuccess") &&
                        message.field_content.equals(restoring ? "first original" : "native competing"), "Successor's preserved original is actually restorable");
                } finally {
                    release.countDown(); firstWorker.join(6000); if (secondWorker.getState() != Thread.State.NEW) secondWorker.join(6000);
                    check(!firstWorker.isAlive() && !secondWorker.isAlive(), "Journal test workers exit on every path");
                    ChatRecordDb.beforeCas = ChatRecordDb.afterCas = null;
                }
            }
        }
    }
    private static void inFlightClose() throws Exception {
        ChatRecordChecks.reset(); e9 persisted = ChatRecordChecks.row(334, 1, "in-flight original");
        try (var session = new ChatRecordChecks.Session()) {
            session.set(ChatRecordChecks.EDIT, true); session.healthy(ChatRecordChecks.EDIT);
            Object runtime = session.owner(ChatRecordChecks.EDIT);
            Object repository = ChatRecordChecks.field(runtime, "repository");
            var activity = new android.app.Activity();
            var row = new android.view.View(activity); row.setTag(ChatRecordDb.copy(persisted));
            var menu = new kj5.i4(session.app);
            ChatRecordChecks.onMain(() -> {
                try { invoke(runtime, "add", menu, row); } catch (Exception failure) { throw new RuntimeException(failure); }
            });
            Object target = ChatRecordChecks.field(runtime, "binding");
            Object editable = invoke(repository, "editableMessage", 334L);
            check(target != null && editable != null, "Current native menu creates a valid runtime binding");
            CountDownLatch entered = new CountDownLatch(1), release = new CountDownLatch(1);
            int[] callbacks = {0};
            kotlin.jvm.functions.Function1<Object, kotlin.Unit> done = result -> { callbacks[0]++; return kotlin.Unit.INSTANCE; };
            ChatRecordDb.entered = entered; ChatRecordDb.release = release;
            try {
                invoke(runtime, "save", target, editable, "late stale edit", "", false, done);
                check(entered.await(5, TimeUnit.SECONDS), "Actual edit worker entered blocking query");
                session.values.put(com.nice.mm.core.feature.EditMessageSettings.ENABLED.id(), false);
                session.registry.apply(session.values, 3180); Handler.drain();
                check(!(Boolean) invoke(runtime, "cleanupComplete"), "Non-cooperative edit query cannot pretend cleanup finished");
                check(((com.nice.mm.core.lifecycle.ResourceBudget) ChatRecordChecks.field(session.services, "ownedHandles")).used(ChatRecordChecks.EDIT) > 0,
                    "In-flight edit remains charged after cancellation request");
                session.values.put(com.nice.mm.core.feature.EditMessageSettings.ENABLED.id(), true);
                session.registry.apply(session.values, 3180);
                check(!"ENABLED".equals(session.registry.states().get(ChatRecordChecks.EDIT)), "Old edit generation blocks premature reinstall");
                ChatRecordDb.entered = ChatRecordDb.release = null; release.countDown(); session.settle();
                check(persisted.field_content.equals("in-flight original") && ChatRecordDb.writes == 0 && callbacks[0] == 0,
                    "Closed worker cannot persist or deliver a saved callback after returning");
                check(android.database.sqlite.SQLiteDatabase.originals.isEmpty(), "Pre-write close creates no journal entry");
                session.errors.clear(); session.registry.apply(session.values, 3180); session.settle(); session.healthy(ChatRecordChecks.EDIT);
                check(session.owner(ChatRecordChecks.EDIT) != runtime, "Reopen after true worker exit obtains fresh edit owner");
            } finally { ChatRecordDb.entered = ChatRecordDb.release = null; release.countDown(); }
        }
    }
    public static void main(String[] args) throws Exception {
        String[] cases = {"prefix", "transfer-quote", "cross-chat", "typed-text", "validation", "nested-xml", "quote-chain", "snapshot", "cas-race", "partition", "account", "notify", "notify-failure", "preview-journal", "save-cycles", "transfer-markup-capacity", "cascade-conflict", "journal-concurrency", "in-flight-close"};
        for (String test : args.length == 0 ? cases : args) {
            switch (test) {
                case "prefix" -> outgoingGroupPrefix(); case "transfer-quote" -> quoteDoesNotCorruptTransfer();
                case "cross-chat" -> quoteDoesNotCrossConversation(); case "typed-text" -> typedText();
                case "validation" -> inputValidation(); case "nested-xml" -> nestedXml(); case "quote-chain" -> quoteChain();
                case "snapshot" -> openedSnapshot(); case "cas-race" -> casRace(); case "partition" -> canonicalPartition();
                case "account" -> acquisitionAccountSwitch(); case "notify" -> dirtyAndNotifications();
                case "notify-failure" -> notifyFailureOnce(); case "preview-journal" -> previewAndJournalFailures();
                case "save-cycles" -> saveRestoreCycles(); case "transfer-markup-capacity" -> transferMarkupAndFreshCapacity();
                case "cascade-conflict" -> cascadeConflictOriginals();
                case "journal-concurrency" -> concurrentJournalOwnership();
                case "in-flight-close" -> inFlightClose();
                default -> throw new IllegalArgumentException(test);
            }
            System.out.println("PASS edit boundary: " + test);
        }
        System.out.println("PASS edit repair checks; native/SQL/observer bodies are doubles, XML uses independent parser; assertions=" + ChatRecordChecks.assertions);
    }
}
