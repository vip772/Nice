package com.nice.mm.runtime.host.forward

import com.nice.mm.core.host.HostReflection
import com.nice.mm.runtime.host.HostEnvironment
import java.io.File
import java.io.InputStream
import java.lang.reflect.Method

/** Source path resolution: native path, direct file, then a feature-owned VFS materialization. */
internal class ForwardImages(private val host: ForwardHost) {
    private val paths = ForwardPathFiles(host, "image", 32L * 1024 * 1024)
    private val owner = host.targets.type("l51.l0")
    private val getter = host.targets.type("l51.b1").getDeclaredMethod("ej").apply {
        check(returnType == owner && java.lang.reflect.Modifier.isStatic(modifiers)); isAccessible = true
    }
    private val best = host.targets.method("l51.l0", "C2", String::class.java, host.targets.type("com.tencent.mm.storage.e9"))
    private val service = host.targets.type("ph5.n0").getDeclaredMethod("c", Class::class.java).apply { isAccessible = true }
    private val tokenContract = host.targets.type("rn3.u0")
    private val tokenPath = host.targets.method("wb0.b", "tj", String::class.java, String::class.java, java.lang.Boolean.TYPE)

    private val sender = com.nice.mm.runtime.host.payment.PaymentImageSender(host.context, host.application, host.context.requireHostCapability(com.nice.mm.core.host.HostCapability.LEGACY_CONTRACTS).versionCode(), host.loader)
    fun canSendSilently() = true
    fun send(talker: String, path: String) = host.sameAccount() && sender.send(talker, path)
    fun sendOriginal(talker: String, path: String) = send(talker, path)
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

internal class ForwardVideos(private val host: ForwardHost) {
    private val paths = ForwardPathFiles(host, "video", 100L * 1024 * 1024)
    private val service = host.targets.type("ph5.n0").getDeclaredMethod("c", Class::class.java).apply { isAccessible = true }
    private val contract = host.targets.type("ab5.q")
    private val path = host.targets.method("qi0.d", "kj", String::class.java, String::class.java)
    private val sender = com.nice.mm.runtime.host.payment.PaymentVideoSender(host.context, host.application, host.context.requireHostCapability(com.nice.mm.core.host.HostCapability.LEGACY_CONTRACTS).versionCode(), host.loader)
    fun send(talker: String, path: String) = host.sameAccount() && sender.send(talker, path)
    fun ensureThumbPath(video: String, existing: String): String {
        if (existing.isNotBlank() && File(existing).isFile) return existing
        return host.disk.thumbnail(video)
    }
    fun resolvePathToken(token: String): String {
        HostEnvironment.requireWorker()
        if (token.isBlank()) return ""
        paths.materialize(token).takeIf { it.isNotBlank() }?.let { return it }
        val target = HostReflection.invoke(service, null, contract) ?: return ""
        if (!path.declaringClass.isInstance(target)) return ""
        return paths.materialize(HostReflection.invoke(path, target, token) as? String ?: "")
    }
}

/** The shared feature disk owner retains handed-off files through the native Activity lifetime. */
internal class ForwardPathFiles(private val host: ForwardHost, private val kind: String, private val maximum: Long) {
    private val open: Method = host.targets.type("com.tencent.mm.vfs.z6").getDeclaredMethod("E", String::class.java).apply {
        check(InputStream::class.java.isAssignableFrom(returnType) && java.lang.reflect.Modifier.isStatic(modifiers))
        isAccessible = true
    }
    fun materialize(path: String, extension: String = ""): String = host.disk.materialize(path, kind, maximum, extension) {
        runCatching { HostReflection.invoke(open, null, path) as? InputStream }.getOrNull()
    }
}
