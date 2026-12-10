package com.nice.mm.runtime.host.payment;

import com.nice.mm.core.lifecycle.StateCapacity;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.concurrent.RejectedExecutionException;

/** Generation-owned raw SQL journal. Events contain only immutable business snapshots.
 * Keys identify a database and calling thread, never Java Handle wrappers.
 * This journal does not establish native connection identity. An adapter must verify that
 * each observed statement and business event belongs to the same native transaction.
 * All callers must observe successful control statements on that same thread.
 */
public final class PaymentSqlTransactions implements AutoCloseable {
    private final StateCapacity events;
    private final StateCapacity bytes;
    private final StateCapacity transactions;
    public PaymentSqlTransactions() { this(PaymentTransactionCapacity.redPacketSql()); }
    /** A dedicated adapter supplies independent cross-generation reservations. */
    public PaymentSqlTransactions(PaymentTransactionCapacity.Domain domain) {
        this(java.util.Objects.requireNonNull(domain).events(), domain.bytes(), domain.transactions());
    }
    public PaymentSqlTransactions(StateCapacity eventDomain, StateCapacity byteDomain, StateCapacity transactionDomain) {
        events = new StateCapacity(256, java.util.Objects.requireNonNull(eventDomain));
        bytes = new StateCapacity(2L * 1024 * 1024, java.util.Objects.requireNonNull(byteDomain));
        transactions = new StateCapacity(16, java.util.Objects.requireNonNull(transactionDomain));
    }
    private record Event(long bytes, Runnable action) { }
    private record Savepoint(String name, int offset) { }
    private static final class Journal {
        final List<Event> events = new ArrayList<>();
        final List<Savepoint> savepoints = new ArrayList<>();
        long nativeConnection;
        final boolean explicit;
        Journal(boolean explicit) { this.explicit = explicit; }
    }
    private final IdentityHashMap<Object, IdentityHashMap<Thread, Journal>> databases = new IdentityHashMap<>();
    private boolean closed;

    public enum Kind { OTHER, BEGIN, COMMIT, ROLLBACK, SAVEPOINT, RELEASE, ROLLBACK_TO, UNSUPPORTED }
    public record Control(Kind kind, String name) { }
    /** Bounded lexical scanner, not substring matching; quoted savepoint identifiers are supported. */
    public static Control parse(String sql) {
        if (sql == null) return new Control(Kind.OTHER, null);
        Lexer lexer = new Lexer(sql);
        String first = lexer.next();
        if (lexer.bad) return new Control(Kind.UNSUPPORTED, null);
        if (first == null) return new Control(Kind.OTHER, null);
        if (lexer.quoted) return new Control(Kind.OTHER, null);
        String keyword = first.toUpperCase(java.util.Locale.ROOT);
        Kind kind = switch (keyword) {
            case "BEGIN" -> Kind.BEGIN;
            case "COMMIT", "END" -> Kind.COMMIT;
            case "ROLLBACK" -> Kind.ROLLBACK;
            case "SAVEPOINT" -> Kind.SAVEPOINT;
            case "RELEASE" -> Kind.RELEASE;
            default -> Kind.OTHER;
        };
        if (kind == Kind.OTHER) return new Control(kind, null);
        if (sql.length() > 4096) return new Control(Kind.UNSUPPORTED, null);
        String next = lexer.next(), name = null;
        boolean nextQuoted = lexer.quoted;
        if (kind == Kind.BEGIN) {
            if (eq(next,"DEFERRED") || eq(next,"IMMEDIATE") || eq(next,"EXCLUSIVE")) next=lexer.next();
            if (eq(next,"TRANSACTION")) next=lexer.next();
        } else if (kind == Kind.COMMIT) {
            if (eq(next,"TRANSACTION")) next=lexer.next();
        } else if (kind == Kind.ROLLBACK) {
            if (eq(next,"TRANSACTION")) next=lexer.next();
            if (eq(next,"TO")) {
                kind=Kind.ROLLBACK_TO; next=lexer.next();
                if (!lexer.quoted && eq(next,"SAVEPOINT")) next=lexer.next();
                name=next; next=lexer.next();
            }
        } else {
            if (kind == Kind.RELEASE && !nextQuoted && eq(next,"SAVEPOINT")) next=lexer.next();
            name=next; next=lexer.next();
        }
        if (";".equals(next)) next=lexer.next();
        if (next != null || lexer.bad || ((kind == Kind.SAVEPOINT || kind == Kind.RELEASE || kind == Kind.ROLLBACK_TO)
                && (name == null || name.length() > 512 || ";".equals(name)))) return new Control(Kind.UNSUPPORTED,null);
        return new Control(kind,name);
    }
    private static boolean eq(String a, String b) {
        if (a == null || b == null || a.length() != b.length()) return false;
        // SQLite identifier comparison folds ASCII only, not Java Unicode case pairs.
        for (int i = 0; i < a.length(); i++) {
            char left = a.charAt(i), right = b.charAt(i);
            if (left >= 'A' && left <= 'Z') left += 'a' - 'A';
            if (right >= 'A' && right <= 'Z') right += 'a' - 'A';
            if (left != right) return false;
        }
        return true;
    }
    private static final class Lexer {
        final String sql; int position; boolean bad, quoted;
        Lexer(String sql) { this.sql=sql; }
        String next() {
            quoted=false;
            int limit=Math.min(sql.length(),4096);
            while (position < limit) {
                char c=sql.charAt(position);
                if (Character.isWhitespace(c)) { position++; continue; }
                if (c=='-' && position+1<limit && sql.charAt(position+1)=='-') {
                    position+=2;while(position<limit && sql.charAt(position)!='\n' && sql.charAt(position)!='\r')position++;continue;
                }
                if (c=='/' && position+1<limit && sql.charAt(position+1)=='*') {
                    int end=position+2;
                    while(end+1<limit && !(sql.charAt(end)=='*' && sql.charAt(end+1)=='/'))end++;
                    if(end+1>=limit){bad=true;position=limit;return null;}position=end+2;continue;
                }
                break;
            }
            if(position==limit) { if(sql.length()>limit)bad=true;return null; }
            char c=sql.charAt(position++);
            if(c==';')return ";";
            int start=position-1;
            if(c=='\'' || c=='"' || c=='`' || c=='[') {
                quoted=true;
                char close=c=='['?']':c;StringBuilder name=new StringBuilder();
                while(position<limit) {
                    char ch=sql.charAt(position++);
                    if(ch==close) {
                        if(position<limit && sql.charAt(position)==close && c!='[') {name.append(ch);position++;continue;}
                        return name.toString();
                    }
                    name.append(ch);
                }
                bad=true;return null;
            }
            while(position<limit) {
                c=sql.charAt(position);
                if(!Character.isLetterOrDigit(c) && c!='_' && c!='$')break;
                position++;
            }
            return sql.substring(start,position);
        }
    }
    private Journal journal(Object db) {
        var byThread=databases.get(db);return byThread==null?null:byThread.get(Thread.currentThread());
    }
    public synchronized boolean releaseEndsTransaction(Object db, String name) {
        Journal current=journal(db);
        if(current==null || current.explicit)return false;
        for(int i=current.savepoints.size()-1;i>=0;i--)
            if(eq(current.savepoints.get(i).name(),name))return i==0;
        return false;
    }
    public synchronized void verifyConnection(Object db, long connection) {
        if (closed) return;
        Journal current=journal(db);
        if (current==null) return;
        if (connection==0 || (current.nativeConnection!=0 && current.nativeConnection!=connection)) {
            discard(db);
            throw new IllegalStateException("Payment native connection changed");
        }
        current.nativeConnection=connection;
    }
    public synchronized boolean active(Object db) { return !closed && journal(db)!=null; }
    /** Returns false only when there is no observed SQL transaction. */
    public synchronized boolean add(Object db, long estimate, Runnable event) {
        if(closed)return false;
        Journal journal=journal(db);if(journal==null)return false;
        if(estimate<0)throw new IllegalArgumentException();
        events.replace(0,1);
        try { bytes.replace(0,estimate); }
        catch(RuntimeException failure){events.replace(1,0);throw failure;}
        try { journal.events.add(new Event(estimate,java.util.Objects.requireNonNull(event))); }
        catch(RuntimeException | Error failure){bytes.replace(estimate,0);events.replace(1,0);throw failure;}
        return true;
    }
    /** Apply only after the actual statement succeeded. Host errors must not fabricate a commit. */
    public void succeeded(Object db, Control control) {
        Journal delivery=null;
        synchronized(this) {
            if(closed || control.kind()==Kind.OTHER)return;
            Journal current=journal(db);
            switch(control.kind()) {
                case BEGIN, SAVEPOINT -> {
                    if(current==null) {
                        transactions.replace(0,1);
                        current=new Journal(control.kind()==Kind.BEGIN);
                        try { databases.computeIfAbsent(db,ignored->new IdentityHashMap<>()).put(Thread.currentThread(),current); }
                        catch(RuntimeException | Error failure){transactions.replace(1,0);throw failure;}
                    } else if(control.kind()==Kind.BEGIN)throw new IllegalStateException("Unexpected nested SQL begin");
                    if(control.kind()==Kind.SAVEPOINT) {
                        if(current.savepoints.size()>=64)throw new RejectedExecutionException("SQL savepoint capacity");
                        current.savepoints.add(new Savepoint(control.name(),current.events.size()));
                    }
                }
                case COMMIT -> { if(current!=null){detach(db);delivery=current;} }
                case ROLLBACK -> { if(current!=null){detach(db);release(current,0);transactions.replace(1,0);} }
                case RELEASE, ROLLBACK_TO -> {
                    if(current==null)throw new IllegalStateException("Unobserved SQL savepoint");
                    int index=current.savepoints.size()-1;
                    while(index>=0 && !eq(current.savepoints.get(index).name(),control.name()))index--;
                    if(index<0)throw new IllegalStateException("Unknown SQL savepoint");
                    if(control.kind()==Kind.ROLLBACK_TO) {
                        release(current,current.savepoints.get(index).offset());
                        current.savepoints.subList(index+1,current.savepoints.size()).clear();
                    } else {
                        current.savepoints.subList(index,current.savepoints.size()).clear();
                        if(current.savepoints.isEmpty() && !current.explicit){detach(db);delivery=current;}
                    }
                }
                case UNSUPPORTED -> throw new IllegalStateException("Unsupported SQL control statement");
                default -> { }
            }
        }
        if(delivery!=null)deliver(delivery);
    }
    private void detach(Object db) {
        var byThread=databases.get(db);byThread.remove(Thread.currentThread());if(byThread.isEmpty())databases.remove(db);
    }
    private void release(Journal journal,int offset) {
        for(int i=journal.events.size()-1;i>=offset;i--) {
            Event event=journal.events.remove(i);bytes.replace(event.bytes(),0);events.replace(1,0);
        }
    }
    private void deliver(Journal journal) {
        Throwable first=null;
        try {
            for(Event event:journal.events) {
                synchronized(this){if(closed)break;}
                try{event.action().run();}catch(RuntimeException | Error failure){if(first==null)first=failure;}
            }
        } finally { synchronized(this){release(journal,0);transactions.replace(1,0);} }
        if(first instanceof Error error)throw error;
        if(first instanceof RuntimeException failure)throw failure;
    }
    public synchronized boolean hasPendingEvents(Object db) {
        Journal current = journal(db);
        return current != null && !current.events.isEmpty();
    }
    /** Includes detached deliveries whose callbacks are still entered. */
    public boolean isDrained() { return transactions.used() == 0; }

    /** Used for ambiguous host failures; no events from that transaction may escape afterwards. */
    public synchronized void discard(Object db) {
        Journal current=journal(db);if(current==null)return;detach(db);release(current,0);transactions.replace(1,0);
    }
    @Override public synchronized void close() {
        closed=true;
        for(var byThread:databases.values())for(Journal journal:byThread.values()){release(journal,0);transactions.replace(1,0);}
        databases.clear();
    }
}
