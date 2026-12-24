package com.nice.mm.core.host;
import java.util.List;
import java.util.Objects;
/** Immutable build and actual loader-source snapshot; elements live only with this host identity. */
public record HostIdentity(HostBuildInfo buildInfo, String process, ClassLoader loader,
                           List<LoaderSource> loaderSources, HostProfile profile, boolean exactBuild) {
    public HostIdentity(HostBuildInfo buildInfo, String process, ClassLoader loader,
                        List<LoaderSource> loaderSources, HostProfile profile) {
        this(buildInfo, process, loader, loaderSources, profile, false);
    }
    public record Source(String path, long size, long modified) {
        public Source { Objects.requireNonNull(path); }
    }
    public record LoaderSource(ClassLoader loader, Object element, Source source) {
        public LoaderSource { Objects.requireNonNull(loader); Objects.requireNonNull(element); Objects.requireNonNull(source); }
    }
    public HostIdentity {
        Objects.requireNonNull(buildInfo); Objects.requireNonNull(process); Objects.requireNonNull(loader);
        Objects.requireNonNull(profile);
        loaderSources = List.copyOf(loaderSources);
        if (loaderSources.size() > 32) throw new IllegalArgumentException("Loader source budget");
        if (profile.recognized() && (!buildInfo.loaderSourcesVerified() || loaderSources.isEmpty()
                || com.nice.mm.core.host.versions.HostFamilies.select(buildInfo.packageName(),
                        buildInfo.versionCode(), buildInfo.versionName()) != profile))
            throw new IllegalArgumentException("Unverified host profile");
    }
    /** Old test fixtures have no production build evidence and therefore remain UNKNOWN. */
    public HostIdentity(String packageName, String process, long version, long updateTime,
                        ClassLoader loader, List<Source> sources) {
        this(new HostBuildInfo(packageName, version, "", updateTime,
                sources.stream().map(s -> new HostBuildInfo.SourceInventory(s, List.of(), 0)).toList(), false),
                process, loader, List.of(), HostProfile.UNKNOWN);
    }
    public String packageName() { return buildInfo.packageName(); }
    public long version() { return buildInfo.versionCode(); }
    public long updateTime() { return buildInfo.updateTime(); }
    public List<Source> sources() { return buildInfo.sources().stream().map(HostBuildInfo.SourceInventory::source).toList(); }
    /** Actual, ordered code sources include a supported runtime overlay without changing APK evidence. */
    public List<Source> dexSources() {
        if (!hasCodeOverlay()) return sources();
        return loaderSources.stream().map(LoaderSource::source).distinct().toList();
    }
    public boolean hasCodeOverlay() {
        for (var element : loaderSources) {
            if (buildInfo.sources().stream().noneMatch(apk -> apk.source().equals(element.source()))) return true;
        }
        return false;
    }
    public boolean sameRuntime(HostIdentity other) {
        if (other == null || loader != other.loader || !process.equals(other.process)
                || !buildInfo.equals(other.buildInfo) || profile != other.profile || exactBuild != other.exactBuild
                || loaderSources.size() != other.loaderSources.size()) return false;
        for (int i = 0; i < loaderSources.size(); i++) {
            LoaderSource a = loaderSources.get(i), b = other.loaderSources.get(i);
            if (a.loader() != b.loader() || a.element() != b.element() || !a.source().equals(b.source())) return false;
        }
        return true;
    }
}
