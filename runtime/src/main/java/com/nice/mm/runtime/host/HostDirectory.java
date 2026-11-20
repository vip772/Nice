package com.nice.mm.runtime.host;
import android.database.Cursor;
import com.nice.mm.runtime.config.ContactDirectoryProtocol;
import com.nice.mm.core.host.HostReflection;
import com.nice.mm.core.host.HostNotReadyException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Arrays;
/** Verified 3180 read-only account/contact/group adapter. No retained database or account data. */
public final class HostDirectory implements AutoCloseable {
    private final Method storage;
    private final Field database;
    private final Method query;
    private final Method memberName;
    private volatile boolean closed;
    public HostDirectory(ClassLoader loader) throws Exception {
        HostEnvironment.requireWorker();
        Class<?> kernel = Class.forName("gp0.j1", false, loader);
        memberName = HostReflection.findMethod(Class.forName("b41.u1", false, loader), "l", String.class, String.class);
        if (memberName.getReturnType() != String.class || !java.lang.reflect.Modifier.isStatic(memberName.getModifiers()))
            throw new NoSuchMethodException("Directory member name signature");
        storage = HostReflection.findMethod(kernel, "x");
        database = HostReflection.findField(storage.getReturnType(), "f");
        query = HostReflection.findMethod(database.getType(), "B", String.class, String[].class);
        if (query.getReturnType() != Cursor.class) throw new NoSuchMethodException("Directory query signature");
    }
    private String scalar(String sql, String argument, int maxChars) throws Exception {
        HostEnvironment.requireWorker();
        if (closed) throw new java.util.concurrent.RejectedExecutionException("Directory closed");
        if (argument == null || argument.length() > 512) throw new IllegalArgumentException("Directory argument budget");
        Object db = databaseIdentity();
        try (Cursor cursor = (Cursor) HostReflection.invoke(query, db, sql, new String[]{argument})) {
            if (cursor == null || !cursor.moveToFirst() || cursor.isNull(0)) return "";
            String value = cursor.getString(0);
            if (value != null && value.length() > maxChars) throw new IllegalStateException("Directory result budget");
            if (closed) throw new java.util.concurrent.RejectedExecutionException("Directory closed");
            return value == null ? "" : value;
        }
    }
    /** Worker-only identity snapshot. The payment lease retains only weak references. */
    public Object databaseIdentity() throws Exception {
        HostEnvironment.requireWorker();
        if (closed) throw new java.util.concurrent.RejectedExecutionException("Directory closed");
        Object accountStorage = HostReflection.invoke(storage, null);
        if (accountStorage == null) throw new HostNotReadyException();
        Object wrapper = database.get(accountStorage);
        if (wrapper == null) throw new HostNotReadyException();
        return wrapper;
    }
    /** Verified 3180 wrapper ownership, never invoked by a high-frequency hook. */
    public Object writeDatabaseIdentity() throws Exception {
        Object wrapper = databaseIdentity();
        String name = wrapper.getClass().getName();
        if (name.equals("kh5.z") || name.equals("b83.l")) {
            Object writable = HostReflection.findField(wrapper.getClass(), "a").get(wrapper);
            if (writable == null) throw new HostNotReadyException();
            return writable;
        }
        if (name.equals("kh5.b0")) {
            Object holder = HostReflection.findField(wrapper.getClass(), "b").get(wrapper);
            if (holder == null) throw new HostNotReadyException();
            Object primary = HostReflection.findField(holder.getClass(), "a").get(holder);
            Object writable = primary != null ? primary : HostReflection.findField(holder.getClass(), "b").get(holder);
            if (writable == null) throw new HostNotReadyException();
            return writable;
        }
        throw new IllegalStateException("Unsupported payment database wrapper");
    }
    /** Keyset pagination avoids rescanning an increasing OFFSET; one extra row proves more. */
    public record ContactPage(java.util.ArrayList<String> ids, java.util.ArrayList<String> names,
                              java.util.ArrayList<String> avatars, boolean more, String next) { }

    public ContactPage contactsAfter(String after) throws Exception {
        HostEnvironment.requireWorker();
        if (after == null || after.length() > ContactDirectoryProtocol.MAX_ID_CHARS)
            throw new IllegalArgumentException("Contact cursor budget");
        Object db = databaseIdentity();
        String sql = "SELECT substr(c.username,1,513),substr(CASE WHEN c.conRemark<>'' THEN c.conRemark ELSE c.nickname END,1,257),"
                + "substr((SELECT CASE WHEN i.reserved1<>'' THEN i.reserved1 ELSE i.reserved2 END FROM img_flag i WHERE i.username=c.username LIMIT 1),1,4096) "
                + "FROM rcontact c WHERE c.username>? AND ((c.type & 1)<>0 OR c.username IN (SELECT chatroomname FROM chatroom)) "
                + "AND substr(c.username,1,3)<>'gh_' AND c.username NOT IN ('filehelper','weixin','newsapp','fmessage','medianote','floatbottle') "
                + "ORDER BY c.username LIMIT 129";
        var ids = new java.util.ArrayList<String>();
        var names = new java.util.ArrayList<String>();
        var avatars = new java.util.ArrayList<String>();
        int bytes = 4096;
        boolean more = false;
        try (Cursor cursor = (Cursor) HostReflection.invoke(query, db, sql, new String[]{after})) {
            if (cursor == null) throw new IllegalStateException("Contact cursor unavailable");
            while (cursor.moveToNext()) {
                if (closed) throw new java.util.concurrent.RejectedExecutionException("Directory closed");
                String id = cursor.getString(0);
                if (id == null || id.isBlank() || id.length() > ContactDirectoryProtocol.MAX_ID_CHARS)
                    throw new IllegalStateException("Contact identity budget");
                String name = cursor.isNull(1) ? id : cursor.getString(1);
                if (name.isBlank()) name = id;
                if (name.length() > ContactDirectoryProtocol.MAX_NAME_CHARS)
                    name = name.substring(0, ContactDirectoryProtocol.MAX_NAME_CHARS);
                String avatar = cursor.isNull(2) ? "" : cursor.getString(2);
                int rowBytes = ContactDirectoryProtocol.parcelRowBytes(id, name, avatar);
                if (ids.size() == ContactDirectoryProtocol.MAX_PAGE_ITEMS ||
                        bytes + rowBytes > ContactDirectoryProtocol.MAX_PAGE_BYTES) {
                    more = true;
                    break;
                }
                ids.add(id);
                names.add(name);
                avatars.add(avatar);
                bytes += rowBytes;
            }
        }
        return new ContactPage(ids, names, avatars, more, ids.isEmpty() ? after : ids.get(ids.size() - 1));
    }
    public String groupForRow(String row) throws Exception {
        if (row == null || !row.matches("[0-9]{1,19}")) throw new IllegalArgumentException("Payment group row identity");
        return scalar("SELECT substr(chatroomname,1,513) FROM chatroom WHERE rowid=? LIMIT 1", row, 512);
    }
    public String account() throws Exception {
        String account = scalar("SELECT substr(value,1,513) FROM userinfo WHERE id=?", "2", 512);
        if (account.isBlank()) throw new HostNotReadyException();
        return account;
    }
    /** Bounded notification avatar URL from the same account database. */
    public String avatarUrl(String id) throws Exception {
        return scalar("SELECT substr(CASE WHEN reserved1<>'' THEN reserved1 ELSE reserved2 END,1,4097) FROM img_flag WHERE username=? LIMIT 1", id, 4096);
    }
    public String displayName(String id) throws Exception {
        String value = scalar("SELECT substr(CASE WHEN conRemark<>'' THEN conRemark ELSE nickname END,1,4097) FROM rcontact WHERE username=? LIMIT 1", id, 4096);
        return value.isBlank() || value.equals("null") ? id : value;
    }
    /** Same verified host display-name entry used by the source project, member first. */
    public String memberDisplayName(String group, String member) throws Exception {
        HostEnvironment.requireWorker();
        if (closed) throw new java.util.concurrent.RejectedExecutionException("Directory closed");
        if (group == null || member == null || group.length() > 512 || member.length() > 512)
            throw new IllegalArgumentException("Directory argument budget");
        String name = "";
        try { name = (String) HostReflection.invoke(memberName, null, member, group); }
        catch (Exception unavailable) { /* Source behavior: try persisted room names next. */ }
        if (name != null) name = name.trim();
        if (name != null && name.length() > 4096) throw new IllegalStateException("Directory result budget");
        if (closed) throw new java.util.concurrent.RejectedExecutionException("Directory closed");
        if (name != null && !name.isEmpty() && !name.equals(member)) return name;
        try { name = roomMemberName(group, member, true); }
        catch (IllegalArgumentException | java.util.concurrent.RejectedExecutionException capacity) { throw capacity; }
        catch (Exception unavailable) {
            // Older schemas can lack roomdata; the source retains aligned displayname fallback.
            name = roomMemberName(group, member, false);
        }
        return name.isEmpty() ? displayName(member) : name;
    }
    private String roomMemberName(String group, String member, boolean roomData) throws Exception {
        Object db = databaseIdentity();
        try (Cursor cursor = (Cursor) HostReflection.invoke(query, db,
                "SELECT " + (roomData ? "substr(roomdata,1,262145)" : "NULL")
                    + ",substr(memberlist,1,262145),substr(displayname,1,262145) FROM chatroom WHERE chatroomname=? LIMIT 1", new String[]{group})) {
            if (cursor == null || !cursor.moveToFirst()) return "";
            byte[] data = cursor.isNull(0) ? null : cursor.getBlob(0);
            String members = cursor.isNull(1) ? "" : cursor.getString(1);
            String names = cursor.isNull(2) ? "" : cursor.getString(2);
            String result = RoomMemberNames.resolve(data, members, names, member);
            if (closed) throw new java.util.concurrent.RejectedExecutionException("Directory closed");
            return result;
        }
    }
    public List<String> members(String talker) throws Exception {
        String value = scalar("SELECT substr(memberlist,1,262145) FROM chatroom WHERE chatroomname=?", talker, 256 * 1024);
        return List.copyOf(Arrays.asList(value.split(";", 1001)));
    }
    /** Current membership; SQL and retained text are bounded, no Cursor escapes. */
    public List<String> groups() throws Exception {
        HostEnvironment.requireWorker();
        if (closed) throw new java.util.concurrent.RejectedExecutionException("Directory closed");
        Object db = databaseIdentity();
        var result = new java.util.ArrayList<String>();
        int chars = 0;
        try (Cursor cursor = (Cursor) HostReflection.invoke(query, db,
                "SELECT substr(chatroomname,1,513) FROM chatroom LIMIT 513", new String[0])) {
            if (cursor == null) throw new IllegalStateException("Directory query unavailable");
            while (cursor.moveToNext()) {
                String id = cursor.isNull(0) ? "" : cursor.getString(0);
                if (id == null || id.isEmpty()) continue;
                if (id.length() > 512 || result.size() >= 512 || (chars += id.length()) > 256 * 1024)
                    throw new java.util.concurrent.RejectedExecutionException("Directory group budget");
                if (id.endsWith("@chatroom") || id.endsWith("@im.chatroom")) result.add(id);
            }
        }
        if (closed) throw new java.util.concurrent.RejectedExecutionException("Directory closed");
        return List.copyOf(result);
    }
    /** Bounded picker rows: group identifier and persisted title, never the full contacts table. */
    public List<java.util.Map<String, String>> analysisGroups(int maximum) throws Exception {
        HostEnvironment.requireWorker();
        if (closed) throw new java.util.concurrent.RejectedExecutionException("Directory closed");
        if (maximum < 1 || maximum > 200) throw new IllegalArgumentException("Analysis group capacity");
        Object db = databaseIdentity();
        String sql = "SELECT substr(username,1,513) AS talker,substr(CASE WHEN conRemark<>'' THEN conRemark ELSE nickname END,1,1025) AS title FROM rcontact WHERE username IN (SELECT chatroomname FROM chatroom) ORDER BY username LIMIT " + maximum;
        java.util.ArrayList<java.util.Map<String, String>> rows = new java.util.ArrayList<>();
        try (Cursor cursor = (Cursor) HostReflection.invoke(query, db, sql, new String[0])) {
            if (cursor == null) throw new IllegalStateException("Analysis group picker unavailable");
            int talker = cursor.getColumnIndexOrThrow("talker"), title = cursor.getColumnIndexOrThrow("title");
            while (cursor.moveToNext() && rows.size() < maximum) {
                String id = cursor.isNull(talker) ? "" : cursor.getString(talker);
                if (id.isBlank() || id.length() > 512 || !(id.endsWith("@chatroom") || id.endsWith("@im.chatroom"))) continue;
                String label = cursor.isNull(title) ? "" : cursor.getString(title);
                if (label.length() > 1024) label = label.substring(0, 1024);
                rows.add(java.util.Map.of("talker", id, "title", label.isBlank() ? id : label));
            }
        }
        if (closed) throw new java.util.concurrent.RejectedExecutionException("Directory closed");
        return List.copyOf(rows);
    }
    /** Screenshot picker friends use the verified normal-friend predicate; no avatar query or Cursor escapes. */
    public List<java.util.Map<String, String>> analysisFriends(int maximum) throws Exception {
        HostEnvironment.requireWorker();
        if (closed) throw new java.util.concurrent.RejectedExecutionException("Directory closed");
        if (maximum < 1 || maximum > 200) throw new IllegalArgumentException("Analysis friend capacity");
        Object db = databaseIdentity();
        String sql = "SELECT substr(r.username,1,513) AS talker,"
                + "substr(CASE WHEN r.conRemark<>'' THEN r.conRemark ELSE r.nickname END,1,257) AS title "
                + "FROM rcontact r WHERE r.verifyFlag=0 AND (r.type & 1)!=0 AND (r.type & 8)=0 AND (r.type & 32)=0 "
                + "AND (r.encryptUsername!='' OR r.username=(SELECT value FROM userinfo WHERE id=2)) "
                + "AND r.username NOT LIKE '%@chatroom' AND r.username NOT LIKE '%@im.chatroom' "
                + "AND r.username NOT LIKE 'gh!_%' ESCAPE '!' "
                + "AND r.username NOT IN ('filehelper','fmessage','tmessage','qqmail','weixin','floatbottle',"
                + "'medianote','newsapp','masssend','feedsapp','blogapp') ORDER BY r.username LIMIT " + maximum;
        java.util.ArrayList<java.util.Map<String, String>> rows = new java.util.ArrayList<>();
        try (Cursor cursor = (Cursor) HostReflection.invoke(query, db, sql, new String[0])) {
            if (cursor == null) throw new IllegalStateException("Analysis friend picker unavailable");
            int talker = cursor.getColumnIndexOrThrow("talker"), title = cursor.getColumnIndexOrThrow("title");
            while (cursor.moveToNext() && rows.size() < maximum) {
                if (closed) throw new java.util.concurrent.RejectedExecutionException("Directory closed");
                String id = cursor.isNull(talker) ? "" : cursor.getString(talker);
                if (id.isBlank() || id.length() > 512 || id.startsWith("gh_") || id.endsWith("chatroom")) continue;
                String label = cursor.isNull(title) ? "" : cursor.getString(title);
                if (label.length() > 256) label = label.substring(0, 256);
                rows.add(java.util.Map.of("talker", id, "title", label.isBlank() ? id : label));
            }
        }
        if (closed) throw new java.util.concurrent.RejectedExecutionException("Directory closed");
        return List.copyOf(rows);
    }
    /** Current group title from the account directory. */
    public String groupTitle(String talker) throws Exception {
        if (talker == null || talker.length() > 512 ||
                !(talker.endsWith("@chatroom") || talker.endsWith("@im.chatroom")))
            throw new IllegalArgumentException("Analysis group identity");
        return displayName(talker);
    }
    /** One bounded aggregate query for the report header. */
    public java.util.Map<String, Object> analysisSummary(String talker, long start, long end, String self) throws Exception {
        validateAnalysisRequest(talker, start, end, self);
        HostEnvironment.requireWorker();
        Object db = databaseIdentity();
        String sender = "CASE WHEN isSend=1 THEN ? WHEN instr(content, ':'||char(10))>0 THEN substr(content,1,instr(content,':'||char(10))-1) WHEN instr(content,':')>0 THEN substr(content,1,instr(content,':')-1) ELSE NULL END";
        String sql = "SELECT (SELECT COUNT(*) FROM message WHERE talker=?) AS historyTotal,"
                + "COUNT(*) AS periodTotal,COUNT(DISTINCT " + sender + ") AS speakers,"
                + "SUM(CASE WHEN content IS NOT NULL AND length(content)>0 THEN 1 ELSE 0 END) AS textCount,"
                + "SUM(CASE WHEN instr(content,'?')>0 OR instr(content,'？')>0 THEN 1 ELSE 0 END) AS questionCount,"
                + "SUM(CASE WHEN instr(content,'哈哈')>0 OR instr(content,'笑')>0 THEN 1 ELSE 0 END) AS laughCount,"
                + "COUNT(DISTINCT " + sender + ") AS activeMembers FROM message "
                + "WHERE talker=? AND type NOT IN (10000) AND createTime>=? AND createTime<=?";
        try (Cursor cursor = (Cursor) HostReflection.invoke(query, db, sql,
                new String[]{talker, self, self, talker, Long.toString(start), Long.toString(end)})) {
            if (cursor == null || !cursor.moveToFirst()) return java.util.Map.of();
            java.util.LinkedHashMap<String, Object> row = new java.util.LinkedHashMap<>();
            for (String name : new String[]{"historyTotal", "periodTotal", "speakers", "textCount", "questionCount", "laughCount", "activeMembers"}) {
                int index = cursor.getColumnIndexOrThrow(name);
                row.put(name, cursor.isNull(index) ? 0L : cursor.getLong(index));
            }
            return java.util.Map.copyOf(row);
        }
    }
    /** Top 50 ranked message senders, with identities and counts only. */
    public List<java.util.Map<String, Object>> analysisRanking(String talker, long start, long end, String self) throws Exception {
        validateAnalysisRequest(talker, start, end, self);
        HostEnvironment.requireWorker();
        Object db = databaseIdentity();
        String sender = "CASE WHEN isSend=1 THEN ? WHEN instr(content, ':'||char(10))>0 " +
                "THEN substr(content,1,instr(content,':'||char(10))-1) " +
                "WHEN instr(content,':')>0 THEN substr(content,1,instr(content,':')-1) ELSE NULL END";
        String sql = "SELECT " + sender + " AS sender,COUNT(*) AS cnt FROM message " +
                "WHERE talker=? AND type NOT IN (10000) AND createTime>=? AND createTime<=? " +
                "GROUP BY sender ORDER BY cnt DESC LIMIT 50";
        java.util.ArrayList<java.util.Map<String, Object>> rows = new java.util.ArrayList<>();
        try (Cursor cursor = (Cursor) HostReflection.invoke(query, db, sql,
                new String[]{self, talker, Long.toString(start), Long.toString(end)})) {
            if (cursor == null) throw new IllegalStateException("Analysis ranking unavailable");
            int senderIndex = cursor.getColumnIndexOrThrow("sender");
            int countIndex = cursor.getColumnIndexOrThrow("cnt");
            while (cursor.moveToNext() && rows.size() < 50) {
                String id = cursor.isNull(senderIndex) ? "" : cursor.getString(senderIndex);
                if (id == null || id.isBlank() || id.endsWith("@chatroom") || id.endsWith("@im.chatroom")) continue;
                rows.add(java.util.Map.of("sender", id, "count", Math.max(0, cursor.getInt(countIndex))));
            }
        }
        return List.copyOf(rows);
    }
    /** Bounded rows for frequency/activity calculations; content never exceeds 4096 chars per row. */
    public List<java.util.Map<String, Object>> analysisMessages(String talker, long start, long end, int limit) throws Exception {
        validateAnalysisRequest(talker, start, end, "");
        HostEnvironment.requireWorker();
        if (limit < 1 || limit > 1500) throw new IllegalArgumentException("Analysis row limit");
        Object db = databaseIdentity();
        String sql = "SELECT substr(content,1,4097) AS content,type,createTime,isSend FROM message " +
                "WHERE talker=? AND type=1 AND createTime>=? AND createTime<=? " +
                "ORDER BY createTime DESC LIMIT " + limit;
        java.util.ArrayList<java.util.Map<String, Object>> rows = new java.util.ArrayList<>();
        int totalChars = 0;
        try (Cursor cursor = (Cursor) HostReflection.invoke(query, db, sql,
                new String[]{talker, Long.toString(start), Long.toString(end)})) {
            if (cursor == null) throw new IllegalStateException("Analysis messages unavailable");
            int content = cursor.getColumnIndexOrThrow("content");
            int type = cursor.getColumnIndexOrThrow("type");
            int time = cursor.getColumnIndexOrThrow("createTime");
            int sent = cursor.getColumnIndexOrThrow("isSend");
            while (cursor.moveToNext()) {
                String text = cursor.isNull(content) ? "" : cursor.getString(content);
                if (text.length() > 4096 || (totalChars += text.length()) > 3 * 1024 * 1024)
                    throw new java.util.concurrent.RejectedExecutionException("Analysis text capacity");
                rows.add(java.util.Map.of("content", text, "type", cursor.getInt(type),
                        "time", cursor.getLong(time), "sent", cursor.getInt(sent)));
            }
        }
        return List.copyOf(rows);
    }
    private static void validateAnalysisRequest(String talker, long start, long end, String self) {
        if (talker == null || talker.length() > 512 ||
                !(talker.endsWith("@chatroom") || talker.endsWith("@im.chatroom")) ||
                start < 0 || end < start || end > System.currentTimeMillis() + 86400000L ||
                self == null || self.length() > 512)
            throw new IllegalArgumentException("Invalid analysis query");
    }
    @Override public void close() { closed = true; }
}
