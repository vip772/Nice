package com.nice.mm.runtime.plugin;

import android.app.Application;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.host.HostNotReadyException;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import static com.nice.mm.runtime.host.HostDirectory.ScriptRoomName.*;
import static com.nice.mm.runtime.plugin.PluginCapabilitiesChecks.*;

/** The real compatibility prelude and owner; the DB/Cursors are deterministic test doubles. */
public final class PlGroupMembersChecks {
    private static final String SCHEMA_SQL = "PRAGMA table_info(chatroom)";
    private static final String SELECT_SQL = "SELECT substr(memberlist,1,262145),%s FROM chatroom WHERE chatroomname=? LIMIT 1";
    private static final String BLOB_SQL = "CASE WHEN typeof(roomdata)='blob' THEN substr(roomdata,1,262145) END";
    private static final String GROUP = "group@chatroom";

    private static byte[] field(int tag, byte[] bytes) {
        var out = new ByteArrayOutputStream();
        out.write(tag);
        int size = bytes.length;
        while (size >= 128) { out.write((size & 127) | 128); size >>>= 7; }
        out.write(size);
        out.writeBytes(bytes);
        return out.toByteArray();
    }
    private static byte[] text(int tag, String value) { return field(tag, value.getBytes(StandardCharsets.UTF_8)); }
    private static byte[] member(byte[]... fields) { return field(10, join(fields)); }
    private static byte[] join(byte[]... parts) {
        var out = new ByteArrayOutputStream();
        for (byte[] part : parts) out.writeBytes(part);
        return out.toByteArray();
    }
    private static void expect(String message, Work work) throws Throwable {
        try { work.run(); }
        catch (IllegalStateException | IllegalArgumentException expected) {
            if (!message.equals(expected.getMessage())) throw new AssertionError(expected);
            return;
        }
        throw new AssertionError("Expected refusal: " + message);
    }

    static void verify(FeatureContext feature, Path root, List<Throwable> errors) throws Throwable {
        byte[] packed = join(member(text(10,"one"), text(18,"other name")),
                member(text(10,"discard"), new byte[]{18, 100, 1}),
                field(26, new byte[]{1, 2, 3}),
                member(text(10,"  bob  ")),
                member(text(18,"same"), text(10,"old-id"), text(10,"same")),
                member(text(10,"\u3000\u00a0")), member(text(10,"bob")), new byte[]{10, (byte) 255});
        byte[] fullBlob = field(26, new byte[262140]);
        String fullText = ";".repeat(262141) + "one";
        String maxId = "i".repeat(512);
        var large = new StringBuilder();
        // 5040 IDs at weight 208, then 1 ID at weight 256 = exactly 1 MiB.
        for (int i = 0; i < 5040; i++) {
            String sequence = Integer.toString(i);
            large.append(sequence).append("x".repeat(24 - sequence.length())).append(';');
        }
        String manyIds = large.toString();
        String lastId = "z".repeat(48);
        byte[] last = member(text(10, lastId));
        PluginOwner owner = new PluginOwner(feature, new Application(), "pl-members", root, (id, state) -> {});
        gp0.j1.Database old = gp0.j1.STORE.f;
        gp0.j1.Database db = new gp0.j1.Database();
        gp0.j1.Database replacement = new gp0.j1.Database();
        replacement.scriptRoom = (sql, args) -> { throw new AssertionError("A different DB generation was queried"); };
        gp0.j1.STORE.f = db;
        AtomicInteger probes = new AtomicInteger(), selects = new AtomicInteger();
        boolean[] hasRoomData = {true}, swapOnSchema = {false};
        db.rows = List.<Object[]>of(new Object[]{";one; ;one"});
        db.scriptRoom = (sql, args) -> {
            if (SCHEMA_SQL.equals(sql)) {
                check(args.length == 0);
                probes.incrementAndGet();
                if (swapOnSchema[0]) gp0.j1.STORE.f = replacement;
                return hasRoomData[0] ? List.of(new Object[]{0,"memberlist"}, new Object[]{1,"ROOMDATA"})
                        : List.<Object[]>of(new Object[]{0,"memberlist"});
            }
            check(args.length == 1 && sql.equals(SELECT_SQL.formatted(hasRoomData[0] ? BLOB_SQL : "NULL")));
            selects.incrementAndGet();
            Object[] row = switch (args[0]) {
                case GROUP, "group@im.chatroom" -> new Object[]{";one;; two ;one; \t ;\u3000;\u00a0;", hasRoomData[0] ? packed : null};
                case "only-roomdata@chatroom" -> new Object[]{null, packed};
                case "empty@chatroom" -> new Object[]{null, null};
                case "missing@chatroom" -> null;
                case "max-size@chatroom" -> new Object[]{fullText, fullBlob};
                case "oversize-text@chatroom" -> new Object[]{fullText + ";", null};
                case "oversize-data@chatroom" -> new Object[]{"one", new byte[262145]};
                case "max-id@chatroom" -> new Object[]{maxId, member(text(10, " " + maxId + " "))};
                case "oversize-id@chatroom" -> new Object[]{maxId + "x", null};
                case "oversize-room-id@chatroom" -> new Object[]{null, member(text(10, maxId + "x"))};
                case "max-weight@chatroom" -> new Object[]{manyIds, join(last, last)};
                case "oversize-weight@chatroom" -> new Object[]{manyIds, join(last, member(text(10,"extra")))};
                case "account-change@chatroom" -> { db.accountValue = "new-account"; yield new Object[]{"one", null}; }
                default -> throw new AssertionError("Unexpected group lookup");
            };
            return row == null ? List.of() : List.<Object[]>of(row);
        };
        try {
            owner.start("""
                    nice.usePlCompatibility();
                    Object room(value) { return getGroupMemberList(value); }
                    Object plainMembers(value) { return nice.data().members(value); }
                    """);
            HostScriptChecks.awaitRunning(owner, errors);
            var data = bindTestDirectory(owner);
            work(owner, () -> {
                check(List.of().equals(owner.invoke("room", null, true, 2000)));
                check(List.of().equals(owner.invoke("room", "not-a-group", true, 2000)));
                check(probes.get() == 0 && selects.get() == 0 && db.accountReads == 0);
                db.accountValue = "";
                try { data.plGroupMemberList(GROUP); throw new AssertionError("Not-ready DB returned a roster"); }
                catch (HostNotReadyException expected) { check(probes.get() == 0); }
                db.accountValue = "account";
                List<String> expected = List.of("one", " two ", "bob", "same");
                Object detached = owner.invoke("room", GROUP, true, 2000);
                check(expected.equals(detached));
                check(((List<?>) detached).remove(0).equals("one"));
                check(expected.equals(owner.invoke("room", GROUP, true, 2000)));
                check(expected.equals(owner.invoke("room", "group@im.chatroom", true, 2000)));
                check(List.of("one","bob","same").equals(owner.invoke("room", "only-roomdata@chatroom", true, 2000)));
                check(List.of().equals(owner.invoke("room", "empty@chatroom", true, 2000)));
                check(List.of().equals(owner.invoke("room", "missing@chatroom", true, 2000)));
                hasRoomData[0] = false;
                check(List.of("one", " two ").equals(owner.invoke("room", GROUP, true, 2000)));
                check(List.of("", "one", " ", "one").equals(owner.invoke("plainMembers", GROUP, true, 2000)));
                hasRoomData[0] = true;
                check(data.plGroupMemberList("max-size@chatroom").equals(List.of("one")));
                expect("Room input capacity", () -> data.plGroupMemberList("oversize-text@chatroom"));
                expect("Room input capacity", () -> data.plGroupMemberList("oversize-data@chatroom"));
                check(data.plGroupMemberList("max-id@chatroom").equals(List.of(maxId)));
                expect("Room member identity capacity", () -> data.plGroupMemberList("oversize-id@chatroom"));
                expect("Room member identity capacity", () -> data.plGroupMemberList("oversize-room-id@chatroom"));
                List<String> full = data.plGroupMemberList("max-weight@chatroom");
                check(full.size() == 5041 && full.get(5040).equals(lastId));
                expect("Room member list capacity", () -> data.plGroupMemberList("oversize-weight@chatroom"));
                expect("Database or account changed during operation", () -> data.plGroupMemberList("account-change@chatroom"));
                db.accountValue = "account";
                check(db.closes == db.accountReads + probes.get() + selects.get() + 1);
            });
            int prior = selects.get();
            reject(() -> owner.synchronous("room", GROUP));
            check(selects.get() == prior);
            work(owner, () -> {
                swapOnSchema[0] = true;
                expect("Plugin database changed", () -> data.plGroupMemberList(GROUP));
                check(replacement.accountReads == 0 && selects.get() == prior);
                check(db.closes == db.accountReads + probes.get() + selects.get() + 1);
            });
            check(errors.isEmpty());
        } finally {
            gp0.j1.STORE.f = old;
            owner.close();
            HostScriptChecks.awaitOwnerExit(owner);
        }
        verifyDetails(feature, root, errors);
        verifyRosterInputs(feature, root, errors);
        System.out.println("PASS PL group member list: real interpreter, ordered union, old schema, corrupt entries, bounds, cursor/worker and account/DB checks (DB double)");
    }

    private static void verifyDetails(FeatureContext feature, Path root, List<Throwable> errors) throws Throwable {
        var ids = new ArrayList<>(List.of("raw", "empty", "aligned", "history", "friend", "missing", "account"));
        for (int i=0; i<60; i++) ids.add("member"+i);
        String memberlist = String.join(";", ids);
        var labels = new String[ids.size()]; Arrays.fill(labels, "");
        labels[0] = "Wrong raw"; labels[1] = "Wrong empty"; labels[2] = "Aligned";
        String aligned = String.join(";", labels);
        byte[] packed = join(member(text(10,"raw"),text(18," Raw ")),
                member(text(10,"empty"),text(18,"empty")), member(text(10,"room-only"),text(18,"Room only")));
        byte[] profile = PlContactProfileChecks.lv(2,"Same","Same"), tooBig = new byte[262145];
        String tooMany = String.join(";",java.util.stream.IntStream.range(0,2049).mapToObj(i->"id"+i).toList());
        var old=gp0.j1.STORE.f; var db=new gp0.j1.Database(); var replacement=new gp0.j1.Database();
        int[] batches={0}, scans={0}, single={0}; String[] mode={"normal"};
        gp0.j1.STORE.f=db;
        db.scriptRoom=(sql,args)->{
            scans[0]++;
            if (SCHEMA_SQL.equals(sql)) return mode[0].equals("old") ? List.<Object[]>of(new Object[]{0,"memberlist"})
                    : List.of(new Object[]{0,"memberlist"},new Object[]{1,"roomdata"});
            check(sql.contains("length(CAST(displayname AS BLOB))") && args.length==1);
            return switch(args[0]) {
                case GROUP -> List.<Object[]>of(new Object[]{memberlist,aligned,mode[0].equals("old")?null:packed});
                case "oversize@chatroom" -> List.<Object[]>of(new Object[]{tooMany,"",null});
                case "missing@chatroom" -> List.of();
                default -> throw new AssertionError("Unexpected roster");
            };
        };
        db.scriptContactList=(sql,args)->{
            batches[0]++;
            check(args.length>0 && args.length<=64 && sql.endsWith(") LIMIT "+(args.length+1)));
            check(sql.contains("SELECT i.reserved1 FROM img_flag") && !sql.contains("encryptUsername"));
            if(!Arrays.asList(args).contains("raw")) return List.of();
            if(mode[0].equals("swap")) gp0.j1.STORE.f=replacement;
            if(mode[0].equals("account")) db.accountValue="different";
            if(mode[0].equals("foreign")) return List.<Object[]>of(new Object[]{"foreign","","","","",null});
            return List.of(new Object[]{"account","Self","","self_alias","",profile},
                    new Object[]{"friend"," Nick ","Remark","friend_alias","",null},
                    new Object[]{"raw",mode[0].equals("long-field")?null:"Raw nick","Raw remark","raw_alias","avatar",
                            mode[0].equals("long-profile")?tooBig:null});
        };
        db.scriptContact=(sql,args)->{
            check(args.length==1 && sql.contains("CAST(conRemark AS BLOB)") && !sql.contains("lvbuff"));
            single[0]++;
            return switch(args[0]) {
                case "friend" -> List.<Object[]>of(new Object[]{" Nick ","Remark","friend_alias"});
                case "alias-only" -> List.<Object[]>of(new Object[]{"","","alias"});
                default -> List.of();
            };
        };
        var owner=new PluginOwner(feature,new Application(),"pl-member-details",root,(id,state)->{});
        String oldName=b41.u1.favoriteMemberName; b41.u1.favoriteMemberName=null;
        try {
            owner.start("nice.usePlCompatibility();\nvoid onLoad() {}\n");
            HostScriptChecks.awaitRunning(owner,errors);
            var data=bindTestDirectory(owner);
            reject(()->data.plGroupMemberDetails(GROUP,id->null));
            work(owner,()->{
                check(data.plGroupMemberDetails(null,id->null).isEmpty() && scans[0]==0);
                check(data.plGroupMemberDetails("missing@chatroom",id->null).isEmpty() && batches[0]==0);
                var rows=data.plGroupMemberDetails(GROUP,id->{
                    check(!List.of("raw","empty","aligned","room-only").contains(id));
                    return id.equals("history")?"Historical":null;
                });
                var expected=new ArrayList<>(ids); expected.add("room-only");
                check(rows.stream().map(row->row.get("wxid")).toList().equals(expected));
                check(batches[0]==2 && scans[0]==4);
                check(new ArrayList<>(rows.get(0).keySet()).equals(List.of("wxid","displayName","groupNick","groupNickName",
                        "rawGroupNickName","nickname","remarkName","customWxId","gender","province","city","region","avatarUrl")));
                check(rows.get(0).get("groupNickName").equals("Raw") && rows.get(0).get("avatarUrl").equals("avatar"));
                check(rows.get(1).get("rawGroupNickName").equals("") && rows.get(1).get("displayName").equals("empty"));
                check(rows.get(2).get("groupNick").equals("Aligned") && rows.get(3).get("groupNick").equals("Historical"));
                check(rows.get(4).get("displayName").equals("Remark ( Nick )") && rows.get(4).get("customWxId").equals("friend_alias"));
                check(rows.get(5).get("displayName").equals("missing") && rows.get(5).get("gender").equals(0));
                check(rows.get(6).get("gender").equals(2) && rows.get(6).get("region").equals("Same Same"));
                check(rows.get(rows.size()-1).get("displayName").equals("Room only"));
                rows.get(0).put("displayName","mutated"); b41.u1.favoriteMemberName=" Native Room ";
                var nativeRows=data.plGroupMemberDetails(GROUP,id->null);
                b41.u1.favoriteMemberName=null;
                check(nativeRows.get(0).get("displayName").equals("Raw") && nativeRows.get(1).get("displayName").equals("Native Room"));
                int before=batches[0];
                expect("Group member detail result capacity",()->data.plGroupMemberDetails("oversize@chatroom",id->null));
                check(before==batches[0]);
                mode[0]="long-profile"; expect("Group member detail profile input capacity",()->data.plGroupMemberDetails(GROUP,id->null));
                mode[0]="long-field"; expect("Script member field capacity",()->data.plGroupMemberDetails(GROUP,id->null));
                mode[0]="foreign"; expect("Group member detail identity",()->data.plGroupMemberDetails(GROUP,id->null));
                mode[0]="account"; expect("Database or account changed during operation",()->data.plGroupMemberDetails(GROUP,id->null));
                db.accountValue="account";
                mode[0]="old"; var oldRoom=data.plGroupMemberDetails(GROUP,id->null);
                check(oldRoom.size()==ids.size() && oldRoom.get(1).get("groupNick").equals("Wrong empty"));
                mode[0]="normal";
                int beforeNames=scans[0];
                check(data.plRoomName("　", "friend", GROUP_MEMBER, id->null).equals(""));
                check(data.plRoomName(GROUP, "", FRIEND_NAME, id->null).equals(""));
                check(data.plRoomName(GROUP, null, GROUP_NICK, id->null).equals(""));
                check(scans[0]==beforeNames && single[0]==0);
                check(data.plRoomName(GROUP,"raw",GROUP_MEMBER,id->{throw new AssertionError("Unneeded history");}).equals("Raw"));
                check(data.plRoomName(GROUP,"empty",GROUP_NICK,id->{throw new AssertionError("Explicit empty");}).equals(""));
                check(data.plRoomName(GROUP,"empty",GROUP_MEMBER,id->"Old empty").equals("Old empty"));
                check(data.plRoomName(GROUP,"history",GROUP_NICK,id->"Historical").equals("Historical"));
                check(data.plRoomName(GROUP,"history",GROUP_NICK,id->id).equals(""));
                check(single[0]==0);
                b41.u1.favoriteMemberName=" Native ";
                check(data.plRoomName(GROUP,"empty",GROUP_MEMBER,id->null).equals("Native"));
                b41.u1.favoriteMemberName=null;
                check(data.plRoomName(GROUP,"friend",FRIEND_DISPLAY,id->null).equals("Remark ( Nick )"));
                check(data.plRoomName(GROUP,"friend",FRIEND_NAME,id->null).equals("Remark ( Nick )"));
                check(data.plRoomName(null,"friend",FRIEND_NAME,id->null).equals("Remark"));
                check(data.plRoomName(null,"friend",FRIEND_DISPLAY,id->null).equals(" Nick "));
                check(data.plRoomName(null,"alias-only",FRIEND_NAME,id->null).equals("alias-only"));
                check(data.plRoomName(null,"alias-only",FRIEND_DISPLAY,id->null).equals("alias"));
                check(data.plRoomName("not-a-room","friend",FRIEND_DISPLAY,id->null).equals("Remark ( Nick )"));
                check(data.plRoomName(GROUP,"missing",GROUP_MEMBER,id->null).equals("missing"));
                mode[0]="swap"; expect("Plugin database changed",()->data.plGroupMemberDetails(GROUP,id->null));
                check(replacement.accountReads==0 && db.closes==db.accountReads+scans[0]+batches[0]+single[0]);
            });
            check(errors.isEmpty());
        } finally {
            b41.u1.favoriteMemberName=oldName; gp0.j1.STORE.f=old;
            owner.close(); HostScriptChecks.awaitOwnerExit(owner);
        }
        System.out.println("PASS PL roster and single names: 13 fields, bounded batches, all four fallback orders, empty vs missing, account/DB and cursor ownership; history and DB doubles, no public prelude");
    }

    private static void verifyRosterInputs(FeatureContext feature, Path root, List<Throwable> errors) throws Throwable {
        var previous = gp0.j1.STORE.f;
        var db = new gp0.j1.Database();
        var replacement = new gp0.j1.Database();
        gp0.j1.STORE.f = db;
        var owner = new PluginOwner(feature, new Application(), "pl-roster-input", root, (id, state) -> {});
        byte[] packed = join(member(text(10,"raw"),text(18,"\u3000Chosen\u00a0")),
                member(text(10,"empty"),text(18,"empty")), member(text(10,"past"),text(18,"Prior only")));
        byte[] maxBlob = field(26, new byte[262140]);
        String members = "raw;empty;aligned; \u3000trimmed ";
        String names = "Wrong;Wrong empty;Aligned;untrimmed key";
        String[] mode = {"normal"};
        int[] probes = {0}, startup = {0}, single = {0};
        db.scriptRoom = (sql,args) -> {
            if (SCHEMA_SQL.equals(sql)) {
                probes[0]++;
                if (mode[0].equals("swap")) gp0.j1.STORE.f = replacement;
                return mode[0].equals("old") ? List.<Object[]>of(new Object[]{0,"memberlist"})
                        : List.of(new Object[]{0,"memberlist"}, new Object[]{1,"roomdata"});
            }
            byte[] rowBlob = mode[0].equals("old") ? null : packed;
            if (args.length == 1) {
                single[0]++;
                check(sql.endsWith(" FROM chatroom WHERE chatroomname=? LIMIT 1"));
                return args[0].equals("unknown@chatroom") ? List.of() : List.<Object[]>of(new Object[]{members,names,rowBlob});
            }
            startup[0]++;
            check(args.length == 0 && sql.contains(" FROM rcontact r JOIN chatroom c ON c.rowid="));
            check(sql.contains("(r.username LIKE '%@chatroom' OR r.username LIKE '%@im.chatroom')") && sql.endsWith("LIMIT 513"));
            check(sql.contains("typeof(c.roomdata)") != mode[0].equals("old"));
            if (mode[0].equals("rows") || mode[0].equals("input")) {
                boolean many = mode[0].equals("rows");
                var rows = new ArrayList<Object[]>();
                for (int i = 0; i < (many ? 513 : 129); i++) {
                    rows.add(new Object[]{i + "@chatroom", "raw", "Value", many ? null : maxBlob});
                }
                return rows;
            }
            return List.of(new Object[]{GROUP,members,names,rowBlob},new Object[]{"aux@im.chatroom","raw","Other",null});
        };
        try {
            owner.start("nice.usePlCompatibility();");
            HostScriptChecks.awaitRunning(owner, errors);
            PluginData data = bindTestDirectory(owner);
            var directoryField = PluginData.class.getDeclaredField("directory"); directoryField.setAccessible(true);
            var directory = (com.nice.mm.runtime.host.HostDirectory) directoryField.get(data);
            work(owner, () -> {
                var rows = new java.util.LinkedHashMap<String, java.util.Map<String, String>>();
                directory.scriptVisitRosterNames(db,null,owner::check,rows::put);
                check(new ArrayList<>(rows.keySet()).equals(List.of(GROUP,"aux@im.chatroom")));
                var first = rows.get(GROUP);
                check(first.equals(java.util.Map.of("raw","Chosen","empty","","aligned","Aligned","trimmed","")));
                check(new ArrayList<>(first.keySet()).equals(List.of("raw","empty","aligned","trimmed")));
                check(!first.containsKey("past") && rows.get("aux@im.chatroom").get("raw").equals("Other"));
                check(probes[0] == 1 && startup[0] == 1 && single[0] == 0);
                first.clear(); rows.clear();
                directory.scriptVisitRosterNames(db,GROUP,owner::check,rows::put);
                check(rows.size() == 1 && rows.get(GROUP).get("raw").equals("Chosen"));
                rows.clear();
                directory.scriptVisitRosterNames(db,"unknown@chatroom",owner::check,rows::put);
                check(rows.isEmpty());
                mode[0] = "old";
                directory.scriptVisitRosterNames(db,null,owner::check,rows::put);
                check(rows.get(GROUP).get("raw").equals("Wrong") && rows.get(GROUP).get("empty").equals("Wrong empty"));
                mode[0] = "rows";
                expect("Room roster scan capacity", () -> directory.scriptVisitRosterNames(db,null,owner::check,(id, roster)->{}));
                mode[0] = "input";
                expect("Room roster scan input capacity", () -> directory.scriptVisitRosterNames(db,null,owner::check,(id, roster)->{}));
                mode[0] = "normal";
                expect("Plugin database changed", () -> directory.scriptVisitRosterNames(db,null,owner::check,(id, roster)->{
                    check(id.equals(GROUP)); gp0.j1.STORE.f = replacement;
                }));
                gp0.j1.STORE.f = db; mode[0] = "swap";
                int priorScans = startup[0];
                expect("Plugin database changed", () -> directory.scriptVisitRosterNames(db,null,owner::check,rows::put));
                check(startup[0] == priorScans && db.closes == db.accountReads + probes[0] + startup[0] + single[0]);
            });
            check(errors.isEmpty());
        } finally {
            gp0.j1.STORE.f = previous;
            owner.close(); HostScriptChecks.awaitOwnerExit(owner);
        }
        System.out.println("PASS PL roster history inputs: source group scan, current membership only, blank vs absent, old schema, row/input boundaries, ownership and DB cutover (DB ABI doubles)");
    }
}
