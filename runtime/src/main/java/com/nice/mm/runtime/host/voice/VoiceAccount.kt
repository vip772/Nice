package com.nice.mm.runtime.host.voice

import com.nice.mm.core.host.HostNotReadyException
import com.nice.mm.core.host.HostReflection
import com.nice.mm.core.host.HostProfile
import java.lang.reflect.Method
import java.lang.reflect.Modifier

/** One account identity per voice feature generation; no shared account state. */
internal class VoiceAccount private constructor(private val getter: Method, val id: String) {
    fun isCurrent() = read(getter) == id

    companion object {
        fun capture(loader: ClassLoader, profile: HostProfile = HostProfile.V8078_3180): VoiceAccount {
            val owner = when (profile) {
                HostProfile.V8078_3180 -> "b41.y1"
                HostProfile.V8080_3220 -> "w41.z1"
                else -> error("Unsupported voice account profile")
            }
            val getter = HostReflection.findMethod(Class.forName(owner, false, loader), "u")
            check(Modifier.isStatic(getter.modifiers) && getter.returnType == String::class.java)
            return VoiceAccount(getter, read(getter) ?: throw HostNotReadyException())
        }

        private fun read(getter: Method): String? = try {
            (HostReflection.invoke(getter, null) as String?)?.takeIf(String::isNotBlank)
        } catch (failure: Exception) {
            // Both profiles use the native account gate; only that exact host exception means WAITING.
            val type = failure.javaClass
            val notReady = if (getter.declaringClass.name == "w41.z1") "w41.c" else "b41.c"
            if (type.name != notReady || type.classLoader !== getter.declaringClass.classLoader) throw failure
            null
        }
    }
}
