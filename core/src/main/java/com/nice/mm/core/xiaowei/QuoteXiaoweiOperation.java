package com.nice.mm.core.xiaowei;

import java.util.Objects;

/** One fixed-recipient assistant request. Native dispatch is an irreversible single attempt. */
public final class QuoteXiaoweiOperation {
    public enum State { PREPARING, PROCESSING, READY, SENDING, SENT, FAILED, CLOSED }
    public record Source(String talker, long localId, long serverId, boolean text) {
        public Source(String talker, long localId, long serverId) { this(talker, localId, serverId, false); }
        public Source {
            if (talker == null || talker.isBlank() || talker.length() > 512 || localId <= 0 || serverId <= 0)
                throw new IllegalArgumentException("Quote source identity");
        }
    }
    public record Snapshot(String id, State state, int revision, boolean attempted) { }
    private final String id;
    private final String account;
    private final Source source;
    private final String prompt;
    private State state = State.PREPARING;
    private int revision = 1;
    private boolean attempted;

    public QuoteXiaoweiOperation(String id, String account, Source source, String prompt) {
        if (id == null || id.isBlank() || id.length() > 128 || account == null || account.isBlank()
                || account.length() > 512 || prompt == null || prompt.isBlank() || prompt.length() > 2048)
            throw new IllegalArgumentException("Quote operation capacity");
        this.id = id;
        this.account = account;
        this.source = Objects.requireNonNull(source);
        this.prompt = prompt;
    }

    public String id() { return id; }
    public String account() { return account; }
    public Source source() { return source; }
    public String prompt() { return prompt; }
    public synchronized Snapshot snapshot() { return new Snapshot(id, state, revision, attempted); }
    public synchronized boolean processing() { return change(State.PREPARING, State.PROCESSING); }
    /** A displayed answer and a later attachment must never share a send revision. */
    public synchronized boolean reviseAnswer() {
        if (state != State.PROCESSING) return false;
        revision++;
        return true;
    }
    public synchronized boolean ready() { return change(State.PROCESSING, State.READY); }
    public synchronized boolean beginSend(String operation, int expectedRevision, String currentAccount) {
        return beginSend(operation, expectedRevision, currentAccount, State.READY);
    }
    /** Only the owner of the displayed answer can authorize this transition. */
    public synchronized boolean beginTextSend(String operation, int expectedRevision, String currentAccount) {
        return beginSend(operation, expectedRevision, currentAccount, State.PROCESSING);
    }
    private boolean beginSend(String operation, int expectedRevision, String currentAccount, State required) {
        if (!id.equals(operation) || !account.equals(currentAccount) || revision != expectedRevision
                || state != required || attempted) return false;
        state = State.SENDING;
        revision++;
        return true;
    }
    /** Called immediately before the first native invocation, after all reversible preflight checks. */
    public synchronized boolean dispatch() {
        if (state != State.SENDING || attempted) return false;
        attempted = true;
        return true;
    }
    public synchronized boolean sent() { return attempted && change(State.SENDING, State.SENT); }
    public synchronized boolean fail() {
        if (state == State.CLOSED || state == State.SENT || state == State.FAILED) return false;
        state = State.FAILED;
        revision++;
        return true;
    }
    public synchronized boolean close() {
        if (state == State.CLOSED) return false;
        state = State.CLOSED;
        revision++;
        return true;
    }
    private boolean change(State expected, State next) {
        if (state != expected) return false;
        state = next;
        revision++;
        return true;
    }
}
