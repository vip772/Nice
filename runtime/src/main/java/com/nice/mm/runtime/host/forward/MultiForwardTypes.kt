package com.nice.mm.runtime.host.forward

import java.io.StringReader
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory

/** Only consumed by the user-confirmed multi-select chat sender. */
internal object MultiForwardTypes {
    data class Kind(val label: String, val record: Boolean = false, val appType: Int? = null)

    private val ordinary = mapOf(1 to "文本", 3 to "图片", 34 to "语音", 42 to "名片", 43 to "视频",
        47 to "表情", 48 to "位置", 62 to "短视频", 66 to "名片")
    private val timeFormat = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss", Locale.ROOT)

    fun mayNeedRecord(type: Int) = WeChatMessageTypes.normalize(type) !in ordinary

    fun label(type: Int) = ordinary[WeChatMessageTypes.normalize(type)] ?: "消息"

    fun classify(message: WeChatMessage): Kind {
        val type = WeChatMessageTypes.normalize(message.type)
        ordinary[type]?.let { return Kind(it) }
        if (message.isVoip()) return record("通话记录")
        if (type == WeChatMessageTypes.RECALLED) return record("撤回提示")
        if (message.isSystem()) return record(if (message.isPat()) "拍一拍" else "系统提示")
        if (!message.isApp()) return record("其他消息（类型 ${message.type}）")
        val body = message.bodyContent()
        val subtype = appSubtype(body)
        if (subtype == 2001 || message.isRedPacket()) return record("红包")
        if (subtype == 2000 || subtype == 2011 || message.isTransfer()) return record("转账")
        if (subtype == null || body.contains("wcpayinfo", ignoreCase = true)) return record("其他卡片")
        val label = when (subtype) {
            3, 76 -> "音乐卡片"
            4, 5 -> "链接卡片"
            6 -> "文件"
            19 -> "聊天记录卡片"
            24 -> "笔记卡片"
            33, 36 -> "小程序卡片"
            51, 63 -> "视频号卡片"
            57 -> "引用消息"
            else -> return record("其他卡片")
        }
        return Kind(label, appType = subtype)
    }

    private fun record(label: String) = Kind(label, record = true)

    fun recordSnapshot(message: WeChatMessage, label: String): SelectedMessageSnapshot {
        val time = message.createTime.takeIf { it > 0 }?.let {
            timeFormat.format(Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()))
        }
        val text = "【N转发记录】$label" + (time?.let { "\n时间（本地）：$it" } ?: "") + "\n仅为记录，不是原消息。"
        // No source body, identifiers, URLs or media are copied into the generated text.
        return SelectedMessageSnapshot(message.msgId, WeChatMessageTypes.TEXT, message.talker, text, "",
            message.createTime, WeChatRetransmitPayload(0, "", text, 4, 2, "", 0), "", 0)
    }

    /** Read the appmsg's own type, not a type inside refermsg, recorditem, or a title. */
    private fun appSubtype(body: String): Int? = runCatching {
        val parser = XmlPullParserFactory.newInstance().newPullParser()
        // Some XmlPullParser implementations reject setFeature even when it is already off.
        if (parser.getFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL)) return null
        parser.setInput(StringReader(body))
        var appDepth = 0
        var appSeen = false
        var code: Int? = null
        while (true) {
            when (parser.nextToken()) {
                XmlPullParser.DOCDECL -> return null
                XmlPullParser.START_TAG -> {
                    val depth = parser.depth
                    if (depth == 1 && parser.name != "msg" && parser.name != "appmsg") return null
                    if (parser.name == "appmsg" && depth <= 2 && appDepth == 0) {
                        if (appSeen) return null
                        appSeen = true
                        appDepth = depth
                    } else if (appDepth != 0 && depth == appDepth + 1 && parser.name == "type") {
                        if (code != null) return null
                        code = parser.nextText().trim().toIntOrNull() ?: return null
                    }
                }
                XmlPullParser.END_TAG -> if (parser.depth == appDepth) appDepth = 0
                XmlPullParser.END_DOCUMENT -> break
            }
        }
        code
    }.getOrNull()
}
