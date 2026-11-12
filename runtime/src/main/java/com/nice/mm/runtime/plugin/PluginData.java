package com.nice.mm.runtime.plugin;

import android.database.Cursor;
import com.nice.mm.core.host.HostReflection;
import com.nice.mm.runtime.host.HostDirectory;
import com.nice.mm.runtime.host.HostLocators;
import com.nice.mm.runtime.host.HostEnvironment;
import java.lang.reflect.Method;
import java.util.*;

/** Worker-only account-bound database access. Never owns or closes a WeChat database. */
public final class PluginData implements AutoCloseable {
    private final PluginOwner owner;
    private HostDirectory directory;
    private String account;
    private java.lang.ref.WeakReference<Object> identity;
    PluginData(PluginOwner owner) { this.owner = owner; }
    private HostDirectory directory() throws Exception {
        owner.requireWorker();
        if (directory == null) directory = HostLocators.directory(HostEnvironment.capture(owner.application));
        Object db=directory.databaseIdentity();
        String current = directory.account();
        if(directory.databaseIdentity()!=db || (identity!=null && identity.get()!=db))throw new IllegalStateException("Plugin database changed");
        if(identity==null)identity=new java.lang.ref.WeakReference<>(db);
        if (current.isEmpty()) throw new IllegalStateException("Account unavailable");
        if (account == null) account = current;
        if (!account.equals(current)) {
            throw new IllegalStateException("Plugin account changed");
        }
        return directory;
    }
    public String account() throws Exception { directory(); return account; }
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
    @Override public void close() { if(directory!=null) directory.close(); directory=null; account=null; identity=null; }
}