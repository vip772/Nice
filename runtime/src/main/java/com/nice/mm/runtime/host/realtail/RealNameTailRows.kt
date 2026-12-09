package com.nice.mm.runtime.host.realtail

import android.text.SpannableStringBuilder
import android.text.Spanned
import android.widget.TextView
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.feature.GroupRealNameTailSettings as S
import com.nice.mm.core.membertitle.MemberTitleModel
import com.nice.mm.core.realtail.GroupRealNameTailRules
import com.nice.mm.runtime.host.HostDirectory
import com.nice.mm.runtime.host.chatname.ChatNameSurface
import java.lang.ref.WeakReference
import java.util.WeakHashMap

/** Tail-only identities. A title can attach/detach independently on the same native username. */
internal class RealNameTailRows(feature: FeatureContext) {
    class Binding(val room: String, val member: String, chat: Any, component: Any,
                  internal val surface: ChatNameSurface.Token) {
        val chat = WeakReference(chat)
        val component = WeakReference(component)
        internal var retryKey = ""
        internal var styledKey: List<Any>? = null
        internal var styled: CharSequence? = null
    }
    private val owner = Any()
    private val rows = WeakHashMap<TextView, Binding>()
    private val prefixEnabled = feature.setting(S.GLOBAL_PREFIX_ENABLED)
    private val prefix = feature.setting(S.GLOBAL_PREFIX)
    val showGender: Boolean = feature.setting(S.SHOW_GENDER)
    val showRegion: Boolean = feature.setting(S.SHOW_REGION)
    private val male = feature.setting(S.GENDER_MALE_TEXT)
    private val female = feature.setting(S.GENDER_FEMALE_TEXT)
    private val unknown = feature.setting(S.GENDER_UNKNOWN_TEXT)
    private val tailColor = MemberTitleModel.parseColorSpec(feature.setting(S.TAIL_COLOR))
    private val bracketColor = MemberTitleModel.parseColorSpec(feature.setting(S.BRACKET_COLOR))
    private val genderColor = MemberTitleModel.parseColorSpec(feature.setting(S.GENDER_COLOR))
    private val regionColor = MemberTitleModel.parseColorSpec(feature.setting(S.REGION_COLOR))
    private val tailWeight = feature.setting(S.TAIL_WEIGHT)
    private val bracketWeight = feature.setting(S.BRACKET_WEIGHT)
    private val genderWeight = feature.setting(S.GENDER_WEIGHT)
    private val regionWeight = feature.setting(S.REGION_WEIGHT)

    fun bind(view: TextView, room: String, member: String, chat: Any, component: Any): Binding? {
        remove(view)
        if (rows.size >= MAX_ROWS) return null
        val token = ChatNameSurface.Token(owner, room, member)
        if (!ChatNameSurface.attach(view, token)) return null
        return Binding(room, member, chat, component, token).also { rows[view] = it }
    }
    fun snapshot(): List<Pair<TextView, Binding>> = rows.entries.map { it.key to it.value }
    fun binding(view: TextView): Binding? = rows[view]
    fun isCurrent(view: TextView, binding: Binding) = rows[view] === binding
    fun needsName(view: TextView, binding: Binding) = isCurrent(view, binding) && ChatNameSurface.needsName(view, binding.surface)
    fun needsProfile(profile: HostDirectory.RealTailContact?): Boolean =
        showGender && gender(profile?.gender() ?: 0).isEmpty() || showRegion && profile?.region().isNullOrBlank()

    fun render(view: TextView, binding: Binding, rawTail: String, profile: HostDirectory.RealTailContact?, nativeAllowed: Boolean): Boolean {
        if (!isCurrent(view, binding)) return false
        val display = GroupRealNameTailRules.displayTail(rawTail, prefixEnabled, prefix)
        val region = if (showRegion) profile?.region()?.trim()?.replace(PROFILE_SPACES, " ").orEmpty() else ""
        val gender = if (showGender) gender(profile?.gender() ?: 0) else ""
        val suffixLength = 2 + display.length + (if (showGender && gender.isNotEmpty()) 1 + gender.length else 0) +
            (if (showRegion && region.isNotEmpty()) 1 + region.length else 0)
        if (display.isNotEmpty() && suffixLength > ChatNameSurface.MAX_DECORATION_CHARS)
            throw java.util.concurrent.RejectedExecutionException("Real-name decoration text capacity")
        // Check before retaining a key or styled copy: a profile evicted from the bounded cache
        // must not remain pinned through an oversized per-row decoration.
        val key = if (display.isEmpty()) emptyList() else listOf(display, if (showGender) gender else "", if (showRegion) region else "")
        if (binding.styledKey != key) {
            binding.styled = if (display.isEmpty()) null else SpannableStringBuilder().apply {
                fun part(value: String, color: MemberTitleModel.ColorSpec?, weight: Int) {
                    val start = length
                    append(value)
                    setSpan(RealNameTailSpan(color, weight), start, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                part("(", bracketColor, bracketWeight)
                part(display, tailColor, tailWeight)
                if (showGender && gender.isNotEmpty()) { append(' '); part(gender, genderColor, genderWeight) }
                if (showRegion && region.isNotEmpty()) { append(' '); part(region, regionColor, regionWeight) }
                part(")", bracketColor, bracketWeight)
            }
            binding.styledKey = key
        }
        val fallback = profile?.displayName()?.trim()?.replace(PROFILE_SPACES, " ")
            ?.takeUnless { it.startsWith("微信用户(") || it.startsWith("微信用户（") }.orEmpty()
        return ChatNameSurface.renderTail(view, binding.surface, binding.styled, fallback, nativeAllowed)
    }
    private fun gender(value: Int): String = when (value) { 1 -> male; 2 -> female; else -> unknown }
    fun remove(view: TextView, nativeAllowed: Boolean = true) {
        val binding = rows[view] ?: return
        ChatNameSurface.remove(view, binding.surface, nativeAllowed)
        rows.remove(view)
    }
    fun close(nativeAllows: (Binding) -> Boolean) {
        var failure: Throwable? = null
        snapshot().forEach { (view, binding) ->
            try { ChatNameSurface.remove(view, binding.surface, nativeAllows(binding)); rows.remove(view) }
            catch (error: Throwable) { if (failure == null) failure = error }
        }
        failure?.let { throw it }
    }
    companion object { const val MAX_ROWS = 128 }
}

private val PROFILE_SPACES = Regex("[\\n\\r\\t]+")
