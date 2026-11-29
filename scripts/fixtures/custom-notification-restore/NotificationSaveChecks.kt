import android.net.Uri
import android.os.Bundle
import com.nice.mm.core.config.ConfigSchema
import com.nice.mm.core.config.SettingKey
import com.nice.mm.core.feature.CustomNotificationSettings as NotificationSettings
import com.nice.mm.core.feature.CustomNotificationSettings as S
import com.nice.mm.core.feature.CustomNotificationSettings.Rule
import com.nice.mm.core.feature.FeatureCatalog
import com.nice.mm.core.feature.ScriptPluginSettings
import com.nice.mm.runtime.config.ConfigStore
import java.nio.file.Path
import java.util.concurrent.RejectedExecutionException

/* PRODUCTION_DRAFT */

/** Queue, theme and host are doubles; storage and the inserted method bodies are production code. */
class SaveQueue {
    val tasks = java.util.ArrayDeque<() -> Unit>()
    var reject = false
    fun execute(action: () -> Unit) {
        if (reject) throw RejectedExecutionException()
        tasks.add(action)
    }
    fun post(action: () -> Unit) { tasks.add(action) }
    fun one() { tasks.removeFirst().invoke() }
}
private val Uri.scheme: String? get() = java.net.URI.create(toString()).scheme
class SaveResolver : android.content.ContentResolver() {
    var typeReads = 0
    var beforeOpen: (() -> Unit)? = null
    @Suppress("UNUSED_PARAMETER")
    fun getType(uri: Uri): String { typeReads++; return "audio/ogg" }
    override fun openInputStream(uri: Uri): java.io.InputStream {
        val action = beforeOpen
        beforeOpen = null
        action?.invoke()
        return java.nio.file.Files.newInputStream(Path.of(java.net.URI.create(uri.toString()).path))
    }
    @Suppress("UNUSED_PARAMETER")
    fun call(uri: android.net.Uri, method: String, arg: String?, extras: Bundle?): Bundle =
        error("Notification saves must not query optional diagnostics")
}
class Application(root: java.io.File) : android.content.Context(root) {
    val resolver = SaveResolver()
    override fun getContentResolver(): SaveResolver = resolver
}
object MonetUiTheme {
    @Suppress("UNUSED_PARAMETER")
    fun resolve(application: Application, configuration: Map<String, Any>): Any? = null
}
class SaveHost {
    var sends = 0
    @Suppress("UNUSED_PARAMETER")
    fun send(code: Int, data: Bundle) { sends++ }
}
class SaveModel(val context: android.content.Context) {
    val main = SaveQueue()
    val worker = SaveQueue()
    val store = ConfigStore(context)
    val host: SaveHost? = SaveHost()
    var configuration: Map<String, Any> = store.read()
    var confirmedConfiguration = configuration
    var enabledFeatures = FeatureCatalog.enabled(ConfigStore.SCHEMA, configuration)
    var loggingEnabled = false
    var monetTheme: Any? = null
    var monetThemeResolved = true
    var diagnostics = Bundle()
    var diagnosticsUnavailable = false
    var operating = false
    var busy = false
    var cleared = false
    var loaded = true
    var message = ""
    var pluginRefreshPending = false
    var pluginDeletePending: String? = null
    val pendingUpdates = linkedMapOf<String, Any>()
    val application = Application(context.filesDir)
    var valueReads = 0
    @Suppress("UNCHECKED_CAST")
    fun <T> getApplication(): T = application as T
    fun <T : Any> value(key: SettingKey<T>): T { valueReads++; return key.type().cast(configuration[key.id()]) }
    fun drainUpdates() = Unit
    fun drainReload() = Unit
    fun drainPluginRefresh() = Unit

    /* PRODUCTION_MODEL */

    fun idle() {
        while (worker.tasks.isNotEmpty()) worker.one()
        while (main.tasks.isNotEmpty()) main.one()
    }
}

private object CustomNotificationNavigation { const val RULES = S.ROUTE + "/rules" }

/** Compose remembers/effect delivery are driven explicitly; no rendering or Compose runtime is claimed. */
private class SavePage(val model: SaveModel) {
    val encodedRules = model.value(S.RULES)
    val routeOwner = Any()
    var latestRouteOwner: Any = routeOwner
    var saveOrigin: Any? = null
    val pageActive = java.util.concurrent.atomic.AtomicBoolean(true)
    var error = ""
    var navigations = 0
    val destinations = mutableListOf<String>()
    fun navigate(route: String) { navigations++; destinations += route }
    val rules get() = S.parseRules(encodedRules)
    var selected = rules.map { it.talker() }
    var confirmDelete = true
    var deleteMode = true
    var baseline: String? = encodedRules
    val stale get() = baseline != null && baseline != model.value(S.RULES)
    val save: (List<Rule>, () -> Unit) -> Unit = { next, saved -> saveRules(next, saved = saved) }

    /* PRODUCTION_PAGE */

    fun finishedSave() {
        /* PRODUCTION_FINISHED_SAVE */
    }
    fun edit(key: SettingKey<String>, value: String): Boolean =
        commit(key, model.value(key), value) { navigations++ }
    fun deleteSelected() {
        /* PRODUCTION_DELETE */
    }
    fun toggle(rule: Rule, enabled: Boolean) {
        /* PRODUCTION_TOGGLE */
    }
    @Suppress("UNUSED_PARAMETER") // The pre-fix production callback captures this stale composition value.
    fun editorSave(current: NotificationDraft, source: Rule, key: SettingKey<String>): () -> Unit {
        val defaultKey = key.takeUnless { it == S.RULES }
        val kind = when (key) {
            S.DEFAULT_PRIVATE -> "private"
            S.DEFAULT_GROUP -> "group"
            S.DEFAULT_OFFICIAL -> "official"
            else -> null
        }
        return {
            /* PRODUCTION_EDITOR_SAVE */
        }
    }
    @Suppress("UNUSED_PARAMETER")
    fun singleDelete(current: NotificationDraft, source: Rule): () -> Unit = {
        /* PRODUCTION_SINGLE_DELETE */
    }
    fun idle() { model.idle(); finishedSave() }
}

private var assertions = 0
private fun expect(value: Boolean, label: String) {
    assertions++
    check(value) { label }
}
private fun rules(talker: String, enabled: Boolean = true): String =
    "[{\"talker\":\"$talker\",\"enabled\":$enabled}]"
private fun fresh(root: Path, label: String, source: String = rules("friend")): SaveModel {
    val context = android.content.Context(root.resolve(label).toFile())
    val store = ConfigStore(context)
    store.update(S.RULES.id(), source)
    return SaveModel(context)
}
private val textKeys = listOf(S.RULES, S.DEFAULT_PRIVATE, S.DEFAULT_GROUP, S.DEFAULT_OFFICIAL)
private fun editorSource(encoded: String, key: SettingKey<String>): Rule =
    if (key == S.RULES) S.parseRules(encoded).first { it.talker() == "friend" }
    else S.parseDefaultRule(encoded, key == S.DEFAULT_GROUP, key == S.DEFAULT_OFFICIAL)
private fun encodeEditor(rule: Rule, key: SettingKey<String>, other: Rule? = null): String =
    if (key == S.RULES) S.encodeRules(listOfNotNull(rule, other))
    else S.encodeDefaultRule(rule, key == S.DEFAULT_GROUP, key == S.DEFAULT_OFFICIAL)
private fun externalCommit(model: SaveModel, key: SettingKey<String>, value: String, publishModel: Boolean = true) {
    val before = model.store.read()[key.id()] as String
    expect(ConfigStore(model.context).updateCustomNotification(key, before, value), "second editor publishes complete winner")
    if (publishModel) {
        model.configuration = model.store.read()
        model.confirmedConfiguration = model.configuration
    }
}
private fun selectedTone(draft: NotificationDraft, selection: String, file: Path): NotificationDraft = when (selection) {
    "file" -> draft.copy(ringtone = file.toUri().toString(), importRingtone = true)
    "content" -> draft.copy(ringtone = "content://notification-fixture" + file.toAbsolutePath(), importRingtone = false)
    else -> draft
}
private fun editorSnapshots(root: Path) {
    java.nio.file.Files.createDirectories(root)
    val tone = root.resolve("selected-tone.ogg")
    java.nio.file.Files.write(tone, byteArrayOf(82, 73, 70, 70, 1, 2, 3, 4))
    for ((index, key) in textKeys.withIndex()) for (selection in listOf("none", "file", "content")) {
        val model = fresh(root, "old-lambda-$index-$selection")
        val page = SavePage(model)
        val source = editorSource(model.value(key), key)
        val draft = selectedTone(NotificationDraft.from(source).withFlag("vibrate", false), selection, tone)
        val click = page.editorSave(draft, source, key)
        val winner = encodeEditor(NotificationDraft.from(source).withFlag("showDetail", false).rule(), key)
        // Publish the model as a reload would, without recomposing the old editor/click lambda.
        externalCommit(model, key, winner)
        model.valueReads = 0
        click()
        val queued = model.worker.tasks.isNotEmpty()
        val reads = model.valueReads
        page.idle()
        expect(model.store.read()[key.id()] == winner && page.navigations == 0,
            "old editor cannot overwrite a published newer exact/default rule $index $selection")
        expect(!queued && page.error.isNotBlank() && model.application.resolver.typeReads == 0,
            "old editor lambda refuses newer model target before queue/import $index $selection")
        expect(reads == 1, "old editor compares one click-time snapshot $index $selection")
    }
    for ((index, key) in textKeys.withIndex()) for (selection in listOf("none", "file", "content")) {
        val model = fresh(root, "same-target-$index-$selection", "[{\"talker\":\"friend\"},{\"talker\":\"other\"}]")
        val page = SavePage(model)
        val source = editorSource(model.value(key), key)
        val draft = selectedTone(NotificationDraft.from(source).withFlag("vibrate", false), selection, tone)
        val click = page.editorSave(draft, source, key)
        val latestRules = S.parseRules(model.value(S.RULES)).map {
            if (it.talker() == "other") NotificationDraft.from(it).withFlag("sound", false).rule() else it
        }
        externalCommit(model, S.RULES, S.encodeRules(latestRules))
        model.valueReads = 0
        click()
        expect(model.valueReads == 1 && model.busy, "valid edit queues from one shared snapshot $index $selection")
        page.idle()
        val saved = editorSource(model.value(key), key)
        expect(!saved.vibrate() && page.error.isEmpty() && page.destinations == listOf(if (key == S.RULES) CustomNotificationNavigation.RULES else S.ROUTE),
            "actual exact/default editor saves and navigates after success $index $selection")
        expect(!S.parseRules(model.value(S.RULES)).first { it.talker() == "other" }.sound(),
            "editor preserves a newer unrelated rule $index $selection")
        expect(model.application.resolver.typeReads == if (selection == "none") 0 else 1,
            "actual ringtone import runs only for selected file/content branch $index $selection")
        if (selection != "none") {
            expect(saved.ringtone().startsWith("nice-media:"), "actual importer commits portable tone $index $selection")
            val stored = com.nice.mm.runtime.config.PaymentMediaStore(model.context).resolve(saved.ringtone().removePrefix("nice-media:"))
            expect(java.nio.file.Files.readAllBytes(stored.toPath()).contentEquals(java.nio.file.Files.readAllBytes(tone)),
                "actual importer preserves selected bytes $index $selection")
        }
    }
    for ((index, key) in textKeys.withIndex()) for (selection in listOf("file", "content")) {
        val model = fresh(root, "during-import-$index-$selection")
        val page = SavePage(model)
        val source = editorSource(model.value(key), key)
        val click = page.editorSave(selectedTone(NotificationDraft.from(source).withFlag("vibrate", false), selection, tone), source, key)
        val winner = encodeEditor(NotificationDraft.from(source).withFlag("showDetail", false).rule(), key)
        model.application.resolver.beforeOpen = { externalCommit(model, key, winner, publishModel = false) }
        click()
        expect(model.busy && model.application.resolver.typeReads == 0, "ringtone does not import synchronously $index $selection")
        page.idle()
        expect(model.store.read()[key.id()] == winner && page.navigations == 0 && page.error.isNotBlank() && model.application.resolver.typeReads == 1,
            "final real CAS rejects winner committed after preliminary check during audio import $index $selection")
    }
    for ((index, boundary) in listOf("disposed", "changed-route", "leave-and-return").withIndex()) {
        val model = fresh(root, "ringtone-lifecycle-$index")
        val page = SavePage(model)
        val source = editorSource(model.value(S.RULES), S.RULES)
        page.editorSave(selectedTone(NotificationDraft.from(source), "file", tone), source, S.RULES)()
        if (boundary == "disposed") page.pageActive.set(false) else page.latestRouteOwner = Any()
        page.idle()
        expect(editorSource(model.store.read()[S.RULES.id()] as String, S.RULES).ringtone().startsWith("nice-media:") && page.navigations == 0,
            "asynchronous production ringtone completion cannot navigate old route $boundary")
    }
    for (boundary in listOf("target-updated", "target-deleted", "other-updated", "disk-after-click")) {
        val model = fresh(root, "single-delete-$boundary", "[{\"talker\":\"friend\"},{\"talker\":\"other\"}]")
        val page = SavePage(model)
        val source = editorSource(model.value(S.RULES), S.RULES)
        val click = page.singleDelete(NotificationDraft.from(source), source)
        val latest = S.parseRules(model.value(S.RULES)).mapNotNull {
            when {
                boundary == "target-deleted" && it.talker() == "friend" -> null
                boundary == "target-updated" && it.talker() == "friend" ||
                    boundary == "other-updated" && it.talker() == "other" -> NotificationDraft.from(it).withFlag("sound", false).rule()
                else -> it
            }
        }
        val winner = S.encodeRules(latest)
        if (boundary != "disk-after-click") externalCommit(model, S.RULES, winner)
        model.valueReads = 0
        click()
        expect(model.valueReads == 1, "single delete captures one complete current snapshot $boundary")
        if (boundary in listOf("target-updated", "target-deleted"))
            expect(model.worker.tasks.isEmpty() && page.error.isNotBlank(), "single delete refuses stale/deleted target before queue $boundary")
        if (boundary == "disk-after-click") externalCommit(model, S.RULES, "[{\"talker\":\"friend\",\"sound\":false},{\"talker\":\"other\"}]", publishModel = false)
        val beforeCompletion = model.store.read()
        page.idle()
        if (boundary == "other-updated") {
            val saved = S.parseRules(model.value(S.RULES))
            expect(saved.size == 1 && saved.single().talker() == "other" && !saved.single().sound() && page.navigations == 1,
                "single deletion keeps a concurrent update of another rule")
        } else expect(model.store.read() == beforeCompletion && page.navigations == 0 && page.error.isNotBlank(),
            "single delete cannot remove newer/deleted target or beat later disk CAS $boundary")
    }
    println("PASS actual old editor lambdas with fresh model snapshots: all four String keys, ordinary/file/content saves, same-target stale refusal, unrelated-rule merge, real async audio import/final CAS, single deletion and obsolete-route completion")
}
fun main() {
    val root = Path.of(System.getProperty("nice.save.files"))
    editorSnapshots(root)
    for ((index, key) in listOf(S.RULES, S.DEFAULT_PRIVATE, S.DEFAULT_GROUP, S.DEFAULT_OFFICIAL).withIndex()) {
        val model = fresh(root, "key-$index")
        val page = SavePage(model)
        val before = model.configuration
        val next = if (key == S.RULES) rules("edited") else "{\"enabled\":true,\"sound\":false}"
        expect(page.edit(key, next), "notification text key accepts background CAS $index")
        expect(model.busy && model.configuration == before && model.store.read() == before && page.navigations == 0,
            "no optimistic model/disk change or early navigation $index")
        model.worker.one()
        expect(model.store.read()[key.id()] == next && model.configuration == before && page.navigations == 0,
            "worker commits actual storage before main success $index")
        model.main.one(); page.finishedSave()
        expect(!model.busy && model.configuration[key.id()] == next && page.navigations == 1 && page.saveOrigin == null,
            "only acknowledged success publishes and navigates $index")
        expect(model.host!!.sends == 1, "one host refresh after successful CAS $index")

        val stale = SavePage(model)
        val diskWinner = if (key == S.RULES) rules("winner") else "{\"enabled\":true,\"vibrate\":false}"
        val snapshot = model.value(key)
        expect(ConfigStore(model.context).updateCustomNotification(key, snapshot, diskWinner), "second store commits winner $index")
        expect(stale.edit(key, next), "stale local snapshot still reaches disk CAS $index")
        stale.idle()
        expect(model.store.read()[key.id()] == diskWinner && stale.navigations == 0 && stale.error.isNotBlank(),
            "stale CAS preserves actual newer disk settings and page $index")
    }
    val toggleModel = fresh(root, "toggle")
    val togglePage = SavePage(toggleModel)
    togglePage.toggle(togglePage.rules.single(), false)
    expect(toggleModel.value(S.RULES) == togglePage.encodedRules && togglePage.navigations == 0,
        "immediate rule switch waits for worker while remaining in place")
    togglePage.idle()
    expect(!S.parseRules(toggleModel.value(S.RULES)).single().enabled() && togglePage.navigations == 0,
        "real rule switch commits in place without a navigation callback")

    for (mode in listOf("write-failure", "worker-rejection", "success")) {
        val model = fresh(root, mode, "[{\"talker\":\"a\"},{\"talker\":\"b\"}]")
        val page = SavePage(model)
        page.selected = listOf("a")
        val before = model.store.read()
        android.util.AtomicFile.fail = mode == "write-failure"
        model.worker.reject = mode == "worker-rejection"
        try {
            page.deleteSelected()
            expect(page.selected == listOf("a") && page.confirmDelete && page.deleteMode,
                "delete keeps selected IDs until acknowledged success $mode")
            page.idle()
        } finally { android.util.AtomicFile.fail = false }
        if (mode == "success") {
            expect(S.parseRules(model.value(S.RULES)).map { it.talker() } == listOf("b") &&
                page.selected.isEmpty() && !page.confirmDelete && !page.deleteMode && page.baseline == null,
                "only successful batch deletion clears original selection and confirmation")
        } else {
            expect(model.store.read() == before && page.selected == listOf("a") && page.confirmDelete && page.deleteMode && page.error.isNotBlank(),
                "failed/rejected deletion keeps original config and complete retry selection $mode")
        }
    }
    for (boundary in listOf("disposed", "changed-route", "leave-and-return")) {
        val model = fresh(root, boundary)
        val page = SavePage(model)
        expect(page.edit(S.RULES, rules("saved")), "save accepted before lifecycle change $boundary")
        if (boundary == "disposed") page.pageActive.set(false) else page.latestRouteOwner = Any()
        // Returning to the same route still owns a new remember(route) identity.
        if (boundary == "leave-and-return") page.latestRouteOwner = Any()
        page.idle()
        expect(S.parseRules(model.store.read()[S.RULES.id()] as String).single().talker() == "saved" && page.navigations == 0,
            "finished persistence cannot navigate an obsolete page $boundary")
    }
    for (boundary in listOf("cleared", "busy", "operating", "pending")) {
        val model = fresh(root, "refused-$boundary")
        val page = SavePage(model)
        when (boundary) {
            "cleared" -> model.cleared = true
            "busy" -> model.busy = true
            "operating" -> model.operating = true
            else -> model.pendingUpdates[S.ENABLED.id()] = true
        }
        expect(!page.edit(S.RULES, rules("refused")) && model.worker.tasks.isEmpty() && page.error.isNotBlank(),
            "unaccepted save does not queue or consume draft $boundary")
    }
    val invalid = fresh(root, "invalid")
    val invalidPage = SavePage(invalid)
    expect(!invalidPage.edit(S.RULES, "[null]") && invalid.worker.tasks.isEmpty() && invalidPage.error.isNotBlank(),
        "invalid rule text is refused before queuing")
    println("PASS unchanged notification save/operate/page callback bodies with actual ConfigStore: all four String keys; worker/main success ordering; two-store stale refusal; in-place switch; delete selection retained on write/rejection and cleared only on success; closed/changed/revisited route callback isolation; assertions=$assertions")
    println("BOUNDARY queues/theme/host/Compose effect delivery and Android disk/AtomicFile/audio ABI are explicit doubles; no SDK recompilation, rendered UI, ART, OS notifications or device acceptance")
}
