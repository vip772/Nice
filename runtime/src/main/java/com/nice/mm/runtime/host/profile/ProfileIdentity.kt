package com.nice.mm.runtime.host.profile

import android.app.Activity

/** One bound profile identity is shared by every row and its asynchronous refresh. */
internal data class ProfileIdentity(val memberId: String, val groupId: String?) {
    companion object {
        fun resolve(
            activity: Activity,
            boundMember: String?,
            boundGroup: String?,
        ): ProfileIdentity? {
            val intent = activity.intent
            fun first(vararg values: String?): String? =
                values.firstNotNullOfOrNull { value ->
                    value?.trim()?.takeIf { it.isNotEmpty() && it.length <= 512 }
                }
            val member =
                first(
                    boundMember,
                    intent?.getStringExtra("room_member"),
                    intent?.getStringExtra("Contact_User"),
                    intent?.getStringExtra("Contact_Username"),
                    intent?.getStringExtra("Chat_User"),
                ) ?: return null
            val group =
                first(
                    boundGroup?.takeIf(::isGroup),
                    intent?.getStringExtra("Contact_ChatRoomId")?.takeIf(::isGroup),
                    intent?.getStringExtra("RoomInfo_Id")?.takeIf(::isGroup),
                )
            return ProfileIdentity(member, group)
        }

        private fun isGroup(value: String): Boolean =
            value.trim().let { it.endsWith("@chatroom") || it.endsWith("@im.chatroom") }
    }
}
