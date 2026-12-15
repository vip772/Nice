package com.nice.mm.core.host;

/** Selected by the runtime's version-specific build evidence, never by a version label alone. */
public enum HostProfile {
    UNKNOWN(-1), V8078_3180(3180), V8080_3220(3220);
    private final long versionCode;
    HostProfile(long versionCode) { this.versionCode = versionCode; }
    public boolean recognized() { return this != UNKNOWN; }
    public long versionCode() { return versionCode; }
}
