package gk5

import com.tencent.mm.ui.chatting.component.RoomVisibility
import com.tencent.mm.ui.chatting.component.q2

class d(var room: String, val component: q2) {
    fun a(api: Class<*>): RoomVisibility? = component.takeIf { api === RoomVisibility::class.java }
    fun x(): String = room
}
