package com.nice.mm.runtime.host.swipe

import com.nice.mm.core.host.HostReflection
import com.nice.mm.runtime.host.HostEnvironment
import java.io.File
import java.io.InputStream
import java.lang.reflect.Method

/** Source path resolution: native path, direct file, then a feature-owned VFS materialization. */
internal class SwipeImages(private val host: SwipeHost) {
    private val paths = SwipePathFiles(host, "image", 32L * 1024 * 1024)
    private val modern = host.targets.modern
    private val owner = host.targets.type(if (modern) "g61.k0" else "l51.l0")
    private val getter = host.targets.type(if (modern) "g61.a1" else "l51.b1").getDeclaredMethod(if (modern) "Hj" else "ej").apply {
        check(returnType == owner && java.lang.reflect.Modifier.isStatic(modifiers)); isAccessible = true
    }
    private val best = host.targets.method(owner.name, if (modern) "M2" else "C2", String::class.java, host.targets.message)
    private val service = host.targets.type(if (modern) "fi5.n0" else "ph5.n0").getDeclaredMethod("c", Class::class.java).apply {
        check(java.lang.reflect.Modifier.isStatic(modifiers)); isAccessible = true
    }
    private val tokenContract = host.targets.type(if (modern) "ep3.u0" else "rn3.u0")
    private val tokenPath = host.targets.method(if (modern) "mc0.b" else "wb0.b", if (modern) "Xj" else "tj",
        String::class.java, String::class.java, java.lang.Boolean.TYPE)

    fun resolveBestAvailablePath(message: Any): String {
        HostEnvironment.requireWorker()
        if (!best.parameterTypes[0].isInstance(message)) return ""
        val target = HostReflection.invoke(getter, null) ?: return ""
        return paths.materialize(HostReflection.invoke(best, target, message) as? String ?: "")
    }
    fun resolvePathToken(token: String): String {
        HostEnvironment.requireWorker()
        if (token.isBlank()) return ""
        paths.materialize(token).takeIf { it.isNotBlank() }?.let { return it }
        val target = HostReflection.invoke(service, null, tokenContract) ?: return ""
        if (!tokenPath.declaringClass.isInstance(target)) return ""
        var best = ""
        for (original in listOf(true, false)) {
            val path = HostReflection.invoke(tokenPath, target, token, original) as? String ?: continue
            val readable = paths.materialize(path)
            if (readable.isNotEmpty() && (best.isEmpty() || File(readable).length() > File(best).length())) best = readable
        }
        return best
    }
}

/** The shared feature disk owner retains handed-off files through the native Activity lifetime. */
private class SwipePathFiles(private val host: SwipeHost, private val kind: String, private val maximum: Long) {
    private val open: Method = host.targets.type("com.tencent.mm.vfs.z6").getDeclaredMethod("E", String::class.java).apply {
        check(InputStream::class.java.isAssignableFrom(returnType) && java.lang.reflect.Modifier.isStatic(modifiers))
        isAccessible = true
    }
    fun materialize(path: String): String = host.files.materialize(path, kind, maximum) {
        runCatching { HostReflection.invoke(open, null, path) as? InputStream }.getOrNull()
    }
}
