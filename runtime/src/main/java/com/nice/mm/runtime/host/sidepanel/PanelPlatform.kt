package com.nice.mm.runtime.host.sidepanel

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import com.nice.mm.core.host.HostReflection
import java.lang.reflect.Method

internal data class PanelActivityCall(val thisObject: Any?, val args: Array<Any?>)

internal object PanelReflection {
    fun loadClass(name: String, loader: ClassLoader): Class<*>? =
        runCatching { Class.forName(name, false, loader) }.getOrNull()

    fun findMethod(type: Class<*>?, name: String, vararg args: Class<*>): Method? =
        type?.let { runCatching { HostReflection.findMethod(it, name, *args) }.getOrNull() }

    fun findMethodRecursive(type: Class<*>?, name: String, vararg args: Class<*>) =
        findMethod(type, name, *args)

    fun readField(receiver: Any, name: String): Any? =
        runCatching { HostReflection.findField(receiver.javaClass, name).get(receiver) }.getOrNull()

    fun invoke(method: Method?, receiver: Any?, vararg args: Any?): Any? =
        runCatching { method?.let { HostReflection.invoke(it, receiver, *args) } }.getOrNull()
}

internal object PanelAvatarSettings {
    const val KEY_AVATAR_EFFECT = "avatar_effect_enable"
    const val KEY_AVATAR_LIGHTNING = "avatar_effect_lightning"
    const val KEY_AVATAR_COLOR = "avatar_effect_color"
    const val KEY_AVATAR_WIDTH = "avatar_effect_width"
    const val KEY_AVATAR_SPEED = "avatar_effect_speed"
}

internal object PanelApis {
    fun currentActivityValue(): Activity? = PanelServices.require().currentActivity()

    fun account() = this

    fun selfName() = PanelServices.require().profileName
}

internal object PanelNavigation {
    private val SESSION = android.os.Binder()

    fun settings(activity: Activity, route: String) {
        activity.startActivity(
            Intent()
                .setClassName("com.nice.mm", "com.nice.mm.MainActivity")
                .putExtras(
                    android.os.Bundle().apply { putBinder("com.nice.mm.HOST_SESSION", SESSION) }
                )
                .putExtra("com.nice.mm.ROUTE", route)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}

internal class PanelDialog(context: Context, owner: PanelServices) : android.app.Dialog(context) {
    init {
        owner.registerDialog(this)
    }
}

internal object SidePanelImagePicker {
    fun launch(
        activity: Activity,
        key: String,
        @Suppress("UNUSED_PARAMETER") callback: (SidePanelPickResult) -> Unit,
    ) {
        PanelNavigation.settings(
            activity,
            "home-side-panel/" + if (key == "background") "appearance" else "photo",
        )
    }
}

internal enum class SidePanelPickResult {
    SAVED,
    FAILED,
}

internal object SidePanelImages {
    fun load(context: Context, key: String): Bitmap? {
        val owner = PanelServices.of(context)
        val file = owner.mediaFiles[key] ?: return null
        val lease = owner.attachments.acquire(file) ?: return null
        return lease.use {
            val bounds =
                android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeFile(file.path, bounds)
            var sample = 1
            while (
                bounds.outWidth / sample > 1440 ||
                    bounds.outHeight / sample > 2400 ||
                    bounds.outWidth.toLong() / sample * (bounds.outHeight / sample) > 2_000_000
            ) sample *= 2
            android.graphics.BitmapFactory.decodeFile(
                file.path,
                android.graphics.BitmapFactory.Options().apply { inSampleSize = sample },
            )
        }
    }

    fun photoFile(context: Context, key: String) = PanelServices.of(context).mediaFiles[key]

    fun clear(context: Context, key: String) {
        PanelServices.of(context).preferences.edit().putString(key, "").apply()
    }
}

internal object PanelDownloads {
    fun bitmap(owner: PanelServices, url: String): Bitmap? {
        if (url.isBlank()) return null
        val connection =
            owner.track(java.net.URL(url).openConnection() as java.net.HttpURLConnection)
        return try {
            connection.connectTimeout = 4000
            connection.readTimeout = 4000
            val bytes =
                connection.inputStream.use { input ->
                    val out = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    while (true) {
                        check(owner.isActive())
                        val count = input.read(buffer)
                        if (count < 0) break
                        check(out.size() + count <= 2 * 1024 * 1024)
                        out.write(buffer, 0, count)
                    }
                    out.toByteArray()
                }
            val bounds =
                android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            while (bounds.outWidth / sample > 512 || bounds.outHeight / sample > 512) sample *= 2
            android.graphics.BitmapFactory.decodeByteArray(
                bytes,
                0,
                bytes.size,
                android.graphics.BitmapFactory.Options().apply { inSampleSize = sample },
            )
        } finally {
            connection.disconnect()
            owner.untrack(connection)
        }
    }
}
