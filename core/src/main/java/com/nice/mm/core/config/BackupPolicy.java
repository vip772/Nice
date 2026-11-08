package com.nice.mm.core.config;

/** Persistent settings must explicitly declare backup behavior. */
public enum BackupPolicy {
    INCLUDE,
    EXCLUDE_EPHEMERAL,
    EXCLUDE_SENSITIVE
}
