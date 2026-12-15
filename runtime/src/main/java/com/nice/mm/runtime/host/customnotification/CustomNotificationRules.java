package com.nice.mm.runtime.host.customnotification;

import com.nice.mm.core.feature.CustomNotificationSettings;
import com.nice.mm.core.feature.CustomNotificationSettings.Rule;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.runtime.host.swipe.WeChatMessage;
import java.util.Calendar;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/** Source rule precedence and text semantics, parsed once per feature generation. */
final class CustomNotificationRules {
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");
    private final Map<String, Rule> exact;
    private final Rule privateRule, groupRule, officialRule;
    CustomNotificationRules(FeatureContext feature) {
        LinkedHashMap<String, Rule> rules = new LinkedHashMap<>();
        for (Rule rule : CustomNotificationSettings.parseRules(feature.setting(CustomNotificationSettings.RULES)))
            rules.put(rule.talker(), rule);
        exact = Map.copyOf(rules);
        privateRule = CustomNotificationSettings.parseDefaultRule(feature.setting(CustomNotificationSettings.DEFAULT_PRIVATE), false, false);
        groupRule = CustomNotificationSettings.parseDefaultRule(feature.setting(CustomNotificationSettings.DEFAULT_GROUP), true, false);
        officialRule = CustomNotificationSettings.parseDefaultRule(feature.setting(CustomNotificationSettings.DEFAULT_OFFICIAL), false, true);
    }
    Rule effective(String talker) {
        if (talker == null || talker.length() > 512 || talker.isBlank() || CustomNotificationSettings.isSystemTalker(talker)) return null;
        Rule rule = exact.get(talker);
        if (rule != null) return rule;
        // A padded host ID must not bypass a disabled exact rule through template normalization.
        try {
            Rule inherited = CustomNotificationSettings.effectiveRule(java.util.List.of(), privateRule, groupRule, officialRule, talker);
            return inherited != null && talker.equals(inherited.talker()) ? inherited : null;
        } catch (IllegalArgumentException invalidIdentity) { return null; }
    }
    static boolean muted(Rule rule) {
        if (!rule.muteEnable()) return false;
        int start = CustomNotificationSettings.parseTimeToSecond(rule.muteStart());
        int end = CustomNotificationSettings.parseTimeToSecond(rule.muteEnd());
        if (start < 0 || end < 0) return false;
        if (start == end) return true;
        Calendar now = Calendar.getInstance();
        int second = now.get(Calendar.HOUR_OF_DAY) * 3600 + now.get(Calendar.MINUTE) * 60 + now.get(Calendar.SECOND);
        return start < end ? second >= start && second < end : second >= start || second < end;
    }
    static boolean excluded(WeChatMessage message) {
        String body = message.bodyContent().toLowerCase(Locale.ROOT);
        return message.isSend() || message.isSystem() || message.isPat() || message.isRecalled() || message.type == 37
                || body.contains("antispamticket") || body.contains("verify_ticket")
                || body.contains("encryptusername") || body.contains("fmessage");
    }
    static boolean filtered(Rule rule, WeChatMessage message, String memberName) {
        if (!rule.group()) return false;
        if (!rule.onlyMembers().isBlank() && !CustomNotificationSettings.memberRuleMatches(rule.onlyMembers(),
                message.getSendTalker(), memberName, message.bodyContent())) return true;
        if (!rule.blockMembers().isBlank() && CustomNotificationSettings.memberRuleMatches(rule.blockMembers(),
                message.getSendTalker(), memberName, message.bodyContent())) return true;
        // ANNOUNCEMENT_ALL deliberately remains distinct from AT_ALL, as in the source.
        return rule.blockAtAll() && message.isNotifyAll() || rule.blockAtMe() && message.isAtMe();
    }
    static String detail(WeChatMessage message) {
        String body = message.bodyContent().trim();
        if (message.isText()) return sanitize(body);
        if (message.isImage()) return "[图片]";
        if (message.isVoice()) return "[语音]";
        if (message.isVideo()) return "[视频]";
        if (message.isEmoji()) return "[表情]";
        if (message.isLocation()) return first(nativeLike(body), "[位置]");
        if (message.isRedPacket()) return "[红包]";
        if (message.isTransfer()) {
            var transfer = message.getTransferMsg();
            String description = sanitize(transfer == null ? "" : transfer.description);
            return description.isBlank() ? "[转账]" : "[转账] " + description;
        }
        if (message.isQuote()) {
            var quote = message.getQuoteMsg();
            String title = sanitize(quote == null ? "" : quote.title);
            String content = sanitize(quote == null ? "" : quote.content);
            if (!title.isBlank() && !content.isBlank()) return "[引用] " + title + " | " + content;
            if (!title.isBlank() || !content.isBlank()) return "[引用] " + first(title, content);
            return first(nativeLike(body), "[引用]");
        }
        if (message.isFile()) {
            var file = message.getFileMsg();
            String name = sanitize(file == null ? "" : first(file.title, file.fileName));
            return name.isBlank() ? "[文件]" : "[文件] " + name;
        }
        if (message.isVoipVideo()) return "[视频通话]";
        if (message.isVoipVoice()) return "[语音通话]";
        if (message.isVoip()) return "[通话]";
        return nativeLike(body);
    }
    static String nativeLike(String body) {
        String title = sanitize(first(WeChatMessage.xmlTag(body, "title"), WeChatMessage.xmlTag(body, "des"),
                WeChatMessage.xmlTag(body, "description"), WeChatMessage.xmlTag(body, "content")));
        return !title.isBlank() ? title : body.startsWith("<") ? "[收到一条新消息]" : sanitize(body);
    }
    static String sanitize(String value) {
        if (value == null) return "";
        return WHITESPACE.matcher(value.replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")
                .replace("&quot;", "\"").replace("&#39;", "'")).replaceAll(" ").trim();
    }
    static String first(String... values) {
        for (String value : values) if (value != null && !value.isBlank()) return value;
        return "";
    }
}
