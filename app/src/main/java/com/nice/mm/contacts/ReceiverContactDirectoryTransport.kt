package com.nice.mm.contacts

import android.os.Bundle
import android.os.ResultReceiver
import com.nice.mm.runtime.config.ContactDirectoryProtocol as Limits
import com.nice.mm.runtime.config.ReceiverTransport

/** Binder decode stays off the UI thread; only bounded display records reach the controller. */
internal class ReceiverContactDirectoryTransport(private val receiver: ResultReceiver) : ContactDirectoryTransport {
    override fun identity(callback: (DirectoryIdentity) -> Unit) {
        val reply = object : ResultReceiver(null) {
            override fun onReceiveResult(code: Int, data: Bundle?) {
                val valid = data?.getInt("version") == Limits.VERSION
                callback(DirectoryIdentity(if (valid) code else Limits.FAILED,
                    data?.getString("account").orEmpty()))
            }
        }
        receiver.send(Limits.REQUEST, Bundle().apply {
            putInt("version", Limits.VERSION)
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
                    DirectoryPage(Limits.FAILED)
                }
                callback(page)
            }
        }
        receiver.send(Limits.REQUEST, Bundle().apply {
            putInt("version", Limits.VERSION)
            putString("account", account)
            putString("after", after)
            putParcelable("reply", ReceiverTransport.remote(reply))
        })
    }

    private fun decode(code: Int, data: Bundle?): DirectoryPage {
        if (code != Limits.OK) return DirectoryPage(code)
        if (data == null || data.getInt("version") != Limits.VERSION) return DirectoryPage(Limits.FAILED)
        val ids = data.getStringArrayList("ids") ?: return DirectoryPage(Limits.FAILED)
        val names = data.getStringArrayList("names") ?: return DirectoryPage(Limits.FAILED)
        val avatars = data.getStringArrayList("avatars") ?: return DirectoryPage(Limits.FAILED)
        if (ids.size > Limits.MAX_PAGE_ITEMS || ids.size != names.size || ids.size != avatars.size)
            return DirectoryPage(Limits.FAILED)
        return DirectoryPage(code, data.getString("account").orEmpty(),
            ids.indices.map { PaymentContact(ids[it], names[it], avatars[it]) },
            data.getBoolean("more"), data.getString("next").orEmpty())
    }
}