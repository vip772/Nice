package com.nice.mm.host.homebar

class ViewBackdropCaptureIdentity(val value: Any) {
    override fun equals(other: Any?): Boolean =
        other is ViewBackdropCaptureIdentity && value === other.value

    override fun hashCode(): Int = System.identityHashCode(value)
}

class ViewBackdropWindowIdentityState {
    private var lastWindowIdentity: ViewBackdropCaptureIdentity? = null

    fun update(windowToken: Any?, invalidateCapture: () -> Unit): ViewBackdropCaptureIdentity? {
        if (windowToken == null) {
            if (lastWindowIdentity != null) invalidateCapture()
            lastWindowIdentity = null
            return null
        }

        val previous = lastWindowIdentity
        if (previous?.value === windowToken) return previous
        val windowIdentity = ViewBackdropCaptureIdentity(windowToken)
        if (previous != null) invalidateCapture()
        lastWindowIdentity = windowIdentity
        return windowIdentity
    }

    fun reset() {
        lastWindowIdentity = null
    }
}

data class ViewBackdropCaptureKey(
    val source: ViewBackdropCaptureIdentity,
    val window: ViewBackdropCaptureIdentity,
    val generation: Int,
    val width: Int,
    val height: Int,
    val scrollX: Int,
    val scrollY: Int,
    val density: Float,
    val fontScale: Float,
    val layoutDirection: Int,
)

enum class ViewBackdropCaptureDecision {
    CAPTURE,
    REUSE,
    SKIP,
}

class ViewBackdropCaptureState {
    private var capturedKey: ViewBackdropCaptureKey? = null
    private var attemptedKey: ViewBackdropCaptureKey? = null
    private var hasValidCapture = false

    fun decide(key: ViewBackdropCaptureKey): ViewBackdropCaptureDecision = when {
        hasValidCapture && capturedKey == key -> ViewBackdropCaptureDecision.REUSE
        attemptedKey == key -> ViewBackdropCaptureDecision.SKIP
        else -> {
            attemptedKey = key
            ViewBackdropCaptureDecision.CAPTURE
        }
    }

    fun captureSucceeded(key: ViewBackdropCaptureKey) {
        attemptedKey = key
        capturedKey = key
        hasValidCapture = true
    }

    fun canDrawFor(source: ViewBackdropCaptureIdentity, window: ViewBackdropCaptureIdentity): Boolean {
        val key = capturedKey ?: return false
        return hasValidCapture && key.source == source && key.window == window
    }

    fun invalidate() {
        capturedKey = null
        attemptedKey = null
        hasValidCapture = false
    }
}
