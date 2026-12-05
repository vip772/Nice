package com.nice.mm.runtime.host.profile;

import android.content.Context;

import com.nice.mm.core.feature.FeatureContext;

/** Source cached masked-name rules, with bounded, private runtime files owned by this feature. */
public final class ProfileRealNameStore {
    private final ProfileBindingFiles files;

    public ProfileRealNameStore(Context context, FeatureContext owner) {
        files = new ProfileBindingFiles(context, owner, "profile-real-name-cache",
                ProfileBindingFiles.Retention.REPLACE_OLDEST);
    }

    public String cachedTail(String id) {
        if (!RealNameRules.INSTANCE.isSupportedQueryId(id)) return "";
        String raw = files.read(id);
        String name = RealNameRules.INSTANCE.normalizeMaskedName(raw);
        // The source invalidates obsolete single-character caches as well as malformed values.
        return name.length() == 1 && !name.contains("*") ? "" : name;
    }

    public void saveTail(String id, String raw) {
        if (!RealNameRules.INSTANCE.isSupportedQueryId(id)) return;
        String name = RealNameRules.INSTANCE.normalizeMaskedName(raw);
        if (!name.isEmpty()) files.write(id, name);
    }
}
