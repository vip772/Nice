package android.util

object Log {
    private val messages = ArrayList<String>()
    @JvmStatic @Synchronized fun e(tag: String, text: String): Int { messages.add(text); return 0 }
    @JvmStatic @Synchronized fun count(text: String): Int = messages.count { it == text }
}
