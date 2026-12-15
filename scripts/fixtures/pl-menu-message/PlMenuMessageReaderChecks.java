package com.nice.mm.runtime.plugin;

import android.database.Cursor;
import android.os.Looper;
import android.view.View;
import bsh.Capabilities;
import bsh.Interpreter;
import com.tencent.mm.storage.e9;
import com.tencent.mm.storage.f9;
import com.tencent.mm.ui.chatting.viewitems.ps;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import me.hd.wauxv.data.bean.MsgInfoBean;
import t.mma.hooks.api.model.WeChatMessage;
import t.mma.hooks.api.model.WeChatQuoteMsg;
import t.mma.hooks.items.script.ScriptMessageBean;
import t.mma.hooks.items.script.ScriptQuoteMsgBean;

/** Production value/reader with exact declaration doubles. No user / device data. */
public final class PlMenuMessageReaderChecks {
    private static final String CHAT = "fixture@chatroom", SELF = "wxid_fixture_self";
    private static final long TIME = 1780000000000L;
    private static final String SOURCE = "<msgsource><atuserlist><![CDATA[wxid_fixture_self]]></atuserlist></msgsource>";
    private static final String[] BASIC = {"msgId", "msgSvrId", "type", "isSend", "createTime", "talker", "content"};
    private static final String[] FULL = {"msgId", "msgSvrId", "type", "status", "isSend", "createTime", "talker",
            "content", "imgPath", "reserved", "transContent", "flag", "msgSource", "lvBuffer"};

    private static final class Db implements qf5.k0 {
        String[] columns = FULL;
        Object[] row = {71L, 511L, 1, 4, 0, TIME, CHAT, "wxid_fixture_sender:\nbody from database", "rel-img", "extra",
                "translation", 7, "", SOURCE.getBytes(StandardCharsets.UTF_8), 1};
        final ArrayList<String> projections = new ArrayList<>();
        final LinkedHashMap<String, String> quoteSql = new LinkedHashMap<>();
        List<Object[]> scoped = List.of(), global = List.of(), millis = List.of(), seconds = List.of(), recent = List.of();
        int queries, closed, payloadReads;
        Runnable onRowClose;
        public Cursor B(String sql, String[] args) {
            check(Looper.myLooper() != Looper.getMainLooper(), "never query on UI");
            queries++;
            boolean meta = sql.endsWith(" WHERE 0");
            List<Object[]> result;
            if (meta) {
                check(args.length == 0, "schema-only arguments");
                result = List.of();
            } else if (sql.startsWith("SELECT name")) {
                check(args.length == 0, "bounded candidate tables");
                quoteSql.put("tables", sql);
                result = List.<Object[]>of(new Object[]{"message_1"});
            } else if (sql.contains("WHERE msgSvrId=?")) {
                check(args[0].equals("991"), "reference server ID, not local selected ID");
                if (args.length == 2) check(args[1].equals(CHAT), "scoped quote first");
                quoteSql.put(args.length == 2 ? "scoped" : "global", sql);
                result = args.length == 2 ? scoped : global;
            } else if (sql.contains(" caps AS ")) {
                check(args[0].equals(CHAT) && args[args.length-1].equals(CHAT), "fallback bound to quote conversation");
                if (args.length == 4) {
                    quoteSql.put("timed", sql);
                    boolean ms = Long.parseLong(args[1]) > 100_000_000_000L;
                    long time = ms ? TIME : TIME/1000, delta = ms ? 120000 : 120;
                    check(Long.parseLong(args[1]) == time-delta && Long.parseLong(args[2]) == time+delta, "both source time units");
                    result = ms ? millis : seconds;
                } else { quoteSql.put("recent", sql); result = recent; }
            } else {
                check(Arrays.equals(args,new String[]{"71", CHAT}), "based on local ID and talker, not position or raw body");
                projections.add(sql);
                result = row == null ? List.of() : List.<Object[]>of(row);
            }
            int[] at = {-1};
            return (Cursor) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{Cursor.class},
                    (proxy, method, values) -> {
                        if (method.getName().equals("close")) { closed++; if (!meta && onRowClose != null) onRowClose.run(); return null; }
                        if (method.getName().equals("getColumnNames")) return columns.clone();
                        if (method.getName().equals("moveToFirst")) { at[0] = 0; return !result.isEmpty(); }
                        if (method.getName().equals("moveToNext")) return ++at[0] < result.size();
                        int i = (Integer) values[0];
                        if (result.get(at[0]).length == 15 && (i == 7 || i == 8 || i == 9 || i == 10 || i == 12 || i == 13)) payloadReads++;
                        Object value = result.get(at[0])[i];
                        return switch(method.getName()) {
                            case "getLong" -> ((Number)value).longValue();
                            case "getInt" -> ((Number)value).intValue();
                            case "getString", "getBlob" -> value;
                            case "getType" -> value == null ? Cursor.FIELD_TYPE_NULL
                                    : value instanceof byte[] ? Cursor.FIELD_TYPE_BLOB : Cursor.FIELD_TYPE_STRING;
                            default -> throw new AssertionError(method.getName());
                        };
                    });
        }
    }
    private static void check(boolean valid,String meaning) { if (!valid) throw new AssertionError(meaning); }
    private static void valueAbi(WeChatMessage message) throws Exception {
        var bean = new ScriptMessageBean(message, null);
        check(bean instanceof MsgInfoBean && bean.getMessage() == message && bean.getStoredMessage() == message,
                "distinct stored value with original nominal ABI, no host object");
        check(bean.getMsgId() == 71 && bean.getMsgSvrId() == 511 && bean.getType().equals("1") && bean.getCreateTimeSeconds() == TIME/1000,
                "numeric fields, string type and seconds");
        check(bean.xml.equals("body from database") && bean.getSource().equals("message_db") && bean.getSender().equals("wxid_fixture_sender")
                && bean.getText().equals("body from database") && bean.isChatroom() && bean.isAtMe(), "stored group value semantics");
        check(!bean.toString().contains(CHAT) && !bean.toString().contains("body from database"), "safe diagnostic string");
        var outgoing = new ScriptMessageBean(new WeChatMessage(1,0,1,0,1,TIME,CHAT,"wxid_someone:\nself", "", "", "",0,"",SELF),null);
        check(outgoing.isSelf() && outgoing.getSender().equals(SELF), "outgoing uses account not group raw prefix");
        String imageXml = "<msg><img aeskey=\"fixture-key\" cdnthumburl=\"thumb\" cdnmidimgurl=\"mid\" cdnbigimgurl=\"big\" length=\"22\" /></msg>";
        var media = new ScriptMessageBean(new WeChatMessage(1,0,3,0,0,TIME,"wxid_peer",imageXml,"","","",0,"",SELF),null);
        check(media.isImage() && media.getImageMsg() instanceof MsgInfoBean.ImageMsg, "image value named ABI");
        var image = (MsgInfoBean.ImageMsg) media.getImageMsg();
        check(image.getThumbUrl().equals("thumb") && image.getKey().equals("fixture-key"), "image nested metadata preserved");
        var quote = ScriptQuoteMsgBean.Companion.from(new WeChatQuoteMsg("title","","original", "display",CHAT,1,"quotation",511,"q",TIME),"resolved");
        var quoted = new ScriptMessageBean(message,quote);
        check(((ScriptQuoteMsgBean) quoted.getQuoteMsg()).getSenderId().equals("resolved"), "pre-resolved quote is a detached value");
        Capabilities.setAccessibility(false);
        var shell = new Interpreter(); shell.setClassLoader(PlMenuMessageReaderChecks.class.getClassLoader()); shell.set("incoming", quoted);
        Object result = shell.eval("import me.hd.wauxv.data.bean.MsgInfoBean; import t.mma.hooks.items.script.ScriptMessageBean;"
                + "import t.mma.hooks.items.script.ScriptQuoteMsgBean; import t.mma.hooks.api.model.WeChatMessage; "
                + "MsgInfoBean base=incoming; ScriptMessageBean msg=incoming; WeChatMessage value=msg.getStoredMessage(); "
                + "ScriptQuoteMsgBean quote=msg.getQuoteMsg(); base.msgType + ':' + value.getMsgId() + ':' + quote.getSendTalker() + ':' + msg.getContent();");
        check("1:71:resolved:body from database".equals(result), "real BeanShell accepts typed imports, public fields and nested values");
    }
    private static Object[] quotedRow(long id, long server, int type, int sent, long time, String text, int admitted) {
        return new Object[]{id,server,type,sent,time,CHAT,text,admitted};
    }
    private static String quoteBody(long server, long time) {
        return "wxid_outer:\n<msg><appmsg><title>a reply</title><type>57</type><refermsg><type>1</type>"
                + "<fromusr>"+CHAT+"</fromusr><chatusr>wxid_xml_fallback</chatusr><content>exact quote</content>"
                + "<svrid>"+server+"</svrid><createtime>"+time+"</createtime></refermsg></appmsg></msg>";
    }
    private static void quoteCases(PlMenuMessageReader adapter, PlMenuMessageReader.Session session,
                                   PlMenuMessageReader.Stamp captured, Db db) throws Exception {
        db.row[2] = 822083633; // 3180 quote application message, not the referenced message type.
        db.row[7] = quoteBody(991, TIME/1000);
        var resolve = (java.util.concurrent.Callable<String>) () -> {
            var value = adapter.readMenu(session,captured,()->{});
            check(value != null && value.getMsgId()==71 && value.getQuoteMsg() instanceof ScriptQuoteMsgBean, "parse quote from a real stored reply");
            return ((ScriptQuoteMsgBean)value.getQuoteMsg()).getSenderId();
        };
        db.scoped = List.<Object[]>of(quotedRow(88,991,1,0,TIME,"wxid_scoped:\noriginal",1));
        db.global = List.<Object[]>of(quotedRow(89,991,1,1,TIME,"self storage",1));
        check(resolve.call().equals("wxid_scoped") && !db.quoteSql.containsKey("global"), "scoped exact beats global/self");
        db.scoped = List.of();
        check(resolve.call().equals(SELF), "global exact and outgoing account sender");
        db.global = List.of();
        var exact = quotedRow(91,0,0x10001,0,TIME/1000,"wxid_seconds:\nexact quote",1);
        db.millis = List.of(quotedRow(92,0,1,0,TIME,"wxid_near:\nnot matching",1),
                quotedRow(93,0,3,0,TIME,"wxid_image:\nexact quote",1),exact);
        db.seconds = List.<Object[]>of(exact);
        check(resolve.call().equals("wxid_seconds"), "content/type precedence, rounded seconds and duplicate key");
        db.millis = List.of(quotedRow(94,0,1,0,TIME,"wxid_a:\nexact quote",1), quotedRow(95,0,1,0,TIME,"wxid_b:\nexact quote",1));
        db.seconds = List.of();
        check(resolve.call().equals("wxid_xml_fallback"), "equal distance distinct IDs do not guess");
        db.millis = List.<Object[]>of(quotedRow(94,0,1,0,TIME,null,0));
        check(resolve.call().equals("wxid_xml_fallback"), "over-cap candidate set must not produce a partial winner");
        db.row[7] = quoteBody(0,0);
        db.recent = List.<Object[]>of(quotedRow(96,0,1,0,TIME,"wxid_recent:\nexact quote",1));
        check(resolve.call().equals("wxid_recent"), "untimed and content-bearing quote uses a unique recent candidate");
        db.row[2] = 1;
        db.row[7] = "wxid_fixture_sender:\nbody from database";
    }
    public static void main(String[] args) throws Exception {
        Looper.getMainLooper();
        var db = new Db(); var store = new f9(db); store.partition = "message_1";
        gp0.j1.service = new com.tencent.mm.plugin.messenger.foundation.h2(store);
        var adapter = new PlMenuMessageReader(PlMenuMessageReaderChecks.class.getClassLoader(),
                com.nice.mm.core.host.HostProfile.V8078_3180);
        check(adapter.epoch() == null, "no initialized account on UI");
        gp0.j1.m = new gp0.j1(); gp0.j1.m.d = new gp0.b0(db);
        var epoch = adapter.epoch();
        check(epoch != null && adapter.matches(epoch) && db.queries == 0, "field-only generation capture on UI");
        gp0.b0 initial = gp0.j1.m.d;
        gp0.j1.m.d = new gp0.b0(db);
        check(!adapter.matches(epoch), "same DB with a replaced account generation is stale");
        gp0.j1.m.d = initial;
        initial.f = new Db();
        check(!adapter.matches(epoch), "replaced DB on same account storage is stale");
        initial.f = db;
        var row = new View(); row.setTag(new Object());
        check(adapter.capture(row)==null, "unrelated tag ignored without a graph search");
        var nativeRow = new e9(); nativeRow.field_msgId = 71; nativeRow.field_msgSvrId = 511;
        nativeRow.field_createTime = TIME; nativeRow.field_talker = CHAT;
        row.setTag(new ps(nativeRow));
        var captured = adapter.capture(row);
        check(captured.id() == 71 && captured.talker().equals(CHAT) && db.queries==0, "menu thread takes only scalar identity");
        try { adapter.open(db,SELF); throw new AssertionError("UI storage open"); } catch (IllegalStateException expected) { }
        nativeRow.field_msgId = 722;
        var worker = Executors.newSingleThreadExecutor();
        try { worker.submit(() -> {
            var session=adapter.open(db,SELF); check(session!=null,"store matches owner DB");
            var entered = new AtomicInteger();
            var value = adapter.read(session,captured,entered::incrementAndGet);
            check(entered.get()==3 && value != null && value.getMsgSource().equals(SOURCE)
                    && value.imagePath.equals("rel-img") && value.reserved.equals("extra") && value.flag==7
                    && value.translatedContent.equals("translation"), "fields and bounded lvbuffer fallback");
            valueAbi(value);
            quoteCases(adapter,session,captured,db);
            int before = db.payloadReads;
            db.row[14] = 0;
            check(adapter.read(session,captured,()->{})==null && db.payloadReads==before, "Java rejects oversized result before materialization");
            db.row[14]=1; db.row[5]=TIME+1;
            check(adapter.read(session,captured,()->{})==null && db.payloadReads==before,"same ID wrong time rejected");
            db.row[5]=TIME; db.row[1]=512L;
            check(adapter.read(session,captured,()->{})==null,"server ID swap rejected");
            db.row[1]=511L;
            db.onRowClose=()->store.r=new Db();
            check(adapter.read(session,captured,()->{})==null,"DB changed while row is open");
            store.r=db; db.onRowClose=null;
            store.partition="message_bad\";";
            int n=db.queries;
            check(adapter.read(session,captured,()->{})==null && db.queries==n,"unsafe partition cannot reach SQL");
            store.partition="message"; db.columns=BASIC;
            db.row = new Object[]{71L,511L,1,0,0,TIME,CHAT,"wxid_fixture_sender:\nbody from database",null,null,null,0,null,null,1};
            var older = adapter.read(session,captured,()->{});
            check(older!=null && older.msgSource.isEmpty() && older.imagePath.isEmpty(),"optional columns can be absent");
            var replaced = new f9(db); gp0.j1.service = new com.tencent.mm.plugin.messenger.foundation.h2(replaced);
            n=db.queries; check(adapter.read(session,captured,()->{})==null && n==db.queries,"storage generation replaced");
            gp0.j1.service=new com.tencent.mm.plugin.messenger.foundation.h2(store);
            try { adapter.read(session,captured,()-> {throw new java.util.concurrent.RejectedExecutionException();});
                  throw new AssertionError("late work accepted"); }
            catch(java.util.concurrent.RejectedExecutionException expected) { check(n==db.queries,"no query for invalidated worker"); }
            check(db.queries==db.closed,"all result/schema cursors are closed");
            Files.writeString(Path.of(args[0]),db.projections.get(0));
            Files.writeString(Path.of(args[1]),db.projections.get(db.projections.size()-1));
            for (var sql : db.quoteSql.entrySet())
                Files.writeString(Path.of(args[0]).resolveSibling("quote-"+sql.getKey()+".sql"),sql.getValue());
            return null;
        }).get(30,java.util.concurrent.TimeUnit.SECONDS); } finally { worker.shutdownNow(); }
        System.out.println("PASS message row snapshot, typed BeanShell values, image and quote DTO, read-only worker, cursor close and DB generation checks (explicit host doubles)");
    }
}
