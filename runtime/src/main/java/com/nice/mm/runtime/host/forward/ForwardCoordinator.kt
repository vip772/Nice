package com.nice.mm.runtime.host.forward
import java.io.File
import com.nice.mm.runtime.host.HostEnvironment
internal class SelectedMessagesRuntimeCoordinator(private val host: ForwardHost, private val logger: (String, Throwable?) -> Unit) {
    val CHANNEL_MODULE = ScheduledTaskSettings.SEND_CHANNEL_MODULE
    val CHANNEL_OFFICIAL = ScheduledTaskSettings.SEND_CHANNEL_OFFICIAL

    private val state = State(CustomMassSendModuleSender(host, logger),
        SelectedMessageModuleSender(host, logger), OfficialMassSendSender(host, logger))
    @JvmOverloads
    fun install(storage: Any? = OfficialMassSendSender.loadStorage(host.targets, host.profile)) {
        check(state.officialSender.install(storage))
    }
    fun close() {
        var failure: Throwable? = null
        listOf<() -> Unit>(state.moduleSender::shutdown, state.selectedModuleSender::shutdown,
            state.officialSender::shutdown).forEach { action ->
            try { action() } catch (error: Throwable) { host.context.report(error); failure = error }
        }
        failure?.let { throw it }
    }
    fun retransmitDone(activity: android.app.Activity): Boolean = state.selectedModuleSender.handleRetransmitDone(activity)
    fun retransmitFinished(activity: android.app.Activity) = state.selectedModuleSender.handleRetransmitFinished(activity)
    fun validationError(channel: Int, items: List<ScheduledTaskContentItem>): String? {
        HostEnvironment.requireWorker()
        val contents = normalizeItems(items)
        if (contents.isEmpty()) return "请配置发送内容"
        contents.firstOrNull { requiresFile(it.type) && !File(it.value).isFile }?.let {
            return "发送文件不存在: ${File(it.value).name.ifBlank { scheduledTypeLabel(it.type) }}"
        }
        val current = state
        if (channel == CHANNEL_OFFICIAL) {
            if (contents.any {
                    it.type == ScheduledTaskSettings.TYPE_XML &&
                        !MassSendContentPolicy.supportsOfficial(it)
                }
            ) {
                return "视频号内容无效，请填写视频号分享消息 XML"
            }
            val unsupported = contents.filterNot { MassSendContentPolicy.supportsOfficial(it) }
            if (unsupported.isNotEmpty()) {
                return "微信原生群发助手仅支持${MassSendContentPolicy.OFFICIAL_SUPPORTED_TYPES_TEXT}: " +
                    unsupported.map { MassSendContentPolicy.customTypeLabel(it.type) }
                        .distinct()
                        .joinToString("、")
            }
            if (!current.officialSender.isAvailable()) return "微信原生群发助手通道不可用"
            if (contents.any {
                    (it.type == ScheduledTaskSettings.TYPE_TEXT || it.type == ScheduledTaskSettings.TYPE_XML) &&
                        it.value.contains("%friendName%")
                }
            ) {
                return "微信原生群发助手不支持好友昵称变量"
            }
            val runtimeUnsupported = current.officialSender.unsupportedCustomLabels(contents)
            if (runtimeUnsupported.isNotEmpty()) {
                return "微信原生群发助手不支持: ${runtimeUnsupported.joinToString("、")}"
            }
            current.officialSender.customPreparationError(contents)?.let { return it }
        }
        return null
    }

    fun snapshotValidationError(channel: Int, snapshots: List<SelectedMessageSnapshot>): String? {
        HostEnvironment.requireWorker()
        if (snapshots.isEmpty()) return "请选择发送内容"
        val current = state
        if (channel != CHANNEL_OFFICIAL) return null
        if (!current.officialSender.isAvailable()) return "微信原生群发助手通道不可用"
        val unsupported = current.officialSender.unsupportedLabels(snapshots)
        if (unsupported.isNotEmpty()) {
            return "微信原生群发助手不支持: ${unsupported.joinToString("、")}"
        }
        return current.officialSender.preparationError(snapshots)
    }

    fun enqueueScheduledItems(
        channel: Int,
        items: List<ScheduledTaskContentItem>,
        targetIds: List<String>,
        targetIntervalSeconds: Int,
        itemIntervalSeconds: Int,
        onComplete: (success: Int, total: Int, canceled: Boolean) -> Unit
    ): SelectedMessageSendHandle? {
        HostEnvironment.requireWorker()
        val current = state
        val contents = normalizeItems(items)
        val targets = targetIds.map { it.trim() }.filter { it.isNotBlank() }.distinct()
        if (contents.isEmpty() || targets.isEmpty()) return null
        return if (channel == CHANNEL_OFFICIAL) {
            current.officialSender.enqueueCustom(
                contents,
                targets,
                targetIntervalSeconds,
                itemIntervalSeconds,
                onComplete
            )
        } else {
            current.moduleSender.enqueue(
                contents,
                targets,
                targetIntervalSeconds,
                itemIntervalSeconds,
                onComplete
            )
        }
    }

    @JvmOverloads
    fun enqueueScheduledSnapshots(
        channel: Int,
        snapshots: List<SelectedMessageSnapshot>,
        targetIds: List<String>,
        targetIntervalSeconds: Int = 0,
        itemIntervalSeconds: Int = 0,
        originalApp: Boolean = false,
        onComplete: (success: Int, total: Int, canceled: Boolean) -> Unit
    ): SelectedMessageSendHandle? {
        HostEnvironment.requireWorker()
        val current = state
        val targets = targetIds.map { it.trim() }.filter { it.isNotBlank() }.distinct()
        if (snapshots.isEmpty() || targets.isEmpty()) return null
        return if (channel == CHANNEL_OFFICIAL) {
            current.officialSender.enqueue(
                snapshots,
                targets,
                targetIntervalSeconds,
                itemIntervalSeconds,
                onComplete
            )
        } else {
            current.selectedModuleSender.enqueue(
                snapshots,
                targets,
                targetIntervalSeconds,
                itemIntervalSeconds,
                originalApp,
                onComplete
            )
        }
    }

    private fun normalizeItems(items: List<ScheduledTaskContentItem>): List<ScheduledTaskContentItem> {
        return items.mapNotNull { item ->
            val value = item.value.trim()
            item.takeIf {
                value.isNotBlank() &&
                    item.type in ScheduledTaskSettings.TYPE_TEXT..ScheduledTaskSettings.TYPE_FAVORITE
            }?.copy(value = value)
        }
    }

    private fun requiresFile(type: Int): Boolean {
        return type == ScheduledTaskSettings.TYPE_IMAGE ||
            type == ScheduledTaskSettings.TYPE_VIDEO ||
            type == ScheduledTaskSettings.TYPE_FILE ||
            type == ScheduledTaskSettings.TYPE_EMOJI ||
            type == ScheduledTaskSettings.TYPE_VOICE
    }

    private fun scheduledTypeLabel(type: Int): String = MassSendContentPolicy.customTypeLabel(type)

    private data class State(
        val moduleSender: CustomMassSendModuleSender,
        val selectedModuleSender: SelectedMessageModuleSender,
        val officialSender: OfficialMassSendSender
    )
}
