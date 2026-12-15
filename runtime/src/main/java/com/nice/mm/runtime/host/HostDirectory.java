package com.nice.mm.runtime.host;
import android.database.Cursor;
import com.nice.mm.runtime.config.ContactDirectoryProtocol;
import com.nice.mm.runtime.config.EmojiChoiceProtocol;
import com.nice.mm.core.host.HostReflection;
import com.nice.mm.core.host.HostNotReadyException;
import com.nice.mm.core.host.HostProfile;
import com.nice.mm.core.realtail.GroupRealNameTailContactProfile;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Arrays;
/** Profile-bound account/contact/group queries. No retained database or account data. */
public final class HostDirectory implements AutoCloseable {
    private final HostProfile profile;
    private final Method storage;
    private final Field database;
    private final Method query;
    private final Method memberName;
    private volatile boolean closed;
    public HostDirectory(ClassLoader loader) throws Exception {
        this(loader, HostProfile.V8078_3180);
    }
    public HostDirectory(ClassLoader loader, HostProfile profile) throws Exception {
        HostEnvironment.requireWorker();
        this.profile = profile;
        String kernelName;
        String memberOwner;
        String memberMethod;
        switch (profile) {
            case V8078_3180 -> {
                kernelName = "gp0.j1";
                memberOwner = "b41.u1";
                memberMethod = "l";
            }
            case V8080_3220 -> {
                // Reviewed core-storage getter/field and member-first room-name lookup.
                // Both table schemas and roomdata's member(1)/id(1)/name(2) layout are retained.
                kernelName = "zp0.j1";
                memberOwner = "w41.v1";
                memberMethod = "m";
            }
            default -> throw new UnsupportedOperationException("Directory profile unsupported");
        }
        Class<?> kernel = Class.forName(kernelName, false, loader);
        memberName = HostReflection.findMethod(Class.forName(memberOwner, false, loader), memberMethod, String.class, String.class);
        if (memberName.getReturnType() != String.class || !java.lang.reflect.Modifier.isStatic(memberName.getModifiers()))
            throw new NoSuchMethodException("Directory member name signature");
        storage = HostReflection.findMethod(kernel, "x");
        database = HostReflection.findField(storage.getReturnType(), "f");
        query = HostReflection.findMethod(database.getType(), "B", String.class, String[].class);
        if (query.getReturnType() != Cursor.class) throw new NoSuchMethodException("Directory query signature");
        if (profile == HostProfile.V8080_3220
                && (!java.lang.reflect.Modifier.isStatic(storage.getModifiers())
                || !storage.getReturnType().getName().equals("zp0.b0")
                || !database.getType().getName().equals("gg5.k0")
                || java.lang.reflect.Modifier.isStatic(database.getModifiers())
                || java.lang.reflect.Modifier.isStatic(query.getModifiers())))
            throw new NoSuchMethodException("Directory 8080 storage signature");
    }
    private String scalar(String sql, String argument, int maxChars) throws Exception {
        HostEnvironment.requireWorker();
        if (closed) throw new java.util.concurrent.RejectedExecutionException("Directory closed");
        if (argument == null || argument.length() > 512) throw new IllegalArgumentException("Directory argument budget");
        return scalar(databaseIdentity(), sql, argument, maxChars);
    }
    private String scalar(Object db, String sql, String argument, int maxChars) throws Exception {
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
    /** Profile-specific wrapper ownership, never invoked by a high-frequency hook. */
    public Object writeDatabaseIdentity() throws Exception {
        Object wrapper = databaseIdentity();
        String name = wrapper.getClass().getName();
        boolean modern = profile == HostProfile.V8080_3220;
        if (modern ? name.equals("ai5.b0") : name.equals("kh5.z") || name.equals("b83.l")) {
            Object writable = HostReflection.findField(wrapper.getClass(), "a").get(wrapper);
            if (writable == null) throw new HostNotReadyException();
            return writable;
        }
        if (modern ? name.equals("ai5.d0") : name.equals("kh5.b0")) {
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
                              java.util.ArrayList<String> avatars, boolean more, String next,
                              java.util.ArrayList<String> searchAliases, java.util.ArrayList<String> officials,
                              java.util.ArrayList<String> labels, java.util.ArrayList<String> labelCounts) { }

    public ContactPage contactsAfter(String after) throws Exception { return contactsAfter(after, false); }

    /** Notification scope alone includes official accounts and bounded search-only metadata. */
    public ContactPage contactsAfter(String after, boolean notification) throws Exception {
        HostEnvironment.requireWorker();
        if (after == null || after.length() > ContactDirectoryProtocol.MAX_ID_CHARS)
            throw new IllegalArgumentException("Contact cursor budget");
        Object db = databaseIdentity();
        String sql = "SELECT substr(c.username,1,513),substr(CASE WHEN c.conRemark<>'' THEN c.conRemark ELSE c.nickname END,1,257),"
                + "substr((SELECT CASE WHEN i.reserved1<>'' THEN i.reserved1 ELSE i.reserved2 END FROM img_flag i WHERE i.username=c.username LIMIT 1),1,4096) "
                + "FROM rcontact c WHERE c.username>? AND ((c.type & 1)<>0 OR c.username IN (SELECT chatroomname FROM chatroom)) "
                + "AND substr(c.username,1,3)<>'gh_' AND c.username NOT IN ('filehelper','weixin','newsapp','fmessage','medianote','floatbottle') "
                + "ORDER BY c.username LIMIT 129";
        String notificationSql = "SELECT substr(c.username,1,513),substr(CASE WHEN c.conRemark<>'' THEN c.conRemark ELSE c.nickname END,1,257),"
                + "substr((SELECT CASE WHEN i.reserved1<>'' THEN i.reserved1 ELSE i.reserved2 END FROM img_flag i WHERE i.username=c.username LIMIT 1),1,4096),"
                + "substr(c.conRemark,1,257),substr(c.nickname,1,257),substr(c.alias,1,257),"
                + "CASE WHEN substr(c.username,1,3)='gh_' OR COALESCE(c.verifyFlag,0)<>0 THEN '1' ELSE '0' END "
                + "FROM rcontact c WHERE c.username>? AND ((c.verifyFlag=0 "
                + "AND c.username NOT LIKE '%@chatroom' AND c.username NOT LIKE '%@im.chatroom' "
                + "AND c.username NOT LIKE 'gh!_%' ESCAPE '!' "
                + "AND c.username NOT IN ('filehelper','fmessage','tmessage','qqmail','weixin','floatbottle',"
                + "'medianote','medianote@chatroom','newsapp','masssend','feedsapp','blogapp') "
                + "AND (c.encryptUsername<>'' OR c.username=(SELECT value FROM userinfo WHERE id=2)) "
                + "AND (c.type & 1)<>0 AND (c.type & 8)=0 AND (c.type & 32)=0) "
                + "OR c.username LIKE '%@openim' OR LOWER(COALESCE(c.username,'')) LIKE '%clawbot%' "
                + "OR LOWER(COALESCE(c.alias,'')) LIKE '%clawbot%' OR LOWER(COALESCE(c.conRemark,'')) LIKE '%clawbot%' "
                + "OR LOWER(COALESCE(c.nickname,'')) LIKE '%clawbot%' "
                + "OR c.username LIKE '%@chatroom' OR c.username LIKE '%@im.chatroom' "
                + "OR c.username LIKE 'gh!_%' ESCAPE '!' OR COALESCE(c.verifyFlag,0)<>0) "
                + "ORDER BY c.username LIMIT 129";
        if (notification) sql = notificationSql;
        var ids = new java.util.ArrayList<String>();
        var names = new java.util.ArrayList<String>();
        var avatars = new java.util.ArrayList<String>();
        var aliases = new java.util.ArrayList<String>();
        var officials = new java.util.ArrayList<String>();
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
                if (name.length() > ContactDirectoryProtocol.MAX_NAME_CHARS) {
                    int end = ContactDirectoryProtocol.MAX_NAME_CHARS;
                    if (Character.isHighSurrogate(name.charAt(end - 1))
                            && Character.isLowSurrogate(name.charAt(end))) end--;
                    name = name.substring(0, end);
                }
                String avatar = cursor.isNull(2) ? "" : cursor.getString(2);
                // SQLite substr counts code points; the Parcel/cache limits count UTF-16 units.
                if (avatar.length() > ContactDirectoryProtocol.MAX_AVATAR_CHARS) {
                    int end = ContactDirectoryProtocol.MAX_AVATAR_CHARS;
                    if (Character.isHighSurrogate(avatar.charAt(end - 1))
                            && Character.isLowSurrogate(avatar.charAt(end))) end--;
                    avatar = avatar.substring(0, end);
                }
                var rowAliases = notification ? ContactDirectoryProtocol.searchAliases(
                        cursor.getString(3), cursor.getString(4), cursor.getString(5)) : java.util.List.<String>of();
                int rowBytes = notification ? ContactDirectoryProtocol.notificationRowBytes(id, name, avatar, rowAliases)
                        : ContactDirectoryProtocol.parcelRowBytes(id, name, avatar);
                if (ids.size() == ContactDirectoryProtocol.MAX_PAGE_ITEMS ||
                        bytes + rowBytes > ContactDirectoryProtocol.MAX_PAGE_BYTES) {
                    more = true;
                    break;
                }
                ids.add(id);
                names.add(name);
                avatars.add(avatar);
                if (notification) {
                    for (int index = 0; index < ContactDirectoryProtocol.MAX_SEARCH_ALIASES; index++)
                        aliases.add(index < rowAliases.size() ? rowAliases.get(index) : "");
                    officials.add(cursor.getString(6));
                }
                bytes += rowBytes;
            }
        }
        var labels = new java.util.ArrayList<String>();
        var labelCounts = new java.util.ArrayList<String>();
        if (notification) {
            var pageLabels = contactLabels(ids);
            int packedBytes = 4096;
            int count = 0;
            for (; count < ids.size(); count++) {
                var rowLabels = pageLabels.getOrDefault(ids.get(count), java.util.List.of());
                var rowAliases = aliases.subList(count * ContactDirectoryProtocol.MAX_SEARCH_ALIASES,
                        (count + 1) * ContactDirectoryProtocol.MAX_SEARCH_ALIASES);
                int rowBytes = ContactDirectoryProtocol.notificationRowBytes(ids.get(count), names.get(count),
                        avatars.get(count), rowAliases, rowLabels);
                if (packedBytes + rowBytes > ContactDirectoryProtocol.MAX_PAGE_BYTES) break;
                labels.addAll(rowLabels);
                labelCounts.add(Integer.toString(rowLabels.size()));
                packedBytes += rowBytes;
            }
            if (count < ids.size()) {
                if (count == 0) throw new IllegalStateException("Contact label page capacity");
                more = true;
                ids.subList(count, ids.size()).clear();
                names.subList(count, names.size()).clear();
                avatars.subList(count, avatars.size()).clear();
                aliases.subList(count * ContactDirectoryProtocol.MAX_SEARCH_ALIASES, aliases.size()).clear();
                officials.subList(count, officials.size()).clear();
            }
        }
        if (closed) throw new java.util.concurrent.RejectedExecutionException("Directory closed");
        return new ContactPage(ids, names, avatars, more, ids.isEmpty() ? after : ids.get(ids.size() - 1),
                aliases, officials, labels, labelCounts);
    }

    /** Optional label metadata follows the source picker fallback; identity and capacity errors still fail closed. */
    private java.util.Map<String, List<String>> contactLabels(List<String> ids) throws Exception {
        if (ids.isEmpty()) return java.util.Map.of();
        Object db = databaseIdentity();
        Cursor labelCursor;
        try {
            labelCursor = (Cursor) HostReflection.invoke(query, db,
                    "SELECT labelID,substr(labelName,1,129) FROM ContactLabel LIMIT 513", new String[0]);
        } catch (Exception unavailable) { return java.util.Map.of(); }
        if (labelCursor == null) return java.util.Map.of();
        var directory = new java.util.HashMap<String, String>();
        try (Cursor cursor = labelCursor) {
            int count = 0;
            while (cursor.moveToNext()) {
                if (closed) throw new java.util.concurrent.RejectedExecutionException("Directory closed");
                if (++count > ContactDirectoryProtocol.MAX_LABELS) throw new IllegalStateException("Contact label capacity");
                String id = cursor.getString(0);
                String name = cursor.getString(1);
                if (id == null || id.isBlank()) continue;
                if (id.length() > 32 || directory.containsKey(id)) throw new IllegalStateException("Contact label identity");
                if (name == null || name.isBlank()) name = id;
                if (!ContactDirectoryProtocol.validLabel(name)) throw new IllegalStateException("Contact label text capacity");
                directory.put(id, name);
            }
        }
        if (directory.isEmpty()) return java.util.Map.of();
        String placeholders = String.join(",", java.util.Collections.nCopies(ids.size(), "?"));
        Cursor contactCursor;
        try {
            contactCursor = (Cursor) HostReflection.invoke(query, db,
                    "SELECT username,substr(contactLabelIds,1,4097) FROM rcontact WHERE username IN ("
                            + placeholders + ") LIMIT 129", ids.toArray(new String[0]));
        } catch (Exception unavailable) { return java.util.Map.of(); }
        if (contactCursor == null) return java.util.Map.of();
        var requested = new java.util.HashSet<>(ids);
        var result = new java.util.HashMap<String, List<String>>();
        try (Cursor cursor = contactCursor) {
            while (cursor.moveToNext()) {
                if (closed) throw new java.util.concurrent.RejectedExecutionException("Directory closed");
                String id = cursor.getString(0);
                String labelIds = cursor.isNull(1) ? "" : cursor.getString(1);
                if (!requested.contains(id) || result.containsKey(id) || labelIds.length() > ContactDirectoryProtocol.MAX_LABEL_IDS_CHARS)
                    throw new IllegalStateException("Contact label row capacity");
                var rowLabels = new java.util.LinkedHashSet<String>();
                for (String labelId : labelIds.split(",")) {
                    String name = directory.get(labelId.trim());
                    if (name != null) rowLabels.add(name);
                }
                result.put(id, List.copyOf(rowLabels));
            }
        }
        return result;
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
    public record ScriptAccount(String id, String alias) {}
    /** Account and its independent custom ID from the same read-only database statement. */
    public ScriptAccount scriptAccountAlias() throws Exception {
        Object db = databaseIdentity();
        String sql = "SELECT (SELECT substr(value,1,513) FROM userinfo WHERE id=? LIMIT 1), "
                + "(SELECT substr(value,1,513) FROM userinfo WHERE id=? LIMIT 1)";
        try (Cursor cursor = (Cursor) HostReflection.invoke(query, db, sql, new String[]{"2", "42"})) {
            if (cursor == null || !cursor.moveToFirst()) throw new HostNotReadyException();
            String id = cursor.isNull(0) ? "" : cursor.getString(0);
            String alias = cursor.isNull(1) ? "" : cursor.getString(1);
            if (id.length() > 512 || alias.length() > 512) throw new IllegalStateException("Directory result budget");
            if (closed) throw new java.util.concurrent.RejectedExecutionException("Directory closed");
            return new ScriptAccount(id, alias);
        }
    }
    private static final String BIG_AVATAR_SQL = "SELECT substr(CASE WHEN reserved1<>'' THEN reserved1 ELSE reserved2 END,1,4097) FROM img_flag WHERE username=? LIMIT 1";
    private static final String SMALL_AVATAR_SQL = "SELECT substr(CASE WHEN reserved2<>'' THEN reserved2 ELSE reserved1 END,1,4097) FROM img_flag WHERE username=? LIMIT 1";

    /** Bounded notification avatar URL from the same account database. */
    public String avatarUrl(String id) throws Exception {
        return scalar(BIG_AVATAR_SQL, id, 4096);
    }
    /** Select just one persisted URL; do not download, normalize or expose the backing row. */
    public String scriptAvatarUrl(Object expectedDb, String id, boolean big) throws Exception {
        Object db = databaseIdentity();
        if (db != expectedDb) throw new IllegalStateException("Plugin database changed");
        if (id.length() > ContactDirectoryProtocol.MAX_ID_CHARS)
            throw new IllegalArgumentException("Directory argument budget");
        return scalar(db, big ? BIG_AVATAR_SQL : SMALL_AVATAR_SQL, id, 4096);
    }

    private static final int SCRIPT_LABEL_KEY_CHARS = 512;
    private static final int SCRIPT_LABEL_IDS_CHARS = 4096;
    private static final int SCRIPT_LABEL_ROWS = 20_000;
    private static final int SCRIPT_LABEL_READ_CHARS = 2 * 1024 * 1024;
    private static final int SCRIPT_LABEL_RESULT_BYTES = 4 * 1024 * 1024;
    private static final int SCRIPT_LABEL_DEFINITIONS = 1024;
    private static final int SCRIPT_LABEL_LIST_BYTES = 8 * 1024 * 1024;
    private static final String SCRIPT_LABEL_COLUMN = "contactLabelIds";
    private static final String SCRIPT_LABEL_ID_SQL = "SELECT " + boundedScriptText("username", 512)
            + " FROM rcontact WHERE " + SCRIPT_LABEL_COLUMN + "=? OR " + SCRIPT_LABEL_COLUMN + " LIKE ? OR "
            + SCRIPT_LABEL_COLUMN + " LIKE ? OR " + SCRIPT_LABEL_COLUMN + " LIKE ? LIMIT " + (SCRIPT_LABEL_ROWS + 1);
    private static final String SCRIPT_LABEL_MEMBERS_SQL = "SELECT " + boundedScriptText("username", 512)
            + "," + boundedScriptText(SCRIPT_LABEL_COLUMN, SCRIPT_LABEL_IDS_CHARS) + " FROM rcontact WHERE "
            + SCRIPT_LABEL_COLUMN + " IS NOT NULL AND " + SCRIPT_LABEL_COLUMN + "!='' LIMIT " + (SCRIPT_LABEL_ROWS + 1);

    /** A contact-ID result from fixed statements, for one script worker and the bound database. */
    public List<String> scriptContactLabelMembers(Object db, String key, boolean byName, Runnable checkOwner) throws Exception {
        HostEnvironment.requireWorker();
        if (key.length() > SCRIPT_LABEL_KEY_CHARS) throw new IllegalArgumentException("Script label argument budget");
        String labelId = byName ? scriptLabelId(db, key, checkOwner) : key;
        if (labelId.isEmpty() || !scriptLabelColumns(db, "rcontact", checkOwner, SCRIPT_LABEL_COLUMN, null))
            return new java.util.ArrayList<>();
        var members = new java.util.LinkedHashSet<String>();
        int[] bytes = {0};
        ScriptLabelToken matches = (raw, start, end) -> end - start == labelId.length() && raw.startsWith(labelId, start);
        scanScriptLabelContacts(db, byName ? null : labelId, checkOwner, (id, labels) -> {
            if ((byName && !visitScriptLabelTokens(labels, matches)) || members.contains(id)) return;
            bytes[0] += scriptLabelMemberWeight(id);
            if (bytes[0] > SCRIPT_LABEL_RESULT_BYTES) throw new IllegalStateException("Script label result budget");
            members.add(id);
        });
        return new java.util.ArrayList<>(members);
    }

    public record ScriptLabelRow(String id, String name, List<String> members) {}
    private record ScriptLabelDefinition(String id, String name) {}

    /** Ordered labels plus only the membership lists those definitions can actually return. */
    public List<ScriptLabelRow> scriptContactLabels(Object db, Runnable checkOwner) throws Exception {
        HostEnvironment.requireWorker();
        String table = scriptLabelTable(db, checkOwner);
        if (table == null) return List.of();
        String sql = "SELECT " + boundedScriptText("labelID", SCRIPT_LABEL_KEY_CHARS) + ","
                + boundedScriptText("labelName", SCRIPT_LABEL_KEY_CHARS) + " FROM " + table
                + " ORDER BY CAST(labelID AS INTEGER), labelName LIMIT " + (SCRIPT_LABEL_DEFINITIONS + 1);
        var definitions = new java.util.ArrayList<ScriptLabelDefinition>();
        var byId = new java.util.HashMap<String, java.util.LinkedHashSet<String>>();
        int[] bytes = {0};
        try (Cursor cursor = scriptDirectoryCursor(db, sql, new String[0], checkOwner)) {
            int scanned = 0;
            while (cursor.moveToNext()) {
                checkOwner.run();
                if (++scanned > SCRIPT_LABEL_DEFINITIONS) throw new IllegalStateException("Script label definition budget");
                String id = scriptLabelText(cursor, 0, SCRIPT_LABEL_KEY_CHARS);
                String name = scriptLabelText(cursor, 1, SCRIPT_LABEL_KEY_CHARS);
                if (id.isEmpty() && name.isEmpty()) continue;
                reserveScriptLabelList(bytes, 640 + 2 * (id.length() + name.length()));
                definitions.add(new ScriptLabelDefinition(id, name));
                if (!id.isEmpty()) byId.computeIfAbsent(id, unused -> new java.util.LinkedHashSet<>());
            }
        }
        if (!byId.isEmpty() && scriptLabelColumns(db, "rcontact", checkOwner, SCRIPT_LABEL_COLUMN, null)) {
            scanScriptLabelContacts(db, null, checkOwner, (id, labels) -> visitScriptLabelTokens(labels, (raw, start, end) -> {
                var users = byId.get(raw.substring(start, end));
                if (users != null && !users.contains(id)) {
                    reserveScriptLabelList(bytes, scriptLabelMemberWeight(id));
                    users.add(id);
                }
                return false; // all tokens, not just the first matching label
            }));
        }
        var rows = new java.util.ArrayList<ScriptLabelRow>(definitions.size());
        for (var label : definitions) {
            checkOwner.run();
            var users = byId.get(label.id());
            List<String> list = List.of();
            if (users != null && !users.isEmpty()) {
                // Scratch list and the bean's defensive copy can overlap; duplicates are independent.
                reserveScriptLabelList(bytes, 16 * users.size());
                list = users.size() == 1 ? java.util.Collections.singletonList(users.iterator().next())
                        : new java.util.ArrayList<>(users);
            }
            rows.add(new ScriptLabelRow(label.id(), label.name(), list));
        }
        return rows;
    }

    private static int scriptLabelMemberWeight(String id) { return 160 + 2 * id.length(); }

    private static void reserveScriptLabelList(int[] bytes, int weight) {
        if (weight > SCRIPT_LABEL_LIST_BYTES - bytes[0]) throw new IllegalStateException("Script label list budget");
        bytes[0] += weight;
    }

    @FunctionalInterface private interface ScriptLabelContact { void accept(String id, String labels); }
    private void scanScriptLabelContacts(Object db, String labelId, Runnable checkOwner, ScriptLabelContact visitor) throws Exception {
        boolean byId = labelId != null;
        String[] args = byId ? new String[]{labelId, labelId + ",%", "%," + labelId + ",%", "%," + labelId} : new String[0];
        int scanned = 0, chars = 0;
        try (Cursor cursor = scriptDirectoryCursor(db, byId ? SCRIPT_LABEL_ID_SQL : SCRIPT_LABEL_MEMBERS_SQL, args, checkOwner)) {
            while (cursor.moveToNext()) {
                checkOwner.run();
                if (++scanned > SCRIPT_LABEL_ROWS) throw new IllegalStateException("Script label scan row budget");
                String id = scriptLabelText(cursor, 0, 512);
                String labels = byId ? "" : scriptLabelText(cursor, 1, SCRIPT_LABEL_IDS_CHARS);
                chars += id.length() + labels.length();
                if (chars > SCRIPT_LABEL_READ_CHARS) throw new IllegalStateException("Script label scan text budget");
                if (!id.isEmpty()) visitor.accept(id, labels);
            }
        }
        checkOwner.run();
    }

    private String scriptLabelId(Object db, String name, Runnable checkOwner) throws Exception {
        String table = scriptLabelTable(db, checkOwner);
        if (table == null) return "";
        // Text equality is exact (even if the column has NOCASE collation). Keep source sort priority on duplicate names.
        String sql = "SELECT " + boundedScriptText("labelID", SCRIPT_LABEL_KEY_CHARS) + " FROM " + table
                + " WHERE CAST(labelName AS TEXT) COLLATE BINARY=? ORDER BY CAST(labelID AS INTEGER), labelName LIMIT 1";
        try (Cursor cursor = scriptDirectoryCursor(db, sql, new String[]{name}, checkOwner)) {
            return cursor.moveToFirst() ? scriptLabelText(cursor, 0, SCRIPT_LABEL_KEY_CHARS) : "";
        }
    }

    private String scriptLabelTable(Object db, Runnable checkOwner) throws Exception {
        for (String table : List.of("ContactLabel", "contactlabel")) {
            try (Cursor cursor = scriptDirectoryCursor(db,
                    "SELECT name FROM sqlite_master WHERE type='table' AND name=? LIMIT 1", new String[]{table}, checkOwner)) {
                if (!cursor.moveToFirst()) continue;
            }
            if (scriptLabelColumns(db, table, checkOwner, "labelID", "labelName")) return table;
        }
        return null;
    }

    private boolean scriptLabelColumns(Object db, String table, Runnable checkOwner, String first, String second) throws Exception {
        boolean firstFound = false, secondFound = second == null;
        try (Cursor cursor = scriptDirectoryCursor(db, "PRAGMA table_info(" + table + ")", new String[0], checkOwner)) {
            int columns = 0;
            while (cursor.moveToNext()) {
                checkOwner.run();
                if (++columns > 128) throw new IllegalStateException("Script label schema budget");
                String column = cursor.getString(1);
                firstFound |= first.equalsIgnoreCase(column);
                if (!secondFound) secondFound = second.equalsIgnoreCase(column);
                if (firstFound && secondFound) return true;
            }
        }
        return false;
    }

    private Cursor scriptDirectoryCursor(Object db, String sql, String[] args, Runnable checkOwner) throws Exception {
        checkOwner.run();
        if (databaseIdentity() != db) throw new IllegalStateException("Plugin database changed");
        Cursor cursor = (Cursor) HostReflection.invoke(query, db, sql, args);
        if (cursor == null) throw new HostNotReadyException();
        return cursor;
    }

    private static String boundedScriptText(String column, int chars) {
        // SQL substr(TEXT) stops at NUL. Retain the raw value and use a byte bound before crossing the cursor boundary.
        return "CASE WHEN length(CAST(" + column + " AS BLOB))>" + (3 * chars)
                + " THEN NULL ELSE coalesce(CAST(" + column + " AS TEXT),'') END";
    }

    private static String scriptLabelText(Cursor cursor, int column, int chars) {
        String value = cursor.getString(column);
        if (value == null || value.length() > chars) throw new IllegalStateException("Script label field budget");
        return value;
    }

    @FunctionalInterface private interface ScriptLabelToken { boolean accept(String raw, int start, int end); }
    private static boolean visitScriptLabelTokens(String labels, ScriptLabelToken token) {
        int size = labels.length();
        if (size > 0 && labels.charAt(size - 1) == '\0') size--;
        for (int start = 0; start < size; ) {
            int comma = labels.indexOf(',', start);
            int end = comma < 0 ? size : comma;
            int left = start, right = end;
            while (left < right && labels.charAt(left) <= ' ') left++;
            while (right > left && labels.charAt(right - 1) <= ' ') right--;
            if (right > left && token.accept(labels, left, right)) return true;
            start = end + 1;
        }
        return false;
    }
    private static final int SCRIPT_UNREAD_CHARS = 64;
    private static final String SCRIPT_UNREAD_ONE = "SELECT " + boundedScriptText("unReadCount", SCRIPT_UNREAD_CHARS)
            + " FROM rconversation WHERE username=? LIMIT 1";
    private static final String SCRIPT_UNREAD_TOTAL = "SELECT IFNULL(SUM(unReadCount),0) AS total FROM rconversation WHERE username NOT LIKE ?";
    private static final String SCRIPT_UNREAD_EXCLUDED = "wxid_hchat_group_%";

    /** Source single-value and aggregate reads; no read receipt or conversation mutation. */
    public int scriptUnreadCount(Object db, String talker, Runnable checkOwner) throws Exception {
        HostEnvironment.requireWorker();
        if (talker != null && talker.length() > ContactDirectoryProtocol.MAX_ID_CHARS)
            throw new IllegalArgumentException("Unread talker budget");
        String sql = talker == null ? SCRIPT_UNREAD_TOTAL : SCRIPT_UNREAD_ONE;
        String[] args = {talker == null ? SCRIPT_UNREAD_EXCLUDED : talker};
        try (Cursor cursor = scriptDirectoryCursor(db, sql, args, checkOwner)) {
            if (!cursor.moveToFirst()) return 0;
            String value = cursor.getString(0);
            if (value == null && talker == null) return 0;
            if (value == null || value.length() > SCRIPT_UNREAD_CHARS)
                throw new IllegalStateException("Unread value budget");
            try { return Integer.parseInt(value); }
            catch (NumberFormatException invalid) { return 0; }
        }
    }

    public String displayName(String id) throws Exception {
        String value = scalar("SELECT substr(CASE WHEN conRemark<>'' THEN conRemark ELSE nickname END,1,4097) FROM rcontact WHERE username=? LIMIT 1", id, 4096);
        return value.isBlank() || value.equals("null") ? id : value;
    }
    public enum ScriptContactText { NICKNAME, REMARK, FRIEND_NAME, CHATROOM_NAME }

    /** One contact and one rendered field; does not read profile blobs, avatars or lists. */
    public String scriptContactName(String id, ScriptContactText field) throws Exception {
        String expression = switch (field) {
            case NICKNAME -> "nickname";
            case REMARK -> "conRemark";
            case FRIEND_NAME -> "coalesce(nullif(conRemark,''),nullif(nickname,''),alias)";
            case CHATROOM_NAME -> scriptDisplayNameExpression(id);
        };
        String value = scalar("SELECT substr(" + expression + ",1,4097) FROM rcontact WHERE username=? LIMIT 1", id, 4096);
        return (field == ScriptContactText.FRIEND_NAME || field == ScriptContactText.CHATROOM_NAME)
                && value.isEmpty() ? id : value;
    }

    private static String scriptDisplayNameExpression(String id) {
        return isScriptChatroom(id) ? "nickname"
                : "CASE WHEN conRemark<>'' AND nickname<>'' THEN conRemark || ' (' || nickname || ')' "
                    + "ELSE coalesce(nullif(conRemark,''),nickname) END";
    }
    public static boolean isScriptChatroom(String id) {
        return id != null && (id.endsWith("@chatroom") || id.endsWith("@im.chatroom"));
    }

    /** The PL count uses memberlist, not the union used by its public list method. */
    public int scriptGroupMemberCount(String id) throws Exception {
        String members = scalar("SELECT substr(memberlist,1,262145) FROM chatroom WHERE chatroomname=? LIMIT 1", id, 256 * 1024);
        int count = 0;
        for (int start = 0; start < members.length();) {
            int end = members.indexOf(';', start);
            if (end < 0) return count + 1;
            if (end > start) count++;
            start = end + 1;
        }
        return count;
    }

    /** Bounded PL member lookup on the wrapper already checked by the script owner. */
    public List<String> scriptGroupMemberList(Object db, String id, Runnable checkOwner) throws Exception {
        if (id.length() > ContactDirectoryProtocol.MAX_ID_CHARS)
            throw new IllegalArgumentException("Directory argument budget");
        ScriptRoomFields room = readScriptRoom(db, id, false, checkOwner);
        return room == null ? List.of() : RoomMemberNames.memberIds(room.members(), room.data());
    }

    private record ScriptRoomFields(String members, String aligned, byte[] data) {}

    /** One detached, bounded room row. Never query the old wrapper after the schema probe changes it. */
    private ScriptRoomFields readScriptRoom(Object db, String group, boolean includeNames,
                                           Runnable checkOwner) throws Exception {
        boolean roomData = scriptHasRoomData(db, checkOwner);
        String sql = "SELECT " + scriptRoomColumns("", includeNames, roomData)
                + " FROM chatroom WHERE chatroomname=? LIMIT 1";
        try (Cursor cursor = scriptDirectoryCursor(db, sql, new String[]{group}, checkOwner)) {
            return cursor.moveToFirst() ? scriptRoomFields(cursor, 0, includeNames) : null;
        }
    }

    private static String scriptRoomColumns(String qualifier, boolean includeNames, boolean roomData) {
        int text = RoomMemberNames.MAX_ROOM_TEXT_CHARS, bytes = RoomMemberNames.MAX_ROOM_DATA_BYTES;
        String member = qualifier + "memberlist", data = qualifier + "roomdata";
        String fields = includeNames ? boundedScriptText(member, text) + ',' + boundedScriptText(qualifier + "displayname", text)
                : "substr(" + member + ",1," + (text + 1) + ')';
        return fields + ',' + (roomData ? "CASE WHEN typeof(" + data + ")='blob' THEN substr(" + data + ",1,"
                + (bytes + 1) + ") END" : "NULL");
    }

    private static ScriptRoomFields scriptRoomFields(Cursor cursor, int offset, boolean includeNames) {
        int text = RoomMemberNames.MAX_ROOM_TEXT_CHARS;
        String members = includeNames ? scriptRoomText(cursor, offset, text) : cursor.isNull(offset) ? "" : cursor.getString(offset);
        String aligned = includeNames ? scriptRoomText(cursor, offset + 1, text) : "";
        int blob = offset + (includeNames ? 2 : 1);
        return new ScriptRoomFields(members, aligned, cursor.isNull(blob) ? null : cursor.getBlob(blob));
    }

    private static final long SCRIPT_ROSTER_SCAN_INPUT_BYTES = 32L * 1024 * 1024;

    /**
     * Worker-only input to the PL history owner. Null room walks the source contact-group set once;
     * an explicit room reads the current committed roster even if absent from the contact list.
     * Empty value means a current member with no usable name, not a departure. The visitor stages
     * detached rows; callers publish them only after traversal and their account check succeed.
     */
    public void scriptVisitRosterNames(Object db, String onlyRoom, Runnable checkOwner,
            java.util.function.BiConsumer<String, java.util.Map<String, String>> visit) throws Exception {
        if (onlyRoom != null) {
            if (!isScriptChatroom(onlyRoom)) return;
            if (onlyRoom.length() > ContactDirectoryProtocol.MAX_ID_CHARS)
                throw new IllegalArgumentException("Directory argument budget");
            ScriptRoomFields fields = readScriptRoom(db, onlyRoom, true, checkOwner);
            if (fields != null) visitRosterNames(db, onlyRoom, fields, checkOwner, visit);
        } else {
            boolean roomData = scriptHasRoomData(db, checkOwner);
            String sql = "SELECT " + boundedScriptText("r.username", 512) + ',' + scriptRoomColumns("c.", true, roomData)
                    + " FROM rcontact r JOIN chatroom c ON c.rowid=(SELECT rowid FROM chatroom WHERE chatroomname=r.username LIMIT 1)"
                    + " WHERE (r.username LIKE '%@chatroom' OR r.username LIKE '%@im.chatroom')"
                    + " AND c.memberlist<>'' LIMIT " + (SCRIPT_GROUP_ROWS + 1);
            long input = 0;
            int rows = 0;
            try (Cursor cursor = scriptDirectoryCursor(db, sql, new String[0], checkOwner)) {
                while (cursor.moveToNext()) {
                    checkOwner.run();
                    if (++rows > SCRIPT_GROUP_ROWS) throw new IllegalArgumentException("Room roster scan capacity");
                    String group = scriptRoomText(cursor, 0, 512);
                    if (!isScriptChatroom(group)) continue;
                    ScriptRoomFields fields = scriptRoomFields(cursor, 1, true);
                    input += 2L * (group.length() + fields.members().length() + fields.aligned().length())
                            + (fields.data() == null ? 0 : fields.data().length);
                    if (input > SCRIPT_ROSTER_SCAN_INPUT_BYTES) throw new IllegalArgumentException("Room roster scan input capacity");
                    visitRosterNames(db, group, fields, checkOwner, visit);
                }
            }
        }
        checkScriptRosterDatabase(db, checkOwner);
    }

    private void visitRosterNames(Object db, String group, ScriptRoomFields fields, Runnable checkOwner,
            java.util.function.BiConsumer<String, java.util.Map<String, String>> visit) throws Exception {
        var current = new java.util.LinkedHashSet<String>();
        for (String raw : RoomMemberNames.memberIds(fields.members(), null)) current.add(RoomMemberNames.trimRosterText(raw));
        if (current.isEmpty()) return;
        var persisted = new java.util.HashMap<String, String>();
        RoomMemberNames.persistedNames(fields.data(), fields.members(), fields.aligned(), current, persisted);
        var names = new java.util.LinkedHashMap<String, String>();
        int weight = 0;
        for (String member : current) {
            checkOwner.run();
            String name = RoomMemberNames.trimRosterText(persisted.getOrDefault(member, ""));
            if (name.equals(member)) name = "";
            weight += 160 + 2 * (member.length() + name.length());
            if (weight > SCRIPT_DIRECTORY_RESULT) throw new IllegalArgumentException("Room roster name capacity");
            names.put(member, name);
        }
        checkScriptRosterDatabase(db, checkOwner);
        visit.accept(group, names);
    }

    private void checkScriptRosterDatabase(Object db, Runnable checkOwner) throws Exception {
        checkOwner.run();
        if (databaseIdentity() != db) throw new IllegalStateException("Plugin database changed");
    }

    // Apply the existing directory result/profile input limits to the single-room projection.
    private static final int SCRIPT_MEMBER_BATCH = 64, SCRIPT_MEMBER_ROW_WEIGHT = 1024;
    private static final String SCRIPT_MEMBER_PROFILE_SQL = "SELECT " + boundedScriptText("r.username", 512)
            + ',' + boundedScriptText("r.nickname", 4096) + ',' + boundedScriptText("r.conRemark", 4096)
            + ',' + boundedScriptText("r.alias", 4096)
            + ',' + boundedScriptText("(SELECT i.reserved1 FROM img_flag i WHERE i.username=r.username LIMIT 1)", 4096)
            + ",CASE WHEN typeof(r.lvbuff)='blob' THEN substr(r.lvbuff,1,"
            + (GroupRealNameTailContactProfile.MAX_LV_BYTES + 1) + ") END FROM rcontact r WHERE r.username IN (";

    private record ScriptMemberProfile(String nickname, String remark, String alias, String avatar,
                                       GroupRealNameTailContactProfile profile) {
        private static final ScriptMemberProfile MISSING = new ScriptMemberProfile("", "", "", "",
                GroupRealNameTailContactProfile.EMPTY);
    }

    private static String scriptMemberContactDisplay(String id, String nickname, String remark) {
        if (isScriptChatroom(id)) return nickname.isEmpty() ? id : nickname;
        if (remark.isEmpty()) return nickname.isEmpty() ? id : nickname;
        return nickname.isEmpty() ? remark : remark + " (" + nickname + ')';
    }

    public enum ScriptRoomName { GROUP_NICK, GROUP_MEMBER, FRIEND_DISPLAY, FRIEND_NAME }

    private static final String SCRIPT_MEMBER_NAMES_SQL = "SELECT " + boundedScriptText("nickname", 4096)
            + ',' + boundedScriptText("conRemark", 4096) + ',' + boundedScriptText("alias", 4096)
            + " FROM rcontact WHERE username=? LIMIT 1";

    /** Like the roster read, priorName is internal and must be scoped to the same database/account/room. */
    public String scriptRoomName(Object db, String room, String member, ScriptRoomName kind,
                                 Runnable checkOwner, java.util.function.Function<String, String> priorName)
            throws Exception {
        if (member.length() > ContactDirectoryProtocol.MAX_ID_CHARS
                || room != null && room.length() > ContactDirectoryProtocol.MAX_ID_CHARS)
            throw new IllegalArgumentException("Directory argument budget");
        String preferred = "";
        if (isScriptChatroom(room)) {
            ScriptRoomFields fields = readScriptRoom(db, room, true, checkOwner);
            String raw = null;
            if (fields != null) {
                var names = new java.util.HashMap<String, String>();
                RoomMemberNames.persistedNames(fields.data(), fields.members(), fields.aligned(), java.util.Set.of(member), names);
                raw = names.get(member);
            }
            checkOwner.run();
            if (databaseIdentity() != db) throw new IllegalStateException("Plugin database changed");
            if (kind == ScriptRoomName.GROUP_NICK && raw != null) return raw;
            if (raw == null || raw.isEmpty()) preferred = scriptPriorName(priorName, member);
            else preferred = raw;
            if (kind == ScriptRoomName.GROUP_NICK) return preferred;
            if (preferred.isEmpty()) preferred = internalMemberName(room, member);
            if (!preferred.isEmpty() && (kind == ScriptRoomName.GROUP_MEMBER
                    || RoomMemberNames.notBlank(preferred, 0, preferred.length()))) return preferred;
        } else if (kind == ScriptRoomName.GROUP_NICK) return "";

        String nickname = "", remark = "", alias = "";
        try (Cursor cursor = scriptDirectoryCursor(db, SCRIPT_MEMBER_NAMES_SQL, new String[]{member}, checkOwner)) {
            if (cursor.moveToFirst()) {
                nickname = scriptDirectoryText(cursor, 0, 4096);
                remark = scriptDirectoryText(cursor, 1, 4096);
                alias = scriptDirectoryText(cursor, 2, 4096);
            }
        }
        // With a room, PL evaluates its group display chain first, including contact-formatted fallback.
        if (room != null && preferred.isEmpty()) {
            String display = scriptMemberContactDisplay(member, nickname, remark);
            if (kind == ScriptRoomName.GROUP_MEMBER || RoomMemberNames.notBlank(display, 0, display.length())) return display;
        }
        // With no room, getFriendName uses remark > nickname > ID; display uses nickname > alias > ID.
        if (kind == ScriptRoomName.FRIEND_NAME && room == null) {
            if (!remark.isEmpty()) return remark;
            return nickname.isEmpty() ? member : nickname;
        }
        if (!nickname.isEmpty()) return nickname;
        return alias.isEmpty() ? member : alias;
    }

    private static String scriptPriorName(java.util.function.Function<String, String> priorName, String member) {
        String value = priorName.apply(member);
        if (value == null) return "";
        if (value.length() > 4096) throw new IllegalArgumentException("Room name capacity");
        return value.equals(member) || !RoomMemberNames.notBlank(value, 0, value.length()) ? "" : value;
    }

    /** Worker-side PL roster projection. The caller supplies prior names for this room/account only. */
    public List<java.util.Map<String, Object>> scriptGroupMemberDetails(Object db, String group, Runnable checkOwner,
            java.util.function.Function<String, String> priorName) throws Exception {
        if (!isScriptChatroom(group)) return List.of();
        if (group.length() > ContactDirectoryProtocol.MAX_ID_CHARS)
            throw new IllegalArgumentException("Directory argument budget");
        ScriptRoomFields room = readScriptRoom(db, group, true, checkOwner);
        if (room == null) return List.of();
        List<String> ids = RoomMemberNames.memberIds(room.members(), room.data());
        if (ids.size() > SCRIPT_DIRECTORY_RESULT / SCRIPT_MEMBER_ROW_WEIGHT)
            throw new IllegalArgumentException("Group member detail result capacity");
        var names = new java.util.HashMap<String, String>();
        RoomMemberNames.persistedNames(room.data(), room.members(), room.aligned(), java.util.Set.copyOf(ids), names);

        var result = new java.util.ArrayList<java.util.Map<String, Object>>(ids.size());
        int resultWeight = 0, profileInput = 0;
        for (int start = 0; start < ids.size(); start += SCRIPT_MEMBER_BATCH) {
            List<String> batch = ids.subList(start, Math.min(start + SCRIPT_MEMBER_BATCH, ids.size()));
            var expected = java.util.Set.copyOf(batch);
            var profiles = new java.util.HashMap<String, ScriptMemberProfile>();
            int projectedWeight = resultWeight;
            String sql = SCRIPT_MEMBER_PROFILE_SQL + String.join(",", java.util.Collections.nCopies(batch.size(), "?"))
                    + ") LIMIT " + (batch.size() + 1);
            try (Cursor cursor = scriptDirectoryCursor(db, sql, batch.toArray(new String[0]), checkOwner)) {
                while (cursor.moveToNext()) {
                    checkOwner.run();
                    String id = scriptDirectoryText(cursor, 0, 512);
                    if (!expected.contains(id) || profiles.containsKey(id))
                        throw new IllegalStateException("Group member detail identity");
                    byte[] lv = cursor.isNull(5) ? null : cursor.getBlob(5);
                    if (lv != null && (lv.length > GroupRealNameTailContactProfile.MAX_LV_BYTES
                            || (profileInput += lv.length) > SCRIPT_CONTACT_PROFILE_INPUT))
                        throw new IllegalArgumentException("Group member detail profile input capacity");
                    var profile = GroupRealNameTailContactProfile.parse(lv);
                    checkProfileText(profile.province());
                    checkProfileText(profile.city());
                    var projected = new ScriptMemberProfile(scriptDirectoryText(cursor, 1, 4096),
                            scriptDirectoryText(cursor, 2, 4096), scriptDirectoryText(cursor, 3, 4096),
                            scriptDirectoryText(cursor, 4, 4096), profile);
                    // Every accepted profile will appear in this result. Reject an impossible result
                    // before retaining a full batch; this is a lower bound of the existing result charge.
                    projectedWeight += SCRIPT_MEMBER_ROW_WEIGHT + 4 * (id.length() + projected.nickname().length()
                            + projected.remark().length() + projected.alias().length() + projected.avatar().length()
                            + profile.province().length() + profile.city().length());
                    if (projectedWeight > SCRIPT_DIRECTORY_RESULT)
                        throw new IllegalArgumentException("Group member detail result capacity");
                    profiles.put(id, projected);
                }
            }
            checkOwner.run();
            if (databaseIdentity() != db) throw new IllegalStateException("Plugin database changed");
            for (String id : batch) {
                checkOwner.run();
                ScriptMemberProfile row = profiles.getOrDefault(id, ScriptMemberProfile.MISSING);
                String raw = names.get(id);
                // Null denotes a missing key. A present empty room name suppresses history in the list API.
                if (raw == null) raw = scriptPriorName(priorName, id);
                String display = raw;
                if (display.isEmpty()) {
                    // Run the native fallback only after the profile cursor has closed and on the same DB.
                    if (databaseIdentity() != db) throw new IllegalStateException("Plugin database changed");
                    display = internalMemberName(group, id);
                    if (display.isEmpty()) display = scriptMemberContactDisplay(id, row.nickname(), row.remark());
                }
                String province = row.profile().province();
                String city = row.profile().city();
                String region = row.profile().region();
                resultWeight += SCRIPT_MEMBER_ROW_WEIGHT + 4 * (id.length() + raw.length() + display.length()
                        + row.nickname().length() + row.remark().length() + row.alias().length() + row.avatar().length()
                        + province.length() + city.length() + region.length());
                if (resultWeight > SCRIPT_DIRECTORY_RESULT)
                    throw new IllegalArgumentException("Group member detail result capacity");
                var item = new java.util.LinkedHashMap<String, Object>();
                item.put("wxid", id);
                item.put("displayName", display);
                item.put("groupNick", display);
                item.put("groupNickName", display);
                item.put("rawGroupNickName", raw);
                item.put("nickname", row.nickname());
                item.put("remarkName", row.remark());
                item.put("customWxId", row.alias());
                item.put("gender", row.profile().gender());
                item.put("province", province);
                item.put("city", city);
                item.put("region", region);
                item.put("avatarUrl", row.avatar());
                result.add(item);
            }
        }
        return result;
    }

    private static String scriptDirectoryText(Cursor cursor, int column, int limit) {
        String value = cursor.getString(column);
        if (value == null || value.length() > limit) throw new IllegalArgumentException("Script member field capacity");
        return value;
    }

    public record ScriptContactRow(String id, String alias, String remark, String nickname,
                                   String encryptedId, String avatar, String backupAvatar,
                                   GroupRealNameTailContactProfile profile, int type) { }

    private static final int SCRIPT_CONTACT_ROWS = 2048, SCRIPT_DIRECTORY_RESULT = 2 * 1024 * 1024;
    private static final int SCRIPT_CONTACT_PROFILE_INPUT = 4 * 1024 * 1024;
    private static final String SCRIPT_FRIENDS_WHERE = "(r.encryptUsername!='' OR r.username=(SELECT value FROM userinfo WHERE id=2)) "
            + "AND r.verifyFlag=0 AND (r.type & 1)!=0 AND (r.type & 8)=0 AND (r.type & 32)=0 AND r.username NOT LIKE '%chatroom'";
    private static final String SCRIPT_OFFICIAL_WHERE = "r.username LIKE 'gh\\_%' ESCAPE '\\' OR (r.verifyFlag IS NOT NULL AND r.verifyFlag!=0)";

    /** Fixed source predicates and a single cursor; no profile data is retained by the host adapter. */
    public <T> List<T> scriptContactList(Object expectedDb, boolean official, boolean includeEncryptedId,
                                        Runnable check, java.util.function.Function<ScriptContactRow, T> project) throws Exception {
        Object db = databaseIdentity();
        if (db != expectedDb) throw new IllegalStateException("Plugin database changed");
        String sql = "SELECT substr(r.username,1,513),substr(r.alias,1,4097),substr(r.conRemark,1,4097),substr(r.nickname,1,4097),"
                + (includeEncryptedId ? "substr(r.encryptUsername,1,4097)" : "''")
                + ",substr(i.reserved1,1,4097),substr(i.reserved2,1,4097),"
                + "CASE WHEN typeof(r.lvbuff)='blob' THEN substr(r.lvbuff,1," + (GroupRealNameTailContactProfile.MAX_LV_BYTES + 1) + ") END,"
                + "CASE WHEN typeof(r.type)='text' THEN substr(r.type,1,33) WHEN typeof(r.type)='blob' THEN NULL ELSE r.type END"
                + " FROM rcontact r LEFT JOIN img_flag i ON r.username=i.username WHERE "
                + (official ? SCRIPT_OFFICIAL_WHERE : SCRIPT_FRIENDS_WHERE) + " LIMIT " + (SCRIPT_CONTACT_ROWS + 1);
        var values = new java.util.ArrayList<T>();
        int resultBytes = 0, profileInput = 0;
        try (Cursor rows = (Cursor) HostReflection.invoke(query, db, sql, new String[0])) {
            if (rows == null) throw new IllegalStateException("Contact list unavailable");
            while (rows.moveToNext()) {
                check.run();
                if (values.size() == SCRIPT_CONTACT_ROWS) throw new IllegalArgumentException("Contact list row capacity");
                String id = scriptContactCell(rows, 0, 512);
                String alias = scriptContactCell(rows, 1, 4096);
                String remark = scriptContactCell(rows, 2, 4096);
                String nickname = scriptContactCell(rows, 3, 4096);
                String encryptedId = scriptContactCell(rows, 4, 4096);
                String avatar = scriptContactCell(rows, 5, 4096);
                String backupAvatar = scriptContactCell(rows, 6, 4096);
                byte[] lv = rows.isNull(7) ? null : rows.getBlob(7);
                if (lv != null && (lv.length > GroupRealNameTailContactProfile.MAX_LV_BYTES
                        || (profileInput += lv.length) > SCRIPT_CONTACT_PROFILE_INPUT))
                    throw new IllegalArgumentException("Contact list profile capacity");
                var profile = GroupRealNameTailContactProfile.parse(lv);
                // Logical row/key weight and UTF-16 allowance including derived display name/region.
                resultBytes += 768 + 4 * (id.length() + alias.length() + remark.length() + nickname.length()
                        + encryptedId.length() + avatar.length() + backupAvatar.length()
                        + checkProfileText(profile.province()).length() + checkProfileText(profile.city()).length());
                if (resultBytes > SCRIPT_DIRECTORY_RESULT) throw new IllegalArgumentException("Contact list result capacity");
                values.add(project.apply(new ScriptContactRow(id, alias, remark, nickname, encryptedId, avatar,
                        backupAvatar, profile, scriptContactType(rows))));
            }
        }
        return values;
    }

    private static String scriptContactCell(Cursor row, int column, int limit) {
        String text = row.isNull(column) ? "" : row.getString(column);
        if (text.length() > limit) throw new IllegalArgumentException("Contact list cell capacity");
        return text;
    }

    private static int scriptContactType(Cursor row) {
        return switch (row.getType(8)) {
            case Cursor.FIELD_TYPE_INTEGER -> (int) row.getLong(8);
            case Cursor.FIELD_TYPE_FLOAT -> (int) row.getDouble(8);
            case Cursor.FIELD_TYPE_STRING -> {
                String type = scriptContactCell(row, 8, 32);
                try { yield Integer.parseInt(type); }
                catch (NumberFormatException malformed) { yield 0; }
            }
            default -> 0;
        };
    }

    public record ScriptGroupRow(String id, String nickname, String remark, String owner,
                                 List<String> memberIds, String rawDisplayNames) { }

    private static final int SCRIPT_GROUP_ROWS = 512;

    /** PL group objects use memberlist directly, not the roomdata union returned by getGroupMemberList. */
    public <T> List<T> scriptGroupList(Object expectedDb, Runnable check,
                                      java.util.function.Function<ScriptGroupRow, T> project) throws Exception {
        Object db = databaseIdentity();
        if (db != expectedDb) throw new IllegalStateException("Plugin database changed");
        String sql = "SELECT substr(r.username,1,513),substr(r.nickname,1,4097),substr(r.conRemark,1,4097),"
                + "substr(c.roomowner,1,513),substr(c.memberlist,1,262145),substr(c.displayname,1,262145)"
                + " FROM rcontact r LEFT JOIN img_flag i ON r.username=i.username"
                + " LEFT JOIN chatroom c ON c.rowid=(SELECT rowid FROM chatroom WHERE chatroomname=r.username LIMIT 1)"
                + " WHERE r.username LIKE '%@chatroom' OR r.username LIKE '%@im.chatroom' LIMIT " + (SCRIPT_GROUP_ROWS + 1);
        var values = new java.util.ArrayList<T>();
        int weight = 0;
        try (Cursor rows = (Cursor) HostReflection.invoke(query, db, sql, new String[0])) {
            if (rows == null) throw new IllegalStateException("Group list unavailable");
            while (rows.moveToNext()) {
                check.run();
                if (values.size() == SCRIPT_GROUP_ROWS) throw new IllegalArgumentException("Group list row capacity");
                String id = scriptContactCell(rows, 0, 512);
                String nickname = scriptContactCell(rows, 1, 4096);
                String remark = scriptContactCell(rows, 2, 4096);
                boolean chatroom = isScriptChatroom(id);
                String owner = chatroom ? scriptContactCell(rows, 3, 512) : "";
                String members = chatroom ? scriptContactCell(rows, 4, RoomMemberNames.MAX_ROOM_TEXT_CHARS) : "";
                String rawNames = chatroom ? scriptContactCell(rows, 5, RoomMemberNames.MAX_ROOM_TEXT_CHARS) : "";
                // Charge detached fields, temporary native text and the derived display values.
                weight += 640 + 4 * (id.length() + nickname.length() + remark.length() + owner.length()
                        + rawNames.length() + members.length());
                if (weight > SCRIPT_DIRECTORY_RESULT) throw new IllegalArgumentException("Group list result capacity");
                var memberIds = new java.util.ArrayList<String>();
                for (int start = 0; start < members.length();) {
                    int end = members.indexOf(';', start);
                    if (end < 0) end = members.length();
                    if (end > start) {
                        check.run();
                        int length = end - start;
                        if (length > 512) throw new IllegalArgumentException("Group list member identity capacity");
                        weight += 96 + 2 * length;
                        if (weight > SCRIPT_DIRECTORY_RESULT) throw new IllegalArgumentException("Group list result capacity");
                        memberIds.add(members.substring(start, end));
                    }
                    start = end + 1;
                }
                values.add(project.apply(new ScriptGroupRow(id, nickname, remark, owner,
                        memberIds.size() <= 1 ? List.copyOf(memberIds) : memberIds, rawNames)));
            }
        }
        return values;
    }

    public enum ScriptProfileField { GENDER, PROVINCE, CITY, REGION }

    public Object scriptProfileField(Object expectedDb, String account, String id, ScriptProfileField field) throws Exception {
        Object db = databaseIdentity();
        if (db != expectedDb) throw new IllegalStateException("Plugin database changed");
        if (id.length() > ContactDirectoryProtocol.MAX_ID_CHARS)
            throw new IllegalArgumentException("Directory argument budget");
        if (id.equals(account)) return scriptSelfProfileField(db, field);
        String sql = "SELECT CASE WHEN typeof(lvbuff)='blob' THEN substr(lvbuff,1,"
                + (GroupRealNameTailContactProfile.MAX_LV_BYTES + 1) + ") END FROM rcontact WHERE username=? LIMIT 1";
        byte[] lv;
        try (Cursor cursor = (Cursor) HostReflection.invoke(query, db, sql, new String[]{id})) {
            if (cursor == null) throw new IllegalStateException("Contact profile unavailable");
            lv = !cursor.moveToFirst() || cursor.isNull(0) ? null : cursor.getBlob(0);
        }
        if (lv != null && lv.length > GroupRealNameTailContactProfile.MAX_LV_BYTES)
            throw new IllegalArgumentException("Contact profile input capacity");
        GroupRealNameTailContactProfile profile = GroupRealNameTailContactProfile.parse(lv);
        return switch (field) {
            case GENDER -> profile.gender();
            case PROVINCE -> checkProfileText(profile.province());
            case CITY -> checkProfileText(profile.city());
            case REGION -> {
                if (profile.province().length() + profile.city().length() > 4096)
                    throw new IllegalArgumentException("Contact profile text capacity");
                yield checkProfileText(profile.region());
            }
        };
    }

    private Object scriptSelfProfileField(Object db, ScriptProfileField field) throws Exception {
        String select = "SELECT substr(value,1,4097) FROM userinfo WHERE id=? LIMIT 1";
        String[] codes = switch (field) {
            case GENDER -> new String[]{"12290"};
            case PROVINCE -> new String[]{"12293"};
            case CITY -> new String[]{"12292"};
            case REGION -> new String[]{"12293", "12292"};
        };
        String sql = field == ScriptProfileField.REGION ? "SELECT (" + select + "),(" + select + ")" : select;
        try (Cursor cursor = (Cursor) HostReflection.invoke(query, db, sql, codes)) {
            if (cursor == null) throw new IllegalStateException("Self profile unavailable");
            boolean row = cursor.moveToFirst();
            String first = !row || cursor.isNull(0) ? "" : checkProfileText(cursor.getString(0));
            if (field == ScriptProfileField.GENDER) {
                try { return Integer.parseInt(first); }
                catch (NumberFormatException unknown) { return 0; }
            }
            if (field != ScriptProfileField.REGION) return first;
            String province = first.trim();
            String city = !row || cursor.isNull(1) ? "" : checkProfileText(cursor.getString(1)).trim();
            if (province.isEmpty()) return city;
            if (city.isEmpty() || province.equals(city)) return province;
            return checkProfileText(province + " " + city);
        }
    }
    private static String checkProfileText(String value) {
        if (value.length() > 4096) throw new IllegalArgumentException("Contact profile text capacity");
        return value;
    }

    public record RealTailContact(String displayName, int gender, String region) { }

    /** Worker-only bounded source contact profile; no retained row, cursor or LV blob. */
    public RealTailContact realTailContact(String member) throws Exception {
        HostEnvironment.requireWorker();
        if (member == null || member.isBlank() || member.length() > 512)
            throw new IllegalArgumentException("Real-name contact identity budget");
        Object db = databaseIdentity();
        String sql = "SELECT substr(conRemark,1,1025),substr(nickname,1,1025),substr(lvbuff,1,262145) "
                + "FROM rcontact WHERE username=? LIMIT 1";
        try (Cursor cursor = (Cursor) HostReflection.invoke(query, db, sql, new String[]{member})) {
            if (cursor == null) throw new IllegalStateException("Real-name contact cursor unavailable");
            if (!cursor.moveToFirst()) {
                if (closed) throw new java.util.concurrent.RejectedExecutionException("Directory closed");
                return new RealTailContact(member, 0, "");
            }
            String remark = cursor.isNull(0) ? "" : cursor.getString(0);
            String nickname = cursor.isNull(1) ? "" : cursor.getString(1);
            byte[] lvbuff = cursor.isNull(2) ? null : cursor.getBlob(2);
            if (remark.length() > 1024 || nickname.length() > 1024
                    || lvbuff != null && lvbuff.length > com.nice.mm.core.realtail.GroupRealNameTailContactProfile.MAX_LV_BYTES)
                throw new IllegalStateException("Real-name contact result budget");
            var profile = com.nice.mm.core.realtail.GroupRealNameTailContactProfile.parse(lvbuff);
            String name = !remark.isEmpty() && !nickname.isEmpty() ? remark + " (" + nickname + ")"
                    : !remark.isEmpty() ? remark : !nickname.isEmpty() ? nickname : member;
            if (closed) throw new java.util.concurrent.RejectedExecutionException("Directory closed");
            return new RealTailContact(name, profile.gender(), profile.region());
        }
    }
    /** Notification picker only: one parameterized read for the current <=128-member page window. */
    public java.util.Map<String, java.util.ArrayList<String>> contactSearchAliases(List<String> ids) throws Exception {
        HostEnvironment.requireWorker();
        if (ids == null || ids.size() > ContactDirectoryProtocol.MAX_PAGE_ITEMS)
            throw new IllegalArgumentException("Contact alias page budget");
        var requested = new java.util.HashSet<String>();
        for (String id : ids) {
            if (id == null || id.isBlank() || id.length() > ContactDirectoryProtocol.MAX_ID_CHARS || !requested.add(id))
                throw new IllegalArgumentException("Contact identity budget");
        }
        Object db = databaseIdentity();
        var result = new java.util.HashMap<String, java.util.ArrayList<String>>();
        if (ids.isEmpty()) return result;
        String placeholders = String.join(",", java.util.Collections.nCopies(ids.size(), "?"));
        String sql = "SELECT substr(username,1,513),substr(conRemark,1,257),substr(nickname,1,257),substr(alias,1,257) "
                + "FROM rcontact WHERE username IN (" + placeholders + ") LIMIT 129";
        try (Cursor cursor = (Cursor) HostReflection.invoke(query, db, sql, ids.toArray(new String[0]))) {
            if (cursor == null) throw new IllegalStateException("Contact aliases unavailable");
            while (cursor.moveToNext()) {
                if (closed) throw new java.util.concurrent.RejectedExecutionException("Directory closed");
                String id = cursor.getString(0);
                if (!requested.contains(id) || result.containsKey(id))
                    throw new IllegalStateException("Contact alias identity invalid");
                result.put(id, ContactDirectoryProtocol.searchAliases(cursor.getString(1), cursor.getString(2), cursor.getString(3)));
            }
        }
        if (closed) throw new java.util.concurrent.RejectedExecutionException("Directory closed");
        return result;
    }
    /** PL mentions use the persisted room nickname, never the host's remark-first display name. */
    public java.util.Map<String, String> scriptMentionNames(Object db, String group,
            java.util.Set<String> requested, Runnable checkOwner) throws Exception {
        if (!isScriptChatroom(group) || group.length() > 512 || requested.size() > 64)
            throw new IllegalArgumentException("Script mention lookup capacity");
        if (requested.isEmpty()) return java.util.Map.of();
        var names = new java.util.HashMap<String, String>();
        ScriptRoomFields room = readScriptRoom(db, group, true, checkOwner);
        if (room != null)
            RoomMemberNames.persistedNames(room.data(), room.members(), room.aligned(), requested, names);
        String contact = "SELECT " + boundedScriptText("nickname", 4096) + ',' + boundedScriptText("alias", 4096)
                + " FROM rcontact WHERE username=? LIMIT 1";
        for (String member : requested) {
            if (!names.getOrDefault(member, "").isEmpty()) continue;
            if (member.isEmpty() || member.length() > 512) throw new IllegalArgumentException("Script mention identity");
            try (Cursor cursor = scriptDirectoryCursor(db, contact, new String[]{member}, checkOwner)) {
                if (!cursor.moveToFirst()) continue;
                String name = scriptRoomText(cursor, 0, 4096);
                if (name.isEmpty()) name = scriptRoomText(cursor, 1, 4096);
                if (!name.isEmpty()) names.put(member, name);
            }
        }
        return names;
    }

    private boolean scriptHasRoomData(Object db, Runnable checkOwner) throws Exception {
        try (Cursor schema = scriptDirectoryCursor(db, "PRAGMA table_info(chatroom)", new String[0], checkOwner)) {
            int column = schema.getColumnIndexOrThrow("name"), count = 0;
            while (schema.moveToNext()) {
                checkOwner.run();
                if (++count > 128) throw new IllegalStateException("Script room schema capacity");
                if ("roomdata".equalsIgnoreCase(schema.getString(column))) return true;
            }
        }
        return false;
    }

    private static String scriptRoomText(Cursor cursor, int column, int limit) {
        String value = cursor.getString(column);
        if (value == null || value.length() > limit) throw new IllegalStateException("Script mention name capacity");
        return value;
    }

    /** PL favorite summaries use source contact formatting and a separate optional room nickname. */
    public String scriptFavoriteSourceName(Object expectedDb, String group, String id) throws Exception {
        if (databaseIdentity() != expectedDb) throw new IllegalStateException("Plugin database changed");
        if (id.isEmpty() || id.length() > 512 || group != null && (!isScriptChatroom(group) || group.length() > 512))
            throw new IllegalArgumentException("Favorite source identity capacity");
        if (group == null) {
            return scalar(expectedDb, "SELECT substr(" + scriptDisplayNameExpression(id)
                    + ",1,4097) FROM rcontact WHERE username=? LIMIT 1", id, 4096);
        }
        String name = internalMemberName(group, id);
        if (!name.isEmpty()) return name;
        if (databaseIdentity() != expectedDb) throw new IllegalStateException("Plugin database changed");
        try { return roomMemberName(expectedDb, group, id, true); }
        catch (android.database.SQLException olderSchema) { return roomMemberName(expectedDb, group, id, false); }
    }
    private String internalMemberName(String group, String member) throws Exception {
        String name = "";
        try { name = (String) HostReflection.invoke(memberName, null, member, group); }
        catch (Exception unavailable) { /* Source behavior: try persisted room names next. */ }
        if (name != null) name = name.trim();
        if (name != null && name.length() > 4096) throw new IllegalStateException("Directory result budget");
        if (closed) throw new java.util.concurrent.RejectedExecutionException("Directory closed");
        return name == null || name.equals(member) ? "" : name;
    }
    /** Same verified host display-name entry used by the source project, member first. */
    public String memberDisplayName(String group, String member) throws Exception {
        HostEnvironment.requireWorker();
        if (closed) throw new java.util.concurrent.RejectedExecutionException("Directory closed");
        if (group == null || member == null || group.length() > 512 || member.length() > 512)
            throw new IllegalArgumentException("Directory argument budget");
        String name = internalMemberName(group, member);
        if (!name.isEmpty()) return name;
        try { name = roomMemberName(group, member, true); }
        catch (IllegalArgumentException | java.util.concurrent.RejectedExecutionException capacity) { throw capacity; }
        catch (Exception unavailable) {
            // Older schemas can lack roomdata; the source retains aligned displayname fallback.
            name = roomMemberName(group, member, false);
        }
        return name.isEmpty() ? displayName(member) : name;
    }
    private String roomMemberName(String group, String member, boolean roomData) throws Exception {
        return roomMemberName(databaseIdentity(), group, member, roomData);
    }
    private String roomMemberName(Object db, String group, String member, boolean roomData) throws Exception {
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
    /** Read the current chat's roster from the caller's already captured account database. */
    public List<String> members(Object db, String talker) throws Exception {
        HostEnvironment.requireWorker();
        if (closed) throw new java.util.concurrent.RejectedExecutionException("Directory closed");
        if (talker == null || talker.length() > 512) throw new IllegalArgumentException("Directory argument budget");
        String value = scalar(db, "SELECT substr(memberlist,1,262145) FROM chatroom WHERE chatroomname=?", talker, 256 * 1024);
        return List.copyOf(Arrays.asList(value.split(";", 1001)));
    }
    public record EmojiNames(String[] labels, String[] aliases) { }
    private record MentionContact(String remark, String nickname) { }

    /** Ordered name projection for this room's already validated roster, not a contact export. */
    public EmojiNames emojiMemberNames(Object db, String group, List<String> ids, Runnable checkOwner) throws Exception {
        HostEnvironment.requireWorker();
        if (!isScriptChatroom(group) || group.length() > 512 || ids.isEmpty() || ids.size() > EmojiChoiceProtocol.MAX_MEMBERS)
            throw new IllegalArgumentException("Emoji roster capacity");
        var requested = java.util.Set.copyOf(ids);
        ScriptRoomFields room = readScriptRoom(db, group, true, checkOwner);
        if (room == null) throw new IllegalStateException("Emoji room unavailable");
        var groupNames = new java.util.HashMap<String, String>();
        RoomMemberNames.persistedNames(room.data(), room.members(), room.aligned(), requested, groupNames);
        var contacts = new java.util.HashMap<String, MentionContact>();
        int limit = EmojiChoiceProtocol.NAME_CHARS;
        String sql = "SELECT substr(username,1,257),substr(conRemark,1," + limit + "),substr(nickname,1," + limit +
                ") FROM rcontact WHERE username IN (" + String.join(",", java.util.Collections.nCopies(ids.size(), "?")) +
                ") LIMIT " + (ids.size() + 1);
        try (Cursor cursor = scriptDirectoryCursor(db, sql, ids.toArray(String[]::new), checkOwner)) {
            while (cursor.moveToNext()) {
                checkOwner.run();
                String id = cursor.getString(0);
                if (!requested.contains(id) || contacts.putIfAbsent(id, new MentionContact(
                        cursor.getString(1), cursor.getString(2))) != null)
                    throw new IllegalStateException("Invalid emoji roster contact");
            }
        }
        String[] labels = new String[ids.size()], aliases = new String[ids.size()];
        for (int i = 0; i < ids.size(); i++) {
            String id = ids.get(i);
            MentionContact contact = contacts.get(id);
            String remark = EmojiChoiceProtocol.displayText(contact == null ? null : contact.remark());
            String nickname = EmojiChoiceProtocol.displayText(contact == null ? null : contact.nickname());
            String groupName = EmojiChoiceProtocol.displayText(groupNames.get(id));
            labels[i] = !remark.isEmpty() ? remark : !groupName.isEmpty() ? groupName
                    : !nickname.isEmpty() ? nickname : "群成员 " + (i + 1);
            aliases[i] = groupName + '\n' + remark + '\n' + nickname;
        }
        checkScriptRosterDatabase(db, checkOwner);
        return new EmojiNames(labels, aliases);
    }

    /** Small avatars for the specified picker, in the exact already-validated room order. */
    public String[] specifiedMemberAvatars(Object db, List<String> ids, Runnable checkOwner) throws Exception {
        HostEnvironment.requireWorker();
        if (ids.isEmpty() || ids.size() > EmojiChoiceProtocol.MAX_MEMBERS)
            throw new IllegalArgumentException("Specified member capacity");
        var indexes = new java.util.HashMap<String, Integer>();
        for (int i = 0; i < ids.size(); i++) indexes.put(ids.get(i), i);
        var avatars = new String[ids.size()];
        java.util.Arrays.fill(avatars, "");
        String sql = "SELECT username,substr(CASE WHEN reserved2<>'' THEN reserved2 ELSE reserved1 END,1," +
                (EmojiChoiceProtocol.AVATAR_CHARS + 1) + ") FROM img_flag WHERE username IN (" +
                String.join(",", java.util.Collections.nCopies(ids.size(), "?")) + ") LIMIT " + ids.size();
        try (Cursor cursor = scriptDirectoryCursor(db, sql, ids.toArray(String[]::new), checkOwner)) {
            while (cursor.moveToNext()) {
                checkOwner.run();
                Integer index = indexes.get(cursor.getString(0));
                String url = cursor.getString(1);
                if (index != null && url != null && url.length() <= EmojiChoiceProtocol.AVATAR_CHARS)
                    avatars[index] = url;
            }
        }
        checkScriptRosterDatabase(db, checkOwner);
        return avatars;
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
    /** The host selects one current partition per room. Only the identifier is interpolated. */
    private static String analysisTable(String partition) {
        if (partition == null || partition.length() > 128 || !partition.matches("[A-Za-z_][A-Za-z_0-9]*"))
            throw new IllegalArgumentException("Invalid analysis partition");
        return "\"" + partition + "\"";
    }
    /** One bounded aggregate query for the report header. */
    public java.util.Map<String, Object> analysisSummary(String talker, long start, long end, String self, String partition) throws Exception {
        validateAnalysisRequest(talker, start, end, self);
        HostEnvironment.requireWorker();
        String table = analysisTable(partition);
        Object db = databaseIdentity();
        String sender = "CASE WHEN isSend=1 THEN ? WHEN instr(content, ':'||char(10))>0 THEN substr(content,1,instr(content,':'||char(10))-1) WHEN instr(content,':')>0 THEN substr(content,1,instr(content,':')-1) ELSE NULL END";
        String sql = "SELECT (SELECT COUNT(*) FROM " + table + " WHERE talker=?) AS historyTotal,"
                + "COUNT(*) AS periodTotal,COUNT(DISTINCT " + sender + ") AS speakers FROM " + table + " "
                + "WHERE talker=? AND type NOT IN (10000) AND createTime>=? AND createTime<=?";
        try (Cursor cursor = (Cursor) HostReflection.invoke(query, db, sql,
                new String[]{talker, self, talker, Long.toString(start), Long.toString(end)})) {
            if (cursor == null || !cursor.moveToFirst()) return java.util.Map.of();
            java.util.LinkedHashMap<String, Object> row = new java.util.LinkedHashMap<>();
            for (String name : new String[]{"historyTotal", "periodTotal", "speakers"}) {
                int index = cursor.getColumnIndexOrThrow(name);
                row.put(name, cursor.isNull(index) ? 0L : cursor.getLong(index));
            }
            return java.util.Map.copyOf(row);
        }
    }
    /** Top 50 ranked message senders, with identities and counts only. */
    public List<java.util.Map<String, Object>> analysisRanking(String talker, long start, long end, String self, String partition) throws Exception {
        validateAnalysisRequest(talker, start, end, self);
        HostEnvironment.requireWorker();
        String table = analysisTable(partition);
        Object db = databaseIdentity();
        String sender = "CASE WHEN isSend=1 THEN ? WHEN instr(content, ':'||char(10))>0 " +
                "THEN substr(content,1,instr(content,':'||char(10))-1) " +
                "WHEN instr(content,':')>0 THEN substr(content,1,instr(content,':')-1) ELSE NULL END";
        String sql = "SELECT " + sender + " AS sender,COUNT(*) AS cnt FROM " + table + " " +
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
    public List<java.util.Map<String, Object>> analysisMessages(String talker, long start, long end, int limit, String partition) throws Exception {
        validateAnalysisRequest(talker, start, end, "");
        HostEnvironment.requireWorker();
        if (limit < 1 || limit > 1500) throw new IllegalArgumentException("Analysis row limit");
        String table = analysisTable(partition);
        Object db = databaseIdentity();
        String sql = "SELECT substr(content,1,4097) AS content,type,createTime,isSend FROM " + table + " " +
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
