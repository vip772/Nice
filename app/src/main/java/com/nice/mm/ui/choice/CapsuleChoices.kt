package com.nice.mm.ui.choice

import com.nice.mm.core.feature.GameEmojiResults

/** A visual option keeps its receiver value separate from its position and displayed label. */
internal data class CapsuleChoice(
    val value: Int,
    val label: String,
    val containerArgb: Long,
    val contentArgb: Long
)

/** Shared chat-choice palette; the first two colors retain the existing emoji-mention style. */
internal object CapsuleChoices {
    private val palette = listOf(
        0xFFFFD8E8L to 0xFF651C40L,
        0xFFFFDDB6L to 0xFF4A2800L,
        0xFFD4EED7L to 0xFF173D24L,
        0xFFD6E8FFL to 0xFF123B63L,
        0xFFEADDFFL to 0xFF48276BL,
        0xFFFFF0B3L to 0xFF493900L
    )

    val mention: List<CapsuleChoice> = listOf(option(0, "普通", 0), option(1, "艾特", 1))

    fun game(type: Int): List<CapsuleChoice> = GameEmojiResults.forType(type).mapIndexed { index, result ->
        option(result.value(), if (type == GameEmojiResults.DICE) result.value().toString() else result.label(), index)
    }

    fun quickReplies(replies: List<String>): List<CapsuleChoice> = replies.mapIndexed { index, label ->
        option(index, label, index % palette.size)
    }

    private fun option(value: Int, label: String, color: Int): CapsuleChoice {
        val (container, content) = palette[color]
        return CapsuleChoice(value, label, container, content)
    }
}
