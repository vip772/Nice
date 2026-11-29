package com.nice.mm.runtime;

import android.app.Notification;
import com.nice.mm.core.config.ConfigCodec;
import com.nice.mm.core.feature.CustomNotificationSettings;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;

/** Real installer/registry/services consume the actual ConfigStore restore's public host snapshot. */
public final class NotificationRestoredInstallerChecks {
    private NotificationRestoredInstallerChecks() { }
    public static void main(String[] arguments) throws Throwable {
        if (arguments.length != 1) throw new IllegalArgumentException("One restored host snapshot required");
        var restored = ConfigCodec.decodeCurrentOrLegacy(Files.readAllBytes(Path.of(arguments[0])), true);
        var originalRules = CustomNotificationSettings.parseRules((String) restored.get(CustomNotificationSettings.RULES.id()));
        try (var run = new CustomNotificationChecks.Run()) {
            run.values.clear();
            run.values.putAll(restored);
            run.flush();
            run.healthy(CustomNotificationSettings.ID);
            for (var key : CustomNotificationSettings.ALL_SETTINGS)
                CustomNotificationChecks.check(Objects.equals(run.current.get(CustomNotificationSettings.ID).setting(key), restored.get(key.id())),
                        "actual installed feature sees restored setting " + key.id());
            CustomNotificationChecks.check(originalRules.size() == 4, "complete exact list passed through disk/archive/host snapshot");
            CustomNotificationChecks.fallback(run, CustomNotificationChecks.message("friend", "private source detail", "", 1, 0));
            CustomNotificationChecks.check(CustomNotificationChecks.moduleCount() == 1, "restored exact enabled rule actually delivers");
            Notification first = CustomNotificationChecks.lastModule();
            CustomNotificationChecks.check("[收到一条新消息]".contentEquals(first.extras.getCharSequence(Notification.EXTRA_TEXT)),
                    "restored showDetail=false hides source detail in real notification service");
            CustomNotificationChecks.check(first.actions != null && first.actions.length == 2,
                    "restored markRead and quickReply create actual notification actions");
            CustomNotificationChecks.fallback(run, CustomNotificationChecks.message("friend", "second hidden detail", "", 1, 0));
            Notification second = CustomNotificationChecks.lastModule();
            CustomNotificationChecks.check(CustomNotificationChecks.NM.active.size() == 1 && second.number == 2,
                    "restored mergeByTalker retains one actual notice with unread increment");
            long before = CustomNotificationChecks.moduleCount();
            CustomNotificationChecks.fallback(run, CustomNotificationChecks.message("disabled", "never show", "", 1, 0));
            CustomNotificationChecks.fallback(run, CustomNotificationChecks.message("muted", "never show", "", 1, 0));
            CustomNotificationChecks.check(CustomNotificationChecks.moduleCount() == before,
                    "restored exact-disabled precedence and DND suppress delivery despite enabled private template");
            CustomNotificationChecks.fallback(run, CustomNotificationChecks.message("unconfigured-private", "private template", "", 1, 0));
            CustomNotificationChecks.check(CustomNotificationChecks.moduleCount() == before + 1, "restored private template really delivers");
            CustomNotificationChecks.fallback(run, CustomNotificationChecks.message("new@chatroom", "member:\n@all body",
                    "<msgsource><atuserlist>notify@all</atuserlist></msgsource>", 1, 0));
            CustomNotificationChecks.check(CustomNotificationChecks.moduleCount() == before + 1, "restored group template blocks @all with real source parser");
            CustomNotificationChecks.fallback(run, CustomNotificationChecks.message("new@chatroom", "member:\nordinary group", "", 1, 0));
            CustomNotificationChecks.check(CustomNotificationChecks.moduleCount() == before + 2, "restored group template delivers ordinary group message");
            CustomNotificationChecks.fallback(run, CustomNotificationChecks.message("gh_restored", "official detail", "", 1, 0));
            CustomNotificationChecks.check(CustomNotificationChecks.moduleCount() == before + 3
                    && "official detail".contentEquals(CustomNotificationChecks.lastModule().extras.getCharSequence(Notification.EXTRA_TEXT)),
                    "restored official template retains classification and detail behavior");
            run.healthy(CustomNotificationSettings.ID);
        }
        System.out.println("PASS exact restored ConfigStore public snapshot -> actual notification installer/registry/services -> exact/default/disabled/DND/detail/actions/merge/@all behavior and managed close; explicit Android/WeChat ABI doubles, no OS delivery/ART/audio/pixel claim");
    }
}
