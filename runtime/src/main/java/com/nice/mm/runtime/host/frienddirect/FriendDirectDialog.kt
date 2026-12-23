package com.nice.mm.runtime.host.frienddirect

import com.nice.mm.runtime.host.ui.NiceDialogStyle
import android.app.Activity
import android.app.Dialog
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.RippleDrawable
import android.content.res.ColorStateList
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import com.nice.mm.core.feature.MonetPalette.Role
import com.nice.mm.runtime.host.conversationanalysis.ConversationAnalysisReportDialog as Theme
import com.nice.mm.runtime.host.monet.MonetUiTheme
import java.util.LinkedHashMap
import java.util.WeakHashMap

/** A recycled five-row viewport. At most three 32-row text pages and eight 96px avatars are retained. */
internal class FriendDirectDialog @JvmOverloads constructor(
    private val activity: Activity,
    total: Int,
    first: List<FriendDirectQuery.Entry>,
    private val usable: () -> Boolean,
    private val dismissed: () -> Unit,
    private val requestPage: (Int) -> Unit,
    private val requestAvatar: (String) -> Unit,
    private val selected: (String) -> Unit,
    private val quickReply: (FriendDirectQuery.Entry) -> Unit = {},
) : AutoCloseable {
    private class Holder(val row: LinearLayout, val avatar: ImageView, val name: TextView, val reply: TextView) {
        var entry: FriendDirectQuery.Entry? = null
    }
    private val pages = LinkedHashMap<Int, List<FriendDirectQuery.Entry>>(4, .75f, true)
    private val images = LinkedHashMap<String, Bitmap>(9, .75f, true)
    private val targets = WeakHashMap<ImageView, String>()
    private val attempted = LinkedHashSet<String>()
    private val waiting = LinkedHashSet<Int>()
    private val failedPages = LinkedHashSet<Int>()
    private var incoming: Bitmap? = null
    private val dialog = Dialog(activity)
    private var itemCount = if (first.size < PAGE_SIZE) minOf(total, first.size) else total
    private var closed = false
    private var notified = false
    private val adapter = object : BaseAdapter() {
        override fun getCount() = itemCount
        override fun getItem(position: Int): FriendDirectQuery.Entry? = pages[position / PAGE_SIZE]?.getOrNull(position % PAGE_SIZE)
        override fun getItemId(position: Int) = position.toLong()
        override fun isEnabled(position: Int) = getItem(position) != null
        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val holder = convertView?.tag as? Holder ?: holder()
            val entry = getItem(position)
            holder.entry = entry
            val page = position / PAGE_SIZE
            holder.name.text = entry?.name() ?: if (page in failedPages) "加载失败，请重新打开" else "正在加载…"
            holder.row.contentDescription = entry?.name()
            holder.reply.isEnabled = entry != null
            holder.reply.visibility = if (entry != null) View.VISIBLE else View.INVISIBLE
            holder.reply.contentDescription = entry?.let { "快捷回复 ${it.name()}" }
            holder.avatar.setImageDrawable(null)
            targets.remove(holder.avatar)
            if (entry == null) {
                if (page !in failedPages && !pages.containsKey(page) && waiting.size < MAX_PAGES && waiting.add(page)) requestPage(page)
            } else {
                while (targets.size >= MAX_IMAGES && !targets.containsKey(holder.avatar)) {
                    val oldest = targets.keys.firstOrNull() ?: break
                    oldest.setImageDrawable(null)
                    targets.remove(oldest)
                }
                targets[holder.avatar] = entry.id()
                val bitmap = images[entry.id()]
                if (bitmap != null) holder.avatar.setImageBitmap(bitmap)
                else {
                    if (attempted.add(entry.id())) requestAvatar(entry.id())
                }
            }
            return holder.row
        }
    }

    init {
        require(total in 0..FriendDirectQuery.MAX_MEMBERS)
        require(first.size <= PAGE_SIZE)
        pages[0] = first
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(16))
            NiceDialogStyle.panel(this, Theme.pageColor(activity))
        }
        root.addView(Theme.text(activity, "好友直达", 22f, Theme.foreground(activity), false),
            LinearLayout.LayoutParams(-1, dp(40)))
        val body = FrameLayout(activity)
        val list = ListView(activity).apply {
            divider = ColorDrawable(Color.TRANSPARENT)
            dividerHeight = dp(ROW_GAP)
            setPadding(0, 0, 0, 0)
            clipToPadding = true
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            setBackgroundColor(Color.TRANSPARENT)
            adapter = this@FriendDirectDialog.adapter
            setOnItemClickListener { _, _, position, _ ->
                val entry = this@FriendDirectDialog.adapter.getItem(position)
                if (entry != null && canUse()) selected(entry.id())
            }
        }
        body.addView(list, FrameLayout.LayoutParams(-1, -1))
        if (itemCount == 0) body.addView(Theme.text(activity, "本群暂无已添加的好友", 14f, Theme.mutedColor(activity), false).apply {
            gravity = Gravity.CENTER
        }, FrameLayout.LayoutParams(-1, -1))
        val screen = activity.resources.displayMetrics
        val rowsHeight = dp(ROW_HEIGHT * itemCount.coerceIn(1, VISIBLE_ROWS))
        val chrome = dp(72)
        val height = (rowsHeight + chrome).coerceAtMost((screen.heightPixels * .85f).toInt())
        root.addView(body, LinearLayout.LayoutParams(-1, (height - chrome).coerceAtLeast(dp(48))))
        dialog.setContentView(root)
        dialog.setOnDismissListener {
            clearImages()
            pages.clear()
            waiting.clear()
            failedPages.clear()
            attempted.clear()
            closed = true
            if (!notified) { notified = true; dismissed() }
        }
        Theme.prepareWindow(activity, dialog, height.toFloat() / screen.heightPixels,
            minOf(.92f, dp(560).toFloat() / screen.widthPixels))
    }

    fun show() { if (canUse()) dialog.show() }
    fun page(index: Int, entries: List<FriendDirectQuery.Entry>) {
        if (!canUse()) return
        require(index >= 0 && entries.size <= PAGE_SIZE)
        waiting.remove(index)
        failedPages.remove(index)
        if (entries.size < PAGE_SIZE) itemCount = minOf(itemCount, index * PAGE_SIZE + entries.size)
        while (pages.size >= MAX_PAGES && !pages.containsKey(index)) pages.remove(pages.keys.first())
        pages[index] = entries
        val retained = pages.values.flatMap { rows -> rows.map { it.id() } }.toHashSet()
        attempted.retainAll(retained)
        adapter.notifyDataSetChanged()
    }
    fun pageFailed(index: Int) {
        // Failed pages do not occupy request slots or start a retry loop on adapter rebinding.
        if (canUse()) {
            waiting.remove(index)
            while (failedPages.size >= MAX_PAGES && index !in failedPages) failedPages.remove(failedPages.first())
            failedPages.add(index)
            adapter.notifyDataSetChanged()
        }
    }
    fun wantsAvatar(id: String): Boolean = canUse() && targets.values.any { it == id }
    fun avatarCancelled(id: String) { attempted.remove(id) }
    fun avatar(id: String, bitmap: Bitmap?) {
        if (bitmap == null) return
        incoming = bitmap
        if (!wantsAvatar(id)) { bitmap.recycle(); incoming = null; avatarCancelled(id); return }
        while (images.size >= MAX_IMAGES && !images.containsKey(id)) {
            val oldest = images.keys.first()
            targets.entries.filter { it.value == oldest }.forEach { it.key.setImageDrawable(null) }
            images.remove(oldest)?.recycle()
            attempted.remove(oldest)
        }
        val previous = images.put(id, bitmap)
        incoming = null
        previous?.takeIf { it !== bitmap }?.recycle()
        targets.entries.filter { it.value == id }.forEach { it.key.setImageBitmap(bitmap) }
    }
    private fun holder(): Holder {
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL or Gravity.START
            setPadding(dp(ROW_HORIZONTAL_PADDING), 0, dp(ROW_HORIZONTAL_PADDING), 0)
            layoutParams = android.widget.AbsListView.LayoutParams(-1, dp(ROW_HEIGHT - ROW_GAP))
            val outline = MonetUiTheme.color(activity, Role.OUTLINE, Theme.mutedColor(activity))
            background = RippleDrawable(ColorStateList.valueOf((Theme.foreground(activity) and 0x00ffffff) or 0x1a000000),
                Theme.stroke(Theme.cardColor(activity), outline, dp(12), dp(1)), Theme.rounded(Color.WHITE, dp(12)))
        }
        val image = ImageView(activity).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = Theme.rounded(Theme.panelColor(activity), dp(AVATAR_SIZE / 2))
            clipToOutline = true
        }
        row.addView(image, LinearLayout.LayoutParams(dp(AVATAR_SIZE), dp(AVATAR_SIZE)).apply {
            marginEnd = dp(AVATAR_GAP)
        })
        val name = Theme.text(activity, "", 16f, Theme.foreground(activity), false).apply {
            setSingleLine(true)
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER_VERTICAL or Gravity.START
        }
        row.addView(name, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(ROW_HORIZONTAL_PADDING) })
        val reply = Theme.pill(activity, "快捷回复", Theme.accent(activity)).apply {
            NiceDialogStyle.pill(this, Theme.accent(activity))
            isFocusable = false
            setSingleLine(true)
        }
        row.addView(reply, LinearLayout.LayoutParams(-2, dp(48)))
        return Holder(row, image, name, reply).also { holder ->
            row.tag = holder
            reply.setOnClickListener {
                val entry = holder.entry
                if (entry != null && canUse()) quickReply(entry)
            }
        }
    }
    private fun canUse() = !closed && !activity.isFinishing && !activity.isDestroyed && usable()
    private fun clearImages() {
        targets.keys.toList().forEach { it.setImageDrawable(null) }
        targets.clear()
        incoming?.takeIf { !it.isRecycled }?.recycle()
        incoming = null
        images.values.forEach { if (!it.isRecycled) it.recycle() }
        images.clear()
    }
    override fun close() {
        // A failed native dismiss leaves this object reachable for the owner's next cleanup attempt.
        dialog.dismiss()
        clearImages()
        pages.clear()
        waiting.clear()
        failedPages.clear()
        attempted.clear()
        closed = true
    }
    fun cleanupComplete() = closed && !dialog.isShowing && incoming == null && images.isEmpty() && targets.isEmpty() &&
        pages.isEmpty() && waiting.isEmpty() && failedPages.isEmpty() && attempted.isEmpty()
    private fun dp(value: Int) = Theme.dp(activity, value)
    companion object {
        private const val ROW_HEIGHT = 64
        private const val ROW_GAP = 6
        private const val ROW_HORIZONTAL_PADDING = 8
        private const val AVATAR_SIZE = 40
        private const val AVATAR_GAP = 12
        private const val VISIBLE_ROWS = 5
        private const val MAX_PAGES = 3
        private const val MAX_IMAGES = 8
        private const val PAGE_SIZE = 32
    }
}
