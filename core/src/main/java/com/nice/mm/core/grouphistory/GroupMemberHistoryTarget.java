package com.nice.mm.core.grouphistory;

import java.util.function.Function;

/** Source member ordering and group-profile guards; no message data is queried or stored. */
public record GroupMemberHistoryTarget(String group, String member) {
    private static final String[] MEMBER_KEYS = {
            "Contact_User", "RoomInfo_Id", "room_name", "Contact_ChatRoomId", "Chat_User"
    };
    public static boolean isGroup(String id) {
        return id != null && (id.endsWith("@chatroom") || id.endsWith("@im.chatroom"));
    }
    public static GroupMemberHistoryTarget resolve(String currentTalker, Function<String, String> extra) {
        if (!isGroup(currentTalker)) return null;
        String profileGroup = extra.apply("Contact_ChatRoomId");
        String chatUser = extra.apply("Chat_User");
        // Preserve the source's ordered isGroupMemberProfile guards, including its fallback.
        boolean groupProfile;
        if (currentTalker.equals(profileGroup) || currentTalker.equals(chatUser)) groupProfile = true;
        else if (currentTalker.equals(extra.apply("Contact_User"))) groupProfile = false;
        else groupProfile = profileGroup != null && profileGroup.endsWith("@chatroom") ||
                chatUser != null && chatUser.endsWith("@chatroom");
        if (!groupProfile) return null;
        String group = currentTalker;
        String member = null;
        for (String key : MEMBER_KEYS) {
            String value = extra.apply(key);
            if (value != null && !value.isBlank()) { member = value; break; }
        }
        if (member == null || member.endsWith("@chatroom") || member.equals(group)) return null;
        return new GroupMemberHistoryTarget(group, member);
    }
    public static boolean isProfileId(String key, String title) {
        return "nice_profile_id".equals(key) || title.trim().startsWith("ID:");
    }
    public static boolean isBusiness(String key, String title) {
        return "contact_info_sns".equals(key) || "contact_info_more".equals(key) ||
                key.contains("permission") || title.contains("设置备注") || title.contains("标签") ||
                title.contains("朋友圈") || title.contains("添加到通讯录");
    }
}
