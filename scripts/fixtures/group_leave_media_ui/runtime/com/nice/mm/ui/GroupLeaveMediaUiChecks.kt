package com.nice.mm.ui

import android.content.Context
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.os.Bundle
import android.os.Handler
import android.os.ParcelFileDescriptor
import android.os.ResultReceiver
import android.util.Log
import android.view.SurfaceHolder
import android.view.SurfaceView
import com.nice.mm.SettingsModel
import com.nice.mm.core.lifecycle.ResourceBudget
import com.nice.mm.core.lifecycle.SharedTasks
import com.nice.mm.core.lifecycle.TaskOwner
import com.nice.mm.runtime.config.GroupLeaveFavoritesProtocol as F
import java.util.concurrent.CountDownLatch
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

private const val TASK = "settings.group_leave.media"
private const val THUMB = "$TASK.thumbnails"
private const val PREVIEW = "$TASK.preview"
private const val DECODE = "$TASK.decode"
private const val META = "$TASK.metadata"
private const val MIB = 1024L * 1024
private var assertions = 0
private fun checkThat(ok: Boolean, message: String) { assertions++; check(ok) { message } }
private fun await(latch: CountDownLatch, what: String) {
    checkThat(latch.await(5, TimeUnit.SECONDS), "$what did not reach its barrier")
}
private fun field(type: Class<*>, name: String, target: Any? = null): Any? =
    type.getDeclaredField(name).apply { isAccessible = true }.get(target)
private val memory: ResourceBudget get() = field(MonitorFavoriteMediaLoader::class.java, "memory") as ResourceBudget
private val pool: SharedTasks get() = field(MonitorFavoriteMediaLoader::class.java, "tasks") as SharedTasks
private val executor: ThreadPoolExecutor get() = field(SharedTasks::class.java, "executor", pool) as ThreadPoolExecutor
private fun owner(media: MonitorFavoriteMediaLoader) = field(MonitorFavoriteMediaLoader::class.java, "owner", media) as TaskOwner
private fun requestCount(media: MonitorFavoriteMediaLoader) =
    (field(MonitorFavoriteMediaLoader::class.java, "requests", media) as Collection<*>).size

/** Same sole executor: this runs after each earlier OwnedTask's run-finally and afterExit. */
private fun workerExit() {
    val reached = CountDownLatch(1)
    executor.execute { reached.countDown() }
    await(reached, "actual worker exit")
}
private fun rejected(message: String, work: () -> Unit) {
    var failed = false
    try { work() } catch (_: RejectedExecutionException) { failed = true }
    checkThat(failed, message)
}
private fun empty(message: String) {
    checkThat(memory.used() == 0L, "$message: remaining ${memory.used()} weighted bytes")
    checkThat(Handler.pending() == 0, "$message: main publication retained")
}
private fun response(request: Bundle, descriptor: ParcelFileDescriptor?, edit: (Bundle) -> Unit = {}): Bundle =
    Bundle().apply {
        putInt("version", F.VERSION)
        putString("account", request.getString("account"))
        putString("id", request.getString("id"))
        putInt("type", request.getInt("type"))
        putParcelable("descriptor", descriptor)
        edit(this)
    }
private fun reply(request: Bundle, descriptor: ParcelFileDescriptor?, status: Int = F.OK, edit: (Bundle) -> Unit = {}) {
    request.getParcelable<ResultReceiver>("reply")!!.send(status, response(request, descriptor, edit))
}
private fun model(descriptors: MutableList<ParcelFileDescriptor>): SettingsModel = SettingsModel { request ->
    checkThat(request.keySet() == setOf("version", "action", "account", "id", "type", "reply"), "exact media request keys")
    checkThat(request.getInt("version") == F.VERSION && request.getString("action") == "openMedia", "media request protocol")
    val descriptor = ParcelFileDescriptor()
    descriptors.add(descriptor)
    reply(request, descriptor)
    true
}
private data class Completion(val asset: MonitorFavoriteMediaLoader.Asset?, val failed: Boolean, val request: AutoCloseable)
private fun completed(media: MonitorFavoriteMediaLoader, id: String, type: Int = 2, preview: Boolean = false): Completion {
    var calls = 0
    var value: MonitorFavoriteMediaLoader.Asset? = null
    var failure = false
    val request = media.load(id, type, preview) { asset, failed -> calls++; value = asset; failure = failed }
    workerExit()
    Handler.drain()
    checkThat(calls == 1, "one publication for $id, got $calls")
    return Completion(value, failure, request)
}

private fun thumbnailAndPreviewBudgets() {
    CodecControl.reset()
    val descriptors = ArrayList<ParcelFileDescriptor>()
    val media = MonitorFavoriteMediaLoader.create(model(descriptors), "account-a")
    rejected("active loader must prevent replacement") { MonitorFavoriteMediaLoader.create(model(descriptors), "account-b") }
    repeat(20) { index ->
        val result = completed(media, "thumb-$index")
        checkThat(result.asset is MonitorFavoriteMediaLoader.Picture && !result.failed, "thumbnail $index admitted")
    }
    checkThat(memory.used(THUMB) == 20L * 320 * 320 * 4, "20 thumbnails have exact 8MiB partition weight")
    checkThat(memory.used(DECODE) == 0L, "decode workspace leaves at real exit")
    val overflow = completed(media, "thumb-overflow")
    checkThat(overflow.asset == null && overflow.failed && descriptors.last().closed, "21st thumbnail rejected without FD retention")
    CodecControl.width = 4096
    CodecControl.height = 4096
    val preview = completed(media, "image-preview", preview = true)
    checkThat(preview.asset is MonitorFavoriteMediaLoader.Picture && !preview.failed, "16MiB image preview coexists with full thumbnail partition")
    checkThat(memory.used(PREVIEW) == 16 * MIB && memory.used(THUMB) == 8192000L, "preview and thumbnail weights independent")
    val secondPreview = completed(media, "image-preview-overflow", preview = true)
    checkThat(secondPreview.asset == null && secondPreview.failed, "second 16MiB preview rejected")
    val videoOverflow = completed(media, "video-preview-overflow", type = 4, preview = true)
    checkThat(videoOverflow.asset == null && videoOverflow.failed, "video shares bounded preview partition")
    preview.asset!!.close()
    checkThat(memory.used(PREVIEW) == 0L && memory.used(THUMB) == 8192000L, "closing preview preserves thumbnails")
    media.close()
    workerExit()
    checkThat(descriptors.all { it.closed }, "all image response FDs closed")
    empty("thumbnail/preview close")
    println("PASS 20 thumbnails / 8MiB admission and independent 16MiB preview partition, exact overflow rejection and reopen isolation")
}

private fun videoAndRetriever() {
    CodecControl.reset()
    val descriptors = ArrayList<ParcelFileDescriptor>()
    val media = MonitorFavoriteMediaLoader.create(model(descriptors), "account-video")
    val first = completed(media, "video-1", 4, true).asset as MonitorFavoriteMediaLoader.Video
    val second = completed(media, "video-2", 4, true).asset as MonitorFavoriteMediaLoader.Video
    checkThat(memory.used(PREVIEW) == 16 * MIB && !first.descriptor.closed && !second.descriptor.closed, "two video descriptors retain 16MiB")
    val denied = completed(media, "video-3", 4, true)
    checkThat(denied.asset == null && denied.failed && descriptors.last().closed, "third video preview rejected and FD closed")
    val before = MediaMetadataRetriever.releases
    val thumbnail = completed(media, "video-thumbnail", 4)
    checkThat(thumbnail.asset is MonitorFavoriteMediaLoader.Picture && !thumbnail.failed, "video thumbnail coexists with full preview")
    checkThat(MediaMetadataRetriever.releases == before + 1 && descriptors.last().closed, "retriever and FD released on success")
    CodecControl.fail = true
    val failed = completed(media, "video-thumbnail-fail", 4)
    checkThat(failed.failed && failed.asset == null && MediaMetadataRetriever.releases == before + 2 && descriptors.last().closed,
        "retriever and FD released on codec failure")
    CodecControl.fail = false
    first.close()
    checkThat(memory.used(PREVIEW) == 8 * MIB, "one video releases only its preview share")
    checkThat(completed(media, "video-retry", 4, true).asset is MonitorFavoriteMediaLoader.Video, "released capacity reusable")
    media.close()
    workerExit()
    checkThat(descriptors.all { it.closed }, "video session closed every descriptor")
    empty("video close")
    println("PASS video preview capacity, independent video thumbnails and retriever cleanup on success/failure")
}

private fun responseIdentityAndLateClose() {
    CodecControl.reset()
    var status = F.OK
    var descriptor: ParcelFileDescriptor? = null
    var edit: (Bundle) -> Unit = {}
    var lastRequest: Bundle? = null
    val media = MonitorFavoriteMediaLoader.create(SettingsModel { request ->
        lastRequest = request
        descriptor = ParcelFileDescriptor()
        reply(request, descriptor, status, edit)
        true
    }, "account-identity")
    val variants: List<Pair<String, (Bundle) -> Unit>> = listOf(
        "account" to { it.putString("account", "other-account") },
        "id" to { it.putString("id", "other-id") },
        "type" to { it.putInt("type", 4) },
        "version" to { it.putInt("version", F.VERSION + 1) })
    for ((name, mutation) in variants) {
        edit = mutation
        val result = completed(media, "identity-$name")
        checkThat(result.asset == null && result.failed && descriptor!!.closed, "mismatched $name rejects and closes response FD")
    }
    edit = {}
    status = F.ACCOUNT_CHANGED
    checkThat(completed(media, "bad-status").failed && descriptor!!.closed, "non-OK rejects and closes FD")
    status = F.OK
    val accepted = completed(media, "accepted-video", 4, true).asset as MonitorFavoriteMediaLoader.Video
    val duplicate = ParcelFileDescriptor()
    reply(lastRequest!!, duplicate)
    checkThat(duplicate.closed && !accepted.descriptor.closed, "duplicate response closes only its own FD")
    media.close()
    workerExit()
    empty("identity response close")

    lateinit var delayed: Bundle
    val arrived = CountDownLatch(1)
    val late = MonitorFavoriteMediaLoader.create(SettingsModel { request -> delayed = request; arrived.countDown(); true }, "account-late")
    var calls = 0
    val request = late.load("late-id", 2, false) { _, _ -> calls++ }
    await(arrived, "descriptor request")
    request.close()
    workerExit()
    val lateDescriptor = ParcelFileDescriptor()
    reply(delayed, lateDescriptor)
    checkThat(lateDescriptor.closed && calls == 0 && Handler.pending() == 0, "late result after cancellation closes FD without publication")
    late.close()
    workerExit()
    empty("late response close")
    println("PASS descriptor status/version/account/id/type identity, duplicate response and late-cancellation FD closure")
}

private fun pendingPublicationAndCleanupRetry() {
    CodecControl.reset()
    val descriptors = ArrayList<ParcelFileDescriptor>()
    val media = MonitorFavoriteMediaLoader.create(model(descriptors), "account-pending")
    var calls = 0
    val request = media.load("pending", 4, true) { _, _ -> calls++ }
    workerExit()
    checkThat(Handler.pending() == 1 && memory.used(PREVIEW) == 8 * MIB, "main publication owns its asset before dispatch")
    request.close()
    checkThat(Handler.pending() == 0 && memory.used(PREVIEW) == 0L && descriptors.single().closed, "request cancellation removes callback and pending asset")
    Handler.drain()
    checkThat(calls == 0 && requestCount(media) == 0, "canceled publication never reaches UI")
    media.close()
    empty("pending publication close")

    val failures = ArrayList<ParcelFileDescriptor>()
    val retry = MonitorFavoriteMediaLoader.create(model(failures), "account-retry")
    val baseline = Log.count("group_leave.media.cleanup")
    val queued = retry.load("pending-failure", 4, true) { _, _ -> error("canceled failure published") }
    workerExit()
    val fd = failures.single()
    // This is an injected cleanup-exception contract, not a claim that Android IOException keeps an FD open.
    fd.closeFailures = 3
    queued.close()
    checkThat(Handler.pending() == 0 && requestCount(retry) == 0 && owner(retry).size() == 0,
        "asset cleanup failure does not block request cancellation/removal")
    retry.close()
    checkThat(memory.used(PREVIEW) == 8 * MIB && memory.used(META) == 64L * 1024, "failed cleanup retains asset and metadata weights")
    rejected("create must reject while old cleanup still fails") { MonitorFavoriteMediaLoader.create(model(failures), "account-next") }
    checkThat(!fd.closed && memory.used(PREVIEW) == 8 * MIB, "failed reopen keeps prior debt")
    val reopened = MonitorFavoriteMediaLoader.create(model(failures), "account-next")
    checkThat(fd.closed && memory.used(PREVIEW) == 0L && memory.used(META) == 64L * 1024, "next create retries cleanup before new metadata admission")
    checkThat(Log.count("group_leave.media.cleanup") == baseline + 1, "one cleanup diagnostic per failed session")
    reopened.close()
    empty("cleanup retry close")
    println("PASS pending-main publication cancellation, cleanup isolation, retained failed asset/metadata and factory retry/reopen")
}

private fun taskCapacityAndActualDecodeExit() {
    CodecControl.reset()
    val gate = CodecControl.Gate(ignoreInterrupt = true)
    CodecControl.gate = gate
    val descriptors = ArrayList<ParcelFileDescriptor>()
    val media = MonitorFavoriteMediaLoader.create(model(descriptors), "account-tasks")
    var calls = 0
    media.load("running", 2, false) { _, _ -> calls++ }
    await(gate.entered, "running codec")
    repeat(23) { index -> media.load("queued-$index", 2, false) { _, _ -> calls++ } }
    checkThat(requestCount(media) == 24 && owner(media).size() == 24 && pool.queued() == 23, "24 tasks = one active decoder + 23 queued")
    var rejectedCalls = 0
    media.load("task-overflow", 2, false) { asset, failed ->
        checkThat(asset == null && failed, "25th task receives explicit failure")
        rejectedCalls++
    }
    checkThat(rejectedCalls == 1 && descriptors.size == 1 && owner(media).size() == 24, "25th task does not enter transport or queue")
    media.close()
    await(gate.interrupted, "ignored decode interruption")
    checkThat(owner(media).size() == 1 && pool.queued() == 0 && requestCount(media) == 0, "queued cancellation leaves actual running decode charged")
    checkThat(memory.used(DECODE) == MIB && memory.used(THUMB) == 409600L && memory.used(META) == 64L * 1024,
        "canceled but running codec keeps decode, image and metadata weights")
    checkThat(!descriptors.single().closed, "codec still owns descriptor before actual exit")
    rejected("reopen blocked until native-like decode actually returns") { MonitorFavoriteMediaLoader.create(model(descriptors), "account-new") }
    gate.release.countDown()
    workerExit()
    checkThat(owner(media).size() == 0 && descriptors.single().closed && calls == 0, "actual exit releases canceled work without UI callback")
    empty("actual codec exit")
    CodecControl.reset()
    val next = MonitorFavoriteMediaLoader.create(model(descriptors), "account-new")
    next.close()
    empty("reopen after actual codec exit")
    println("PASS 24-task cap, queue rejection, interrupt-ignoring decode, actual-exit resource retention and reopen")
}

private fun pinsAndRealVideoViewRelease() {
    CodecControl.reset()
    val descriptors = ArrayList<ParcelFileDescriptor>()
    val media = MonitorFavoriteMediaLoader.create(model(descriptors), "account-pin")
    val video = completed(media, "pinned-video", 4, true).asset as MonitorFavoriteMediaLoader.Video
    val pin = video.hold()
    media.close()
    checkThat(!video.descriptor.closed && memory.used(PREVIEW) == 8 * MIB && memory.used(META) == 64L * 1024,
        "unmanaged playback pin outlives loader.close and retains all weights")
    rejected("unreleased playback pin prevents replacement") { MonitorFavoriteMediaLoader.create(model(descriptors), "account-pin-new") }
    pin.close()
    pin.close()
    checkThat(video.descriptor.closed, "last pin release closes descriptor idempotently")
    empty("unmanaged playback pin")

    val loader = MonitorFavoriteMediaLoader.create(model(descriptors), "account-player")
    val asset = completed(loader, "player-video", 4, true).asset as MonitorFavoriteMediaLoader.Video
    val type = Class.forName("com.nice.mm.ui.MonitorFavoriteVideoView")
    val constructor = type.declaredConstructors.single().apply { isAccessible = true }
    val view = constructor.newInstance(Context(), asset, { }) as AutoCloseable
    val created = type.getDeclaredMethod("surfaceCreated", SurfaceHolder::class.java).apply { isAccessible = true }
    created.invoke(view, SurfaceView.last!!.holder)
    val player = MediaPlayer.last!!
    player.releaseFailures = 2
    loader.close()
    checkThat(!player.released && player.releaseCalls == 1 && !asset.descriptor.closed && memory.used(PREVIEW) == 8 * MIB,
        "actual VideoView release exception retains player, pin and descriptor")
    rejected("failed player release blocks replacement") { MonitorFavoriteMediaLoader.create(model(descriptors), "account-player-new") }
    checkThat(player.releaseCalls == 2 && !asset.descriptor.closed, "factory retries actual VideoView close")
    val reopened = MonitorFavoriteMediaLoader.create(model(descriptors), "account-player-new")
    checkThat(player.released && player.releaseCalls == 3 && asset.descriptor.closed && memory.used(PREVIEW) == 0L,
        "successful player release precedes descriptor and preview lease release")
    reopened.close()
    empty("managed playback retry")
    println("PASS Asset.hold pin lifetime and actual VideoView player-release failure/retry before descriptor/budget release")
}

fun main() {
    thumbnailAndPreviewBudgets()
    videoAndRetriever()
    responseIdentityAndLateClose()
    pendingPublicationAndCleanupRetry()
    taskCapacityAndActualDecodeExit()
    pinsAndRealVideoViewRelease()
    empty("suite final")
    println("PASS favorite-media loader $assertions assertions; all actual executor exits and main publications settled")
}
