package com.nice.mm.runtime.config;

import android.content.Context;
import android.os.Bundle;
import com.nice.mm.core.feature.SpecifiedMentionTargets;
import com.nice.mm.runtime.host.HostEnvironment;
import java.util.List;

/** Worker-only roster edit transaction; sends neither a message nor raw configuration. */
public final class SpecifiedMentionConfig {
    private SpecifiedMentionConfig() { }

    public static SpecifiedMentionTargets update(Context context, String account, String room,
                                                 List<String> expected, List<String> selected) {
        HostEnvironment.requireWorker();
        Bundle data = new Bundle();
        data.putString("account", account);
        data.putString("room", room);
        data.putString("expected", String.join(",", expected));
        data.putStringArray("ids", selected.toArray(String[]::new));
        Bundle result = context.getContentResolver().call(ConfigStore.URI, "specified-mentions-update", null, data);
        if (result == null || !result.getBoolean("ok")) throw new IllegalStateException("Specified picker write rejected");
        return SpecifiedMentionTargets.decode(result.getString("targets"));
    }
}
