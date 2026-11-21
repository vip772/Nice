package com.nice.mm.runtime.host.membertitle

import android.app.Activity
import com.nice.mm.core.membertitle.MemberTitleEntries

internal class MemberTitleEditor(
    val activity: Activity,
    before: MemberTitleEntries.Entry?,
    member: String,
    roleLabel: String,
    private val active: () -> Boolean,
    private val save: (String, String, String, (Boolean, String?) -> Unit) -> Unit,
) : AutoCloseable {
    fun show() { check(active()); latest = this }
    fun persist(title: String, callback: (Boolean, String?) -> Unit) = save(title, "", "", callback)
    override fun close() { if (latest === this) latest = null }
    companion object { var latest: MemberTitleEditor? = null }
}
