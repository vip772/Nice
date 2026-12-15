package com.nice.mm.runtime.plugin;

import android.database.Cursor;
import com.nice.mm.core.host.HostNotReadyException;
import com.nice.mm.core.host.HostReflection;
import com.nice.mm.runtime.host.HostDirectory;
import com.nice.mm.runtime.host.HostLocators;
import com.nice.mm.runtime.host.HostEnvironment;
import java.lang.reflect.Method;
import java.util.*;
import t.mma.hooks.items.script.ScriptMessageBean;

/** Worker-only account-bound database access. Never owns or closes a WeChat database. */
public final class PluginData implements AutoCloseable {
    private final PluginOwner owner;
    private HostDirectory directory;
    private PlFavoriteReader favorites;
    private String account;
    private java.lang.ref.WeakReference<Object> identity;
    PluginData(PluginOwner owner) { this.owner = owner; }
    private HostDirectory openDirectory() throws Exception {
        owner.requireWorker();
        if (directory == null) directory = HostLocators.directory(HostEnvironment.capture(owner.application));
        return directory;
    }
    private HostDirectory directory() throws Exception {
        HostDirectory host = openDirectory();
        Object db = host.databaseIdentity();
        bindAccount(host, db, host.account(), false);
        return host;
    }
    private void bindAccount(HostDirectory host, Object db, String current, boolean requireNonBlankPlAccount) throws Exception {
        if(host.databaseIdentity()!=db || (identity!=null && identity.get()!=db))throw new IllegalStateException("Plugin database changed");
        if (requireNonBlankPlAccount && PlScriptSettings.isBlank(current)) throw new HostNotReadyException();
        if(identity==null)identity=new java.lang.ref.WeakReference<>(db);
        if (current.isEmpty()) throw new IllegalStateException("Account unavailable");
        if (account == null) account = current;
        if (!account.equals(current)) {
            throw new IllegalStateException("Plugin account changed");
        }
    }
    public String account() throws Exception { directory(); return account; }

    String plLoginWxid() throws Exception { return plLogin(false); }
    String plLoginAlias() throws Exception { return plLogin(true); }
    private String plLogin(boolean includeAlias) throws Exception {
        owner.requireEnteredWorker();
        try {
            HostDirectory host = openDirectory();
            Object db = host.databaseIdentity();
            HostDirectory.ScriptAccount profile = includeAlias ? host.scriptAccountAlias() : null;
            bindAccount(host, db, profile == null ? host.account() : profile.id(), true);
            owner.check();
            if (profile == null) return account;
            return PlScriptSettings.isBlank(profile.alias()) ? PlScriptCompatibility.trimSpaces(account) : profile.alias();
        } catch (HostNotReadyException notReady) {
            owner.check();
            if (identity != null) throw notReady;
            return "";
        }
    }
    private <T> T read(java.util.concurrent.Callable<T> operation) throws Exception {
        HostDirectory host=directory();Object db=host.databaseIdentity();
        T result=operation.call();
        verify(host,db);return result;
    }
    private void verify(HostDirectory host,Object db) throws Exception {
        owner.check();
        if(host.databaseIdentity()!=db || !host.account().equals(account))
            throw new IllegalStateException("Database or account changed during operation");
    }
    public String name(String id) throws Exception { return read(()->directory.displayName(id)); }
    String plContactName(String id, HostDirectory.ScriptContactText field) throws Exception {
        owner.requireEnteredWorker();
        if (id == null || PlScriptSettings.isBlank(id)) return "";
        return read(() -> directory.scriptContactName(id, field));
    }
    int plGroupMemberCount(String id) throws Exception {
        owner.requireEnteredWorker();
        if (!HostDirectory.isScriptChatroom(id)) return 0;
        return read(() -> directory.scriptGroupMemberCount(id));
    }
    List<String> plGroupMemberList(String id) throws Exception {
        owner.requireEnteredWorker();
        if (!HostDirectory.isScriptChatroom(id)) return List.of();
        return readPlDirectory((host, db) -> host.scriptGroupMemberList(db, id, owner::check));
    }
    String plRoomName(String room, String member, HostDirectory.ScriptRoomName kind) throws Exception {
        owner.requireEnteredWorker();
        if (!owner.plCompatible()) throw new IllegalStateException("PL invocation required");
        if (member == null || PlScriptSettings.isBlank(member)) return "";
        String scope = room == null || PlScriptSettings.isBlank(room) ? null : room;
        if (scope == null && (kind == HostDirectory.ScriptRoomName.GROUP_MEMBER || kind == HostDirectory.ScriptRoomName.GROUP_NICK))
            return "";
        return readPlDirectory((host, db) -> {
            var history = HostPluginRuntime.roomHistory(owner, db, account, scope);
            String result = host.scriptRoomName(db, scope, member, kind, owner::check, history);
            history.verify(host);
            return result;
        });
    }
    List<Map<String, Object>> plGroupMemberDetails(String id) throws Exception {
        owner.requireEnteredWorker();
        if (!owner.plCompatible()) throw new IllegalStateException("PL invocation required");
        if (!HostDirectory.isScriptChatroom(id)) return List.of();
        return readPlDirectory((host, db) -> {
            for (int attempt = 1; ; attempt++) {
                var history = HostPluginRuntime.roomHistory(owner, db, account, id);
                var result = host.scriptGroupMemberDetails(db, id, owner::check, history);
                history.verify(host);
                if (!result.isEmpty() || attempt == 5) return result;
                verify(host, db);
                try { Thread.sleep(250); } // Already entered on the existing serial script worker.
                catch (InterruptedException stopped) { Thread.currentThread().interrupt(); throw stopped; }
                verify(host, db);
            }
        });
    }
    String plRoomName(String room, String member, HostDirectory.ScriptRoomName kind,
                      java.util.function.Function<String, String> priorName) throws Exception {
        owner.requireEnteredWorker();
        if (member == null || PlScriptSettings.isBlank(member)) return "";
        String scope = room == null || PlScriptSettings.isBlank(room) ? null : room;
        if (scope == null && (kind == HostDirectory.ScriptRoomName.GROUP_MEMBER || kind == HostDirectory.ScriptRoomName.GROUP_NICK))
            return "";
        return readPlDirectory((host, db) -> host.scriptRoomName(db, scope, member, kind, owner::check, priorName));
    }
    List<Map<String, Object>> plGroupMemberDetails(String id, java.util.function.Function<String, String> priorName)
            throws Exception {
        owner.requireEnteredWorker();
        if (!HostDirectory.isScriptChatroom(id)) return List.of();
        return readPlDirectory((host, db) -> host.scriptGroupMemberDetails(db, id, owner::check, priorName));
    }
    String plAvatarUrl(String id, boolean big) throws Exception {
        owner.requireEnteredWorker();
        if (id == null || PlScriptSettings.isBlank(id)) return "";
        return readPlDirectory((host, db) -> host.scriptAvatarUrl(db, id, big));
    }
    List<String> plContactLabelMembers(String key, boolean byName) throws Exception {
        owner.requireEnteredWorker();
        if (key == null || PlScriptSettings.isBlank(key)) return List.of();
        return readPlDirectory((host, db) -> host.scriptContactLabelMembers(db, key, byName, owner::check));
    }
    <T> List<T> plContactLabels(java.util.function.Function<HostDirectory.ScriptLabelRow, T> convert) throws Exception {
        owner.requireEnteredWorker();
        return readPlDirectory((host, db) -> {
            var rows = host.scriptContactLabels(db, owner::check);
            var result = new ArrayList<T>(rows.size());
            for (var row : rows) {
                owner.check();
                result.add(convert.apply(row));
            }
            return result;
        });
    }
    <T> List<T> plContactList(boolean official, boolean includeEncryptedId,
                             java.util.function.Function<HostDirectory.ScriptContactRow, T> project) throws Exception {
        owner.requireEnteredWorker();
        return readPlDirectory((host, db) -> host.scriptContactList(db, official, includeEncryptedId, owner::check, project));
    }
    <T> List<T> plGroupList(java.util.function.Function<HostDirectory.ScriptGroupRow, T> project) throws Exception {
        owner.requireEnteredWorker();
        return readPlDirectory((host, db) -> host.scriptGroupList(db, owner::check, project));
    }
    int plUnreadCount(String talker) throws Exception {
        owner.requireEnteredWorker();
        String id = talker == null ? "" : PlScriptCompatibility.trimSpaces(talker);
        if (id.isEmpty()) return 0;
        return readPlDirectory((host, db) -> host.scriptUnreadCount(db, id, owner::check));
    }
    int plAllUnreadCount() throws Exception {
        owner.requireEnteredWorker();
        return readPlDirectory((host, db) -> host.scriptUnreadCount(db, null, owner::check));
    }
    List<Map<String, Object>> plFavoriteList(int limit) throws Exception { return readFavorites(0, limit); }
    Map<String, Object> plFavorite(long id) throws Exception {
        owner.requireEnteredWorker();
        if (id <= 0) return null;
        var result = readFavorites(id, 1);
        return result.isEmpty() ? null : result.get(0);
    }
    private List<Map<String, Object>> readFavorites(long id, int limit) throws Exception {
        owner.requireEnteredWorker();
        if (!owner.plCompatible()) throw new IllegalStateException("PL invocation required");
        try {
            return readPlDirectory((host, db) -> {
                if (favorites == null) favorites = new PlFavoriteReader(owner.application.getClassLoader(), owner.feature.hostProfile());
                return favorites.read(id, limit, owner::check, () -> verify(host, db),
                        (group, person) -> host.scriptFavoriteSourceName(db, group, person));
            });
        } catch (Exception | LinkageError unavailable) {
            owner.check();
            return List.of();
        }
    }
    Object plProfileField(String id, HostDirectory.ScriptProfileField field) throws Exception {
        owner.requireEnteredWorker();
        if (id == null || PlScriptSettings.isBlank(id))
            return field == HostDirectory.ScriptProfileField.GENDER ? 0 : "";
        return readPlDirectory((host, db) -> host.scriptProfileField(db, account, id, field));
    }
    @FunctionalInterface private interface PlDirectoryRead<T> { T read(HostDirectory host, Object db) throws Exception; }
    PlStoredMessageEvent plReadInsertedMessage(PlStoredMessageTap tap, PlStoredMessageTap.Stamp stamp) throws Exception {
        owner.requireEnteredWorker();
        HostDirectory host = openDirectory();
        Object db = host.databaseIdentity();
        // Never bind an account to an old event while its inbox was waiting behind a reload.
        if (db != stamp.database().get() || stamp.storage().get() == null) return null;
        bindAccount(host, db, host.account(), true);
        owner.check();
        PlStoredMessageEvent value = tap.read(stamp, db, account);
        verify(host, db);
        if (host.databaseIdentity() != db) return null;
        owner.check();
        return value;
    }
    ScriptMessageBean plReadMenuMessage(PlMessageMenus.Selection selection, Runnable active) throws Exception {
        owner.requireEnteredWorker();
        var reader = selection.reader();
        var epoch = selection.epoch();
        if (!owner.plCompatible() || !reader.matches(epoch)) return null;
        HostDirectory host = openDirectory();
        Object db = host.databaseIdentity();
        if (db != epoch.db().get()) return null;
        bindAccount(host, db, host.account(), true);
        active.run();
        var session = reader.open(db, account);
        if (session == null || !reader.matches(epoch)) return null;
        var value = reader.readMenu(session, selection.stamp(), active);
        if (value == null) return null;
        verify(host, db);
        active.run();
        return reader.matches(epoch) && reader.current(session) ? value : null;
    }
    private <T> T readPlDirectory(PlDirectoryRead<T> operation) throws Exception {
        HostDirectory host = directory();
        Object db = identity.get();
        T result = operation.read(host, db);
        verify(host, db);
        if (host.databaseIdentity() != db) throw new IllegalStateException("Database changed during account check");
        owner.check();
        return result;
    }
    Map<String, String> plMentionNames(String group, Set<String> members) throws Exception {
        owner.requireEnteredWorker();
        return readPlDirectory((host, db) -> host.scriptMentionNames(db, group, members, owner::check));
    }
    public String memberName(String group,String member) throws Exception { return read(()->directory.memberDisplayName(group,member)); }
    public List<String> groups() throws Exception { return read(()->directory.groups()); }
    public List<String> members(String group) throws Exception { return read(()->directory.members(group)); }
    public HostDirectory.ContactPage friends(String after) throws Exception { return read(()->directory.contactsAfter(after)); }
    public List<Map<String,Object>> query(String sql,String[] arguments,int maxRows) throws Exception {
        owner.requireWorker();
        validate(sql,arguments,true);
        if (maxRows<1 || maxRows>1000) throw new IllegalArgumentException("Query row capacity");
        HostDirectory host=directory();
        Object db=host.databaseIdentity();
        Method query=HostReflection.findMethod(db.getClass(),"B",String.class,String[].class);
        List<Map<String,Object>> rows=new ArrayList<>();
        int bytes=0;
        try(Cursor cursor=(Cursor)HostReflection.invoke(query,db,sql,arguments)) {
            if(cursor==null) throw new IllegalStateException("Query cursor unavailable");
            String[] columns=cursor.getColumnNames();
            if(columns.length>32) throw new IllegalArgumentException("Query column capacity");
            while(cursor.moveToNext()) {
                owner.check();
                if(rows.size()>=maxRows) throw new IllegalArgumentException("Query result truncated; use pagination");
                Map<String,Object> row=new LinkedHashMap<>();
                for(int i=0;i<columns.length;i++) {
                    Object value=switch(cursor.getType(i)) {
                        case Cursor.FIELD_TYPE_NULL -> null;
                        case Cursor.FIELD_TYPE_INTEGER -> cursor.getLong(i);
                        case Cursor.FIELD_TYPE_FLOAT -> cursor.getDouble(i);
                        case Cursor.FIELD_TYPE_BLOB -> throw new IllegalArgumentException("Query BLOB requires explicit host API");
                        default -> cursor.getString(i);
                    };
                    if(value instanceof String text && text.length()>16384) throw new IllegalArgumentException("Query cell capacity");
                    bytes+=columns[i].length()*2+32+(value instanceof String text?text.length()*2:8);
                    if(bytes>1024*1024) throw new IllegalArgumentException("Query byte capacity");
                    row.put(columns[i],value);
                }
                rows.add(row);
            }
        }
        verify(host,db);
        return rows;
    }
    /** Explicit mutation API. No transaction, DDL or silent retry; returns after native execution. */
    public void write(String expectedAccount,String sql,Object[] arguments) throws Exception {
        owner.requireWorker();
        if(arguments==null)throw new IllegalArgumentException("SQL arguments");
        for(Object value:arguments)if(value!=null && !(value instanceof String) && !(value instanceof Number) && !(value instanceof byte[]) && !(value instanceof Boolean))throw new IllegalArgumentException("SQL argument type");
        for(Object value:arguments)if(value instanceof byte[] bytes && bytes.length>16384)throw new IllegalArgumentException("SQL argument capacity");
        String[] checked=Arrays.stream(arguments).map(value->value==null?null:String.valueOf(value)).toArray(String[]::new);
        validate(sql,checked,false);
        HostDirectory host=directory();
        if(!account.equals(expectedAccount)) throw new IllegalArgumentException("Write account mismatch");
        Object wrapper=host.databaseIdentity();
        Object db=host.writeDatabaseIdentity();
        Method exec=HostReflection.findMethod(db.getClass(),"execSQL",String.class,Object[].class);
        owner.check();
        HostReflection.invoke(exec,db,sql,arguments);
        try { verify(host,wrapper); } catch(Exception changed) { throw new IllegalStateException("Write identity changed; result ambiguous; do not retry",changed); }
    }
    static void validate(String sql,String[] args,boolean read) {
        if(sql==null || sql.length()>8192 || args==null || args.length>128) throw new IllegalArgumentException("SQL capacity");
        String upper=sql.stripLeading().toUpperCase(Locale.ROOT);
        if(!(read?upper.startsWith("SELECT "):upper.matches("(?s)^(INSERT|UPDATE|DELETE)\\s.*"))
                || sql.contains(";") || sql.contains("--") || sql.contains("/*")
                || upper.contains("LOAD_EXTENSION") || upper.contains("WRITEFILE")
                || upper.contains("READFILE") || upper.contains("ATTACH") || upper.contains("PRAGMA"))
            throw new IllegalArgumentException("SQL operation rejected");
        for(String value:args) if(value!=null && value.length()>16384) throw new IllegalArgumentException("SQL argument capacity");
    }
    @Override public void close() { if(directory!=null) directory.close(); directory=null; account=null; identity=null; favorites=null; }
}
