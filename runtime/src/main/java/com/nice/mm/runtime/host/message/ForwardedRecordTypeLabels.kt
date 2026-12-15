package com.nice.mm.runtime.host.message

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Looper
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.host.HostProfile
import android.app.Application
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.lang.ref.WeakReference
import java.lang.reflect.Field
import java.lang.reflect.Method

/** 合并转发详情的 dataitem 类型与聊天消息 rawType 是不同枚举，不能互相代入。 */
internal class ForwardedRecordTypeLabels(
    private val context: FeatureContext,
    private val application: Application,
    private val resources: MessageResources,
    private val enabled: () -> Boolean,
    private val styleLabel: (TextView, String) -> Unit,
    private val logger: (String, Throwable?) -> Unit
) {
    private data class Targets(val bind: Method, val detail: Class<*>, val dataType: Field)
    private data class RowState(val label: WeakReference<TextView>, var type: Int? = null)

    // Values must not strongly retain a descendant of the weak row key.
    private val rows = MessageWeakMap<View, RowState>()
    private val adapters = MessageWeakMap<BaseAdapter, Boolean>()
    private var installed = false
    @Volatile private var destroyed = false
    private var lastFailure = 0L

    /** Installed on the Nice control worker; FeatureContext owns rollback and unhook. */
    @Synchronized
    fun install(): Boolean {
        if (destroyed) return false
        if (installed) return true
        return try {
            val targets = locate()
            context.modify(targets.bind) { call ->
                val onMain = Looper.myLooper() == Looper.getMainLooper()
                if (!destroyed && context.isActive() && onMain) (call.argument(1) as? View)?.let(::clearRow)
                val result = call.proceed()
                if (!destroyed && context.isActive() && onMain) {
                    val row = result as? View
                    if (row != null) {
                        clearRow(row)
                        val activity = activity(row.context)
                        val adapter = call.receiver() as? BaseAdapter
                        if (activity != null && targets.detail.isInstance(activity) && adapter != null && enabled()) {
                            adapters[adapter] = true
                            try {
                                val item = adapter.getItem(call.argument(0) as Int)
                                if (item != null && targets.dataType.declaringClass.isInstance(item)) {
                                    val type = KavaReflector.readField(targets.dataType, item) as? Int
                                    if (type != null) bindLabel(row, type)
                                }
                            } catch (error: Throwable) { logFailure("聊天记录类型绑定失败", error) }
                        }
                    }
                }
                result
            }
            installed = true
            true
        } catch (error: Throwable) {
            logger("聊天记录类型Hook安装失败", error)
            false
        }
    }

    fun refresh() {
        // 投递被拒（本代已关闭或队列拒绝）时只是这一次刷新丢了，登记表本身不受污染。
        if (!resources.post("forwarded-refresh") {
                if (destroyed) return@post
                try {
                    rows.values.forEach { state ->
                        state.label.get()?.let { label ->
                            if (!enabled() || state.type == null) label.visibility = View.GONE
                            else applyStyle(label, MessageTypeLabels.recordLabel(state.type!!))
                        }
                    }
                    // Rebind visible rows when enabling after their first bind ran with the option off.
                    adapters.keys.toList().forEach { it.notifyDataSetChanged() }
                } catch (error: Throwable) {
                    logFailure("聊天记录类型刷新失败", error)
                }
            }) {
            logFailure("聊天记录类型刷新投递被拒", IllegalStateException("main queue rejected refresh"))
        }
    }

    @Synchronized
    fun destroy() {
        destroyed = true
        var failure: Throwable? = null
        rows.entries.toList().forEach { (row, state) ->
            try {
                state.label.get()?.let { label -> (label.parent as? ViewGroup)?.removeView(label) }
                rows.remove(row)
            } catch (error: Throwable) {
                if (failure == null) failure = error else failure!!.addSuppressed(error)
            }
        }
        adapters.clear()
        failure?.let { throw it }
    }

    private fun clearRow(row: View) {
        rows[row]?.let { state ->
            state.type = null
            state.label.get()?.apply { text = ""; visibility = View.GONE }
        }
    }

    private fun bindLabel(row: View, type: Int) {
        val column = contentColumn(row) ?: return
        val existing = rows[row]
        val label = existing?.label?.get()?.takeIf { it.parent === column } ?: TextView(row.context).also {
            existing?.label?.get()?.let { old -> (old.parent as? ViewGroup)?.removeView(old) }
            // All six verified wrappers share a vertical body ending in a 1 px separator.
            // Insert above that separator, without wrapping/reparenting or changing host tags/clicks.
            val separator = column.getChildAt(column.childCount - 1)
            val index = if (separator is ImageView && separator.layoutParams?.height == 1) {
                column.childCount - 1
            } else column.childCount
            column.addView(it, index, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ))
            rows[row] = RowState(WeakReference(it))
        }
        rows[row]?.type = type
        applyStyle(label, MessageTypeLabels.recordLabel(type))
    }

    private fun applyStyle(label: TextView, text: String) {
        styleLabel(label, text)
        label.gravity = Gravity.START or Gravity.CENTER_VERTICAL
        label.isClickable = false
        label.isLongClickable = false
        label.isFocusable = false
        label.visibility = View.VISIBLE
    }

    private fun contentColumn(row: View): LinearLayout? {
        val root = row as? LinearLayout ?: return null
        if (root.orientation != LinearLayout.HORIZONTAL) return null
        // Structural validation, rather than version-specific obfuscated IDs or fixed child indices.
        val columns = (0 until root.childCount).mapNotNull { root.getChildAt(it) as? LinearLayout }
            .filter { it.orientation == LinearLayout.VERTICAL }
        return columns.singleOrNull()?.takeIf { it.childCount >= 2 }
    }

    private fun activity(context: Context): Activity? {
        var current = context
        repeat(12) {
            if (current is Activity) return current
            val next = (current as? ContextWrapper)?.baseContext ?: return null
            if (next === current) return null
            current = next
        }
        return null
    }

    private fun locate(): Targets {
        val loader = application.classLoader
        val adapter = Class.forName("com.tencent.mm.plugin.record.ui.h0", false, loader)
        val bind = adapter.getDeclaredMethod("getView", Integer.TYPE, View::class.java, ViewGroup::class.java)
        check(validBind(bind))
        val detail = Class.forName("com.tencent.mm.plugin.record.ui.RecordMsgDetailUI", false, loader)
        val data = if (context.hostProfile() == HostProfile.V8080_3220) "gd5.nr0" else "pc5.rq0"
        val field = Class.forName(data, false, loader).getDeclaredField("I").apply { isAccessible = true }
        check(field.type == Integer.TYPE)
        return Targets(bind, detail, field)
    }
    private fun validBind(method: Method): Boolean = !KavaReflector.isAbstract(method) &&
        BaseAdapter::class.java.isAssignableFrom(method.declaringClass) &&
        method.returnType == View::class.java && method.parameterTypes.contentEquals(
            arrayOf(Integer.TYPE, View::class.java, ViewGroup::class.java)
        )

    private fun logFailure(message: String, error: Throwable) {
        val now = android.os.SystemClock.uptimeMillis()
        if (now - lastFailure < 10_000L && lastFailure != 0L) return
        lastFailure = now
        logger(message, error)
    }
}
