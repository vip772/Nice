package com.nice.mm.contacts

/** Lightweight display data. No host database object, Activity or decoded image is retained. */
data class PaymentContact(val id: String, val name: String, val avatar: String = "") {
    val group: Boolean get() = id.endsWith("@chatroom") || id.endsWith("@im.chatroom")
}

internal data class ContactSnapshot(
    val account: String,
    val savedAtMillis: Long,
    val contacts: List<PaymentContact>
)

internal data class ContactDirectoryState(
    val account: String = "",
    val contacts: List<PaymentContact> = emptyList(),
    val loading: Boolean = false,
    val verified: Boolean = false,
    val error: String = "",
    val status: String = ""
)
