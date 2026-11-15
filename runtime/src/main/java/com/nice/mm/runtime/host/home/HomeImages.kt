package com.nice.mm.runtime.host.home

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.nice.mm.core.feature.HomeExtensionSettings as S
import com.nice.mm.runtime.config.PaymentMediaStore
import com.nice.mm.runtime.host.HostEnvironment
import java.io.File
import java.io.InputStream

/** Five immutable attachment slots, preloaded on workers; draw and scroll never inspect disk. */
internal object HomeImages {
    val slots = listOf("home_calendar_background", "home_extension_photo", "home_music_avatar", "home_music_three_avatar", "home_music_style2_background")
    fun reference(context: Context, slot: String) = HomeServices.of(context).preferences.getString(slot, "").orEmpty()
    fun revision(context: Context, slot: String) = reference(context, slot).hashCode().toLong()
    fun hasImage(context: Context, slot: String) = reference(context, slot).isNotBlank()
    fun photoFile(context: Context, slot: String): File? = HomeServices.of(context).mediaFiles[reference(context, slot)]
    fun prepare(owner: HomeServices, values: Map<String, Any>): Map<String, File> {
        HostEnvironment.requireWorker()
        val references = slots.mapNotNull { slot ->
            (values[slot] as? String)?.takeIf { it.isNotBlank() }?.also { require(S.BY_SOURCE_KEY.getValue(slot).accepts(it)) }
        }
        return owner.attachments.prepare(references, { reference ->
            owner.application.contentResolver.openInputStream(PaymentMediaStore.uriForReference(reference))
        }, owner::isActive)
    }
    fun load(context: Context, slot: String): Bitmap? {
        HostEnvironment.requireWorker()
        val file = photoFile(context, slot) ?: return null
        val lease = HomeServices.of(context).attachments.acquire(file) ?: return null
        return lease.use {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, bounds)
            require(bounds.outWidth > 0 && bounds.outHeight > 0)
            val maxEdge = if (slot.contains("avatar")) 768 else 1440
            var sample = 1
            while (bounds.outWidth / sample > maxEdge || bounds.outHeight / sample > maxEdge ||
                (bounds.outWidth.toLong() / sample) * (bounds.outHeight / sample) > 2_000_000L) sample *= 2
            BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
        }
    }
}
internal object HomeHttp {
    fun readText(input: InputStream, limit: Int = 1024 * 1024): String {
        val bytes = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            if (Thread.currentThread().isInterrupted) throw java.io.InterruptedIOException()
            val count = input.read(buffer); if (count < 0) break
            require(bytes.size() + count <= limit)
            bytes.write(buffer, 0, count)
        }
        return bytes.toString("UTF-8")
    }
}