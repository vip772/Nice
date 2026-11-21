package android.text.method

interface MovementMethod

class LinkMovementMethod private constructor() : MovementMethod {
    companion object {
        private val instance = LinkMovementMethod()
        @JvmStatic fun getInstance(): LinkMovementMethod = instance
    }
}
