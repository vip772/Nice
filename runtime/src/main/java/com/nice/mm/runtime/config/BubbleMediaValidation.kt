package com.nice.mm.runtime.config
import com.nice.mm.core.feature.MessageBubbleSettings as S
import com.nice.mm.runtime.host.HostEnvironment
import com.nice.mm.runtime.host.bubble.MessageBubbleImage
import java.io.File
import java.io.IOException
/** Sequential worker-only validation; never publish a bubble reference to unvalidated image bytes. */
object BubbleMediaValidation {
    @JvmStatic @Throws(IOException::class) fun validateImage(file: File) {
        HostEnvironment.requireWorker()
        if (!file.isFile || file.length() <= 0 || file.length() > S.MAX_FILE_BYTES)
            throw IOException("Bubble attachment capacity")
        val image = MessageBubbleImage.decode(file) ?: throw IOException("Invalid bubble image")
        try {
            if (image.bitmap.allocationByteCount > 8 * 1024 * 1024) throw IOException("Bubble bitmap capacity")
        } finally { if (!image.bitmap.isRecycled) image.bitmap.recycle() }
    }
    @JvmStatic @Throws(IOException::class) fun validateReferences(configuration: Map<String, *>, attachments: Map<String, File>) {
        HostEnvironment.requireWorker()
        val validated = HashSet<String>()
        for (slot in S.Slot.values()) {
            val reference = configuration[slot.setting().id()] as? String ?: continue
            if (reference.isEmpty() || !validated.add(reference)) continue
            if (!slot.setting().accepts(reference)) throw IOException("Invalid bubble reference")
            val file = attachments[reference.removePrefix(PaymentMediaStore.PREFIX)] ?: throw IOException("Missing bubble attachment")
            validateImage(file)
        }
    }
}