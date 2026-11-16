package com.nice.mm.ui

import android.os.Bundle
import android.os.ResultReceiver
import com.nice.mm.SettingsModel
import com.nice.mm.contacts.PaymentContact
import com.nice.mm.runtime.config.ReceiverTransport
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

internal data class PinnedGroupContact(
    val contact: PaymentContact,
    val friend: Boolean,
    val official: Boolean,
    val labels: List<String>,
    val aliases: String,
)

internal data class PinnedGroupCandidates(
    val token: String,
    val account: String,
    val rows: List<PinnedGroupContact>,
)

/** One cancellable page at a time. A closed page never publishes a late candidate snapshot. */
internal suspend fun loadPinnedGroupCandidates(
    model: SettingsModel,
    selected: Set<String>,
    session: String,
): PinnedGroupCandidates =
    withContext(Dispatchers.Default) {
        var token = ""
        var account = ""
        val rows = ArrayList<PinnedGroupContact>()
        val ids = HashSet<String>()
        var chars = 0
        var total = 0
        try {
            do {
                val offset = rows.size
                val request =
                    Bundle().apply {
                        putString("token", token)
                        putString("session", session)
                        putInt("offset", offset)
                        if (token.isEmpty()) putStringArrayList("selected", ArrayList(selected))
                    }
                val response =
                    withTimeout(15000) {
                        suspendCancellableCoroutine<Bundle> { continuation ->
                            val receiver =
                                object : ResultReceiver(null) {
                                    override fun onReceiveResult(code: Int, data: Bundle?) {
                                        if (!continuation.isActive) return
                                        if (code == 0 && data != null) continuation.resume(data)
                                        else
                                            continuation.resume(
                                                Bundle().apply { putBoolean("failed", true) }
                                            )
                                    }
                                }
                            request.putParcelable("reply", ReceiverTransport.remote(receiver))
                            if (!model.requestPinnedGroupPage(request) && continuation.isActive)
                                continuation.resume(Bundle().apply { putBoolean("failed", true) })
                        }
                    }
                check(!response.getBoolean("failed")) { "读取成员候选失败，请重试。" }
                val receivedToken = response.getString("token").orEmpty()
                val receivedAccount = response.getString("account").orEmpty()
                check(
                    receivedToken.isNotBlank() &&
                        receivedAccount.isNotBlank() &&
                        (token.isEmpty() || token == receivedToken) &&
                        (account.isEmpty() || account == receivedAccount)
                )
                token = receivedToken
                account = receivedAccount
                @Suppress("DEPRECATION")
                val page = response.getParcelableArrayList<Bundle>("rows") ?: error("成员分页无效。")
                total = response.getInt("total")
                check(
                    page.size <= 128 &&
                        total in 0..20000 &&
                        response.getInt("next") == offset + page.size
                )
                for (item in page) {
                    val id = item.getString("id").orEmpty()
                    val name = item.getString("name").orEmpty()
                    val avatar = item.getString("avatar").orEmpty()
                    val labels = item.getString("labels").orEmpty()
                    val aliases = item.getString("aliases").orEmpty()
                    check(
                        id.isNotBlank() &&
                            id.length <= 512 &&
                            name.length <= 256 &&
                            avatar.length <= 4096 &&
                            labels.length <= 4096 &&
                            aliases.length <= 2048 &&
                            ids.add(id)
                    )
                    chars +=
                        id.length + name.length + avatar.length + labels.length + aliases.length
                    check(chars <= 2 * 1024 * 1024 && rows.size < 20000)
                    rows +=
                        PinnedGroupContact(
                            PaymentContact(id, name.ifBlank { id }, avatar),
                            item.getString("friend") == "1",
                            item.getString("official") == "1",
                            labels.split('\u001f').filter { it.isNotBlank() },
                            aliases,
                        )
                }
                check(rows.size <= total && (rows.size == total || page.isNotEmpty()))
            } while (rows.size < total)
            PinnedGroupCandidates(token, account, rows)
        } catch (failure: Throwable) {
            closePinnedGroupCandidates(model, token, session)
            throw failure
        }
    }

internal fun closePinnedGroupCandidates(model: SettingsModel, token: String, session: String) {
    model.requestPinnedGroupPage(
        Bundle().apply {
            putBoolean("close", true)
            putString("token", token)
            putString("session", session)
            putParcelable("reply", ReceiverTransport.remote(object : ResultReceiver(null) {}))
        }
    )
}

internal suspend fun verifyPinnedGroupCandidates(
    model: SettingsModel,
    candidates: PinnedGroupCandidates,
    session: String,
): Boolean =
    withContext(Dispatchers.Default) {
        withTimeout(10000) {
            suspendCancellableCoroutine { continuation ->
                val reply =
                    object : ResultReceiver(null) {
                        override fun onReceiveResult(code: Int, data: Bundle?) {
                            if (continuation.isActive)
                                continuation.resume(
                                    code == 0 &&
                                        data?.getString("account") == candidates.account &&
                                        data.getString("token") == candidates.token
                                )
                        }
                    }
                val sent =
                    model.requestPinnedGroupPage(
                        Bundle().apply {
                            putString("session", session)
                            putString("token", candidates.token)
                            putBoolean("verify", true)
                            putParcelable("reply", ReceiverTransport.remote(reply))
                        }
                    )
                if (!sent && continuation.isActive) continuation.resume(false)
            }
        }
    }
