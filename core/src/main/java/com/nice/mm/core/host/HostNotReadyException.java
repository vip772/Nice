package com.nice.mm.core.host;

/** A verified host dependency is temporarily absent, rather than an unsupported binding or error. */
public final class HostNotReadyException extends IllegalStateException {
    private static final long serialVersionUID = 1L;

    public HostNotReadyException() {
        super("Host database is not ready");
    }
}
