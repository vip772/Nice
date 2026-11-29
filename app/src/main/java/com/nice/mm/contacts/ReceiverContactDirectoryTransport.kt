package com.nice.mm.contacts

import android.os.Bundle
import android.os.ResultReceiver
import com.nice.mm.runtime.config.ContactDirectoryProtocol as Limits
import com.nice.mm.runtime.config.ReceiverTransport

/** Binder decode stays off the UI thread; only bounded display records reach the controller. */
internal class ReceiverContactDirectoryTransport(
    private val receiver: ResultReceiver,
    private val scope: String = "",
) : ContactDirectoryTransport {
    private val notification = scope == Limits.NOTIFICATION_SCOPE
    private val version = Limits.version(scope)
    init { require(scope.isEmpty() || notification) }

    override fun identity(callback: (DirectoryIdentity) -> Unit) {
        val reply = object : ResultReceiver(null) {
            override fun onReceiveResult(code: Int, data: Bundle?) {
                val valid = data?.getInt("version") == version
                callback(DirectoryIdentity(if (valid) code else Limits.FAILED,
                    data?.getString("account").orEmpty()))
            }
        }
        receiver.send(Limits.REQUEST, Bundle().apply {
            putInt("version", version)
            if (scope.isNotEmpty()) putString("scope", scope)
            putBoolean("identityOnly", true)
            putParcelable("reply", ReceiverTransport.remote(reply))
        })
    }

    override fun page(account: String, after: String, callback: (DirectoryPage) -> Unit) {
        val reply = object : ResultReceiver(null) {
            override fun onReceiveResult(code: Int, data: Bundle?) {
                val page = try {
                    decode(code, data)
                } catch (_: RuntimeException) {
                    invalidPage()
                }
                callback(page)
            }
        }
        receiver.send(Limits.REQUEST, Bundle().apply {
            putInt("version", version)
            if (scope.isNotEmpty()) putString("scope", scope)
            putString("account", account)
            putString("after", after)
            putParcelable("reply", ReceiverTransport.remote(reply))
        })
    }

    private fun invalidPage() = DirectoryPage(Limits.FAILED,
        failureStage = if (notification) Limits.STAGE_RESPONSE else 0)

    private fun decode(code: Int, data: Bundle?): DirectoryPage {
        if (code != Limits.OK) {
            val stage = if (notification && data?.getInt("version") == version)
                data.getInt(Limits.FAILURE_STAGE).takeIf { it in Limits.STAGE_QUERY..Limits.STAGE_BUSY } ?: 0 else 0
            return DirectoryPage(code, failureStage = stage)
        }
        if (data == null || data.getInt("version") != version) return invalidPage()
        val ids = data.getStringArrayList("ids") ?: return invalidPage()
        val names = data.getStringArrayList("names") ?: return invalidPage()
        val avatars = data.getStringArrayList("avatars") ?: return invalidPage()
        if (ids.size > Limits.MAX_PAGE_ITEMS || ids.size != names.size || ids.size != avatars.size)
            return invalidPage()
        val aliases = if (notification) data.getStringArrayList(Limits.SEARCH_ALIASES)
            ?: return invalidPage() else null
        val officials = if (notification) data.getStringArrayList(Limits.OFFICIALS)
            ?: return invalidPage() else null
        if (notification && (aliases?.size != ids.size * Limits.MAX_SEARCH_ALIASES || officials?.size != ids.size ||
                aliases.any { !Limits.validSearchAlias(it) } || officials.any { it != "0" && it != "1" }))
            return invalidPage()
        val labels = if (notification) data.getStringArrayList(Limits.LABELS)
            ?: return invalidPage() else null
        val labelCounts = if (notification) data.getStringArrayList(Limits.LABEL_COUNTS)
            ?: return invalidPage() else null
        if (notification && (labelCounts?.size != ids.size || labels.orEmpty().any { !Limits.validLabel(it) }))
            return invalidPage()
        var bytes = 4096
        var labelOffset = 0
        val contacts = ids.indices.map { index ->
            val aliasSlots = aliases?.subList(index * Limits.MAX_SEARCH_ALIASES,
                (index + 1) * Limits.MAX_SEARCH_ALIASES).orEmpty()
            val searchAliases = aliasSlots.takeWhile { it.isNotEmpty() }
            if (aliasSlots.drop(searchAliases.size).any { it.isNotEmpty() }) return invalidPage()
            val labelCount = if (notification) {
                val encoded = labelCounts?.get(index) ?: return invalidPage()
                val count = encoded.toIntOrNull() ?: return invalidPage()
                if (count !in 0..Limits.MAX_LABELS || count.toString() != encoded ||
                    labelOffset + count > requireNotNull(labels).size) return invalidPage()
                count
            } else 0
            val rowLabels = labels?.subList(labelOffset, labelOffset + labelCount)?.toList().orEmpty()
            labelOffset += labelCount
            val contact = PaymentContact(ids[index], names[index], avatars[index], searchAliases, officials?.get(index) == "1", rowLabels)
            if (!ContactSnapshotStore.validRow(contact)) return invalidPage()
            bytes += if (notification) Limits.notificationRowBytes(contact.id, contact.name, contact.avatar, searchAliases, rowLabels)
                else Limits.parcelRowBytes(contact.id, contact.name, contact.avatar)
            contact
        }
        if (bytes > Limits.MAX_PAGE_BYTES || notification && labelOffset != labels?.size) return invalidPage()
        return DirectoryPage(code, data.getString("account").orEmpty(), contacts,
            data.getBoolean("more"), data.getString("next").orEmpty())
    }
}