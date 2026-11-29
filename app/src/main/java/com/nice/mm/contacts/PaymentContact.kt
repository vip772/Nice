package com.nice.mm.contacts

/** Lightweight display data. No host database object, Activity or decoded image is retained. */
data class PaymentContact(
    val id: String, val name: String, val avatar: String = "",
    val searchAliases: List<String> = emptyList(), val official: Boolean = false,
    val labels: List<String> = emptyList(),
) {
    val group: Boolean get() = id.endsWith("@chatroom") || id.endsWith("@im.chatroom")
    fun matchesSearch(query: String): Boolean = matchesContactSearch(id, name, searchAliases, query) ||
        labels.any { it.contains(query, true) }
    internal fun textChars(): Int = id.length + name.length + avatar.length +
        searchAliases.sumOf { it.length } + labels.sumOf { it.length }
    internal fun parcelBytes(): Int = if (searchAliases.isEmpty() && !official && labels.isEmpty()) {
        com.nice.mm.runtime.config.ContactDirectoryProtocol.parcelRowBytes(id, name, avatar)
    } else com.nice.mm.runtime.config.ContactDirectoryProtocol.notificationRowBytes(id, name, avatar, searchAliases, labels)
}

/** Shared by the notification selector and local regression; saved selections always use raw IDs. */
internal fun notificationContactRows(contacts: List<PaymentContact>, category: Int, query: String, label: String): List<PaymentContact> =
    contacts.filter { contact ->
        val official = contact.official || contact.id.startsWith("gh_") || contact.id.endsWith("@app") || contact.id == "newsapp"
        val kind = if (contact.group) 2 else if (official) 3 else 1
        (category == 0 || category == kind || category == 4 && !contact.group && !official && label in contact.labels) &&
            contact.matchesSearch(query.trim())
    }

/** Shared notification contact/member matching; the visible label and persisted raw ID stay intact. */
internal fun matchesContactSearch(id: String, name: String, aliases: List<String>, query: String): Boolean =
    query.isEmpty() || name.contains(query, true) || id.contains(query, true) || aliases.any { it.contains(query, true) }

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
