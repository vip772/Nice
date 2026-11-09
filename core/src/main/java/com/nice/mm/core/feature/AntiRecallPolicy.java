package com.nice.mm.core.feature;

/** Pure revoke decisions, independent of host objects and other features. */
public final class AntiRecallPolicy {
    private AntiRecallPolicy() { }

    public static boolean selfRecall(String replacement) {
        if (replacement == null) return false;
        String text = replacement.stripLeading();
        return text.startsWith("你撤回") || text.startsWith("\"你\"撤回") ||
                text.startsWith("“你”撤回") || text.startsWith("You recalled") ||
                text.startsWith("You have recalled");
    }

    public static boolean shouldBlock(String talker, long serverId, String replacement) {
        return shouldBlock(talker, serverId, replacement, false);
    }
    public static boolean shouldBlock(String talker, long serverId, String replacement, boolean keepSelf) {
        return talker != null && !talker.isBlank() && talker.length() <= 256 &&
                serverId > 0 && (keepSelf || !selfRecall(replacement));
    }

    public static String noticeIdentity(long serverId) {
        if (serverId <= 0) throw new IllegalArgumentException("Invalid target");
        return "Nice_anti_recall_" + serverId;
    }
}
