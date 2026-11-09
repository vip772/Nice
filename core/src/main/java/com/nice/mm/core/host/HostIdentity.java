package com.nice.mm.core.host;
import java.util.List;
import java.util.Objects;
/** Immutable runtime snapshot. Loader identity prevents reusing metadata across patch loaders. */
public record HostIdentity(String packageName, String process, long version, long updateTime,
                           ClassLoader loader, List<Source> sources) {
    public record Source(String path, long size, long modified) {
        public Source { Objects.requireNonNull(path); }
    }
    public HostIdentity {
        Objects.requireNonNull(packageName); Objects.requireNonNull(process); Objects.requireNonNull(loader);
        sources = List.copyOf(sources);
        if (sources.isEmpty() || sources.size() > 32) throw new IllegalArgumentException("Host DEX sources");
    }
}
