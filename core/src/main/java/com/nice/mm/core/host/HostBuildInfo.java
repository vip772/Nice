package com.nice.mm.core.host;

import java.util.List;
import java.util.Objects;

/** ZIP metadata identifies a build; it is not an APK signature or an integrity check. */
public record HostBuildInfo(String packageName, long versionCode, String versionName, long updateTime,
                            List<SourceInventory> sources, boolean loaderSourcesVerified) {
    public record DexEntry(String name, long size, long crc) {
        public DexEntry {
            Objects.requireNonNull(name);
            if (name.length() > 64 || size < 0 || crc < 0) throw new IllegalArgumentException("DEX metadata");
        }
    }
    public record SourceInventory(HostIdentity.Source source, List<DexEntry> dexEntries, int archiveEntries) {
        public SourceInventory {
            Objects.requireNonNull(source);
            dexEntries = List.copyOf(dexEntries);
            if (dexEntries.size() > 32 || archiveEntries < 0 || archiveEntries > 65536)
                throw new IllegalArgumentException("DEX inventory budget");
        }
    }
    public HostBuildInfo {
        Objects.requireNonNull(packageName);
        Objects.requireNonNull(versionName);
        sources = List.copyOf(sources);
        if (sources.isEmpty() || sources.size() > 32) throw new IllegalArgumentException("Host source budget");
    }
}
