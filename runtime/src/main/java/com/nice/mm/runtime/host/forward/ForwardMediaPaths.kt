package com.nice.mm.runtime.host.forward

import com.nice.mm.core.host.HostProfile
import com.nice.mm.core.host.HostReflection
import com.nice.mm.runtime.host.HostEnvironment
import java.io.File
import java.io.InputStream
import java.lang.reflect.Method

/** Source path resolution: native path, direct file, then a feature-owned VFS materialization. */
internal class ForwardImages(private val host: ForwardHost) {
    private val paths = ForwardPathFiles(host, "image", 32L * 1024 * 1024)
    private val modern = host.profile == HostProfile.V8080_3220
    private val getter = host.targets.exact(if (modern) "Lg61/a1;->Hj()Lg61/k0;" else "Ll51/b1;->ej()Ll51/l0;")
        .apply { check(java.lang.reflect.Modifier.isStatic(modifiers)) }
    private val best = host.targets.exact(if (modern) "Lg61/k0;->M2(Lcom/tencent/mm/storage/f9;)Ljava/lang/String;"
        else "Ll51/l0;->C2(Lcom/tencent/mm/storage/e9;)Ljava/lang/String;")
    private val tokenContract = host.targets.type(if (modern) "ep3.u0" else "rn3.u0")
    private val tokenPath = host.targets.method(if (modern) "mc0.b" else "wb0.b", if (modern) "Xj" else "tj",
        String::class.java, String::class.java, java.lang.Boolean.TYPE)

    private val sender = com.nice.mm.runtime.host.payment.PaymentImageSender(host.context, host.application, host.profile.versionCode(), host.loader)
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
        val target = host.service(tokenContract) ?: return ""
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
    private val modern = host.profile == HostProfile.V8080_3220
    private val contract = host.targets.type(if (modern) "rb5.q" else "ab5.q")
    private val path = host.targets.method(if (modern) "fj0.d" else "qi0.d", if (modern) "Mj" else "kj",
        String::class.java, String::class.java)
    private val sender = com.nice.mm.runtime.host.payment.PaymentVideoSender(host.context, host.application, host.profile.versionCode(), host.loader)
    fun send(talker: String, path: String) = host.sameAccount() && sender.send(talker, path)
    fun ensureThumbPath(video: String, existing: String): String {
        if (existing.isNotBlank() && File(existing).isFile) return existing
        return host.disk.thumbnail(video)
    }
    fun resolvePathToken(token: String): String {
        HostEnvironment.requireWorker()
        if (token.isBlank()) return ""
        paths.materialize(token).takeIf { it.isNotBlank() }?.let { return it }
        val target = host.service(contract) ?: return ""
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
